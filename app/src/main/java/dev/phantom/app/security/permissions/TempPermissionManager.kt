package dev.phantom.app.security.permissions

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import dev.phantom.app.R
import dev.phantom.app.receivers.ShelterDeviceAdminReceiver
import dev.phantom.app.security.policy.PolicyHardeningManager
import dev.phantom.app.util.Utility
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.Executors

// Profile-Owner engine for temporary permissions in the work profile. No Shizuku
// or root: revocation uses DevicePolicyManager.setPermissionGrantState. All public
// entry points assume a background thread (binder thread, executor or goAsync).
object TempPermissionManager {
    private const val TAG = "TempPerms"
    private const val CHANNEL_ID = "phantom_temp_perms"
    private const val ACTION_ALARM = "dev.phantom.app.action.TEMP_PERM_EXPIRE"
    const val ACTION_MARK_PERMANENT = "dev.phantom.app.action.TEMP_PERM_MARK_PERMANENT"
    const val ACTION_REVOKE_NOW = "dev.phantom.app.action.TEMP_PERM_REVOKE_NOW"
    const val EXTRA_PKG = "pkg"
    const val EXTRA_PERM = "perm"

    private val executor = Executors.newSingleThreadExecutor()

    fun store(context: Context): TempPermissionStore =
        TempPermissionStore(SharedPreferencesTempPermsPrefs(context))

    // Posts heavy work to a single background thread; callers that hold a
    // goAsync()/JobParameters must finish them inside the block.
    fun runAsync(context: Context, block: (Context) -> Unit) {
        val app = context.applicationContext
        executor.execute {
            try {
                block(app)
            } catch (e: RuntimeException) {
                Log.w(TAG, "async work failed: ${e.message}")
            }
        }
    }

    @JvmStatic
    fun scanAndEnforceAsync(context: Context) = runAsync(context) { scanAndEnforce(it) }

    @JvmStatic
    fun configure(context: Context, enabled: Boolean, durationMinutes: Int) {
        if (!Utility.isManagedProfileOwner(context)) return
        val store = store(context)
        val wasEnabled = store.isEnabled
        store.durationMinutes = durationMinutes
        store.isEnabled = enabled
        if (enabled) {
            if (!wasEnabled && store.knownGranted().isEmpty()) captureBaseline(context, store)
            PermissionWatchJobService.schedule(context)
            scanAndEnforce(context)
        } else {
            PermissionWatchJobService.cancel(context)
            for (key in store.pendingExpirations().keys) {
                val (pkg, perm) = TempPermissionStore.parseKey(key) ?: continue
                cancelAlarm(context, pkg, perm)
                cancelNotification(context, pkg, perm)
            }
            store.clearPendingExpirations()
        }
    }

    @JvmStatic
    fun scanAndEnforce(context: Context) {
        if (!Utility.isManagedProfileOwner(context)) return
        val store = store(context)
        if (!store.isEnabled) return
        revokeExpiredInternal(context, store)
        rearmAlarms(context, store)
        detectNew(context, store)
    }

    @JvmStatic
    fun revokeExpired(context: Context) {
        if (!Utility.isManagedProfileOwner(context)) return
        revokeExpiredInternal(context, store(context))
    }

    @JvmStatic
    fun revokeNow(context: Context, pkg: String, perm: String) {
        if (!Utility.isManagedProfileOwner(context)) return
        val store = store(context)
        revokePermission(context, pkg, perm)
        store.removeExpiration(pkg, perm)
        cancelAlarm(context, pkg, perm)
        cancelNotification(context, pkg, perm)
    }

    @JvmStatic
    fun grantTemporarily(context: Context, pkg: String, perm: String, durationMinutes: Int) {
        if (!Utility.isManagedProfileOwner(context)) return
        val store = store(context)
        if (!setGrantState(context, pkg, perm, DevicePolicyManager.PERMISSION_GRANT_STATE_GRANTED)) return
        val duration = durationMinutes.coerceAtLeast(1)
        val expireAt = System.currentTimeMillis() + duration * 60_000L
        store.unmarkPermanent(pkg, perm)
        store.scheduleExpiration(pkg, perm, expireAt)
        scheduleAlarm(context, pkg, perm, expireAt)
    }

    @JvmStatic
    fun setPermanent(context: Context, pkg: String, perm: String, permanent: Boolean) {
        if (!Utility.isManagedProfileOwner(context)) return
        val store = store(context)
        if (permanent) {
            if (!setGrantState(context, pkg, perm, DevicePolicyManager.PERMISSION_GRANT_STATE_GRANTED)) return
            store.markPermanent(pkg, perm)
            cancelAlarm(context, pkg, perm)
            cancelNotification(context, pkg, perm)
        } else {
            store.unmarkPermanent(pkg, perm)
        }
    }

    @JvmStatic
    fun snapshotJson(context: Context): String {
        val store = store(context)
        val root = JSONObject()
        root.put("enabled", store.isEnabled)
        root.put("durationMinutes", store.durationMinutes)
        val packages = JSONArray()
        if (Utility.isManagedProfileOwner(context)) {
            val pm = context.packageManager
            val permanent = store.permanentGrants()
            val pending = store.pendingExpirations()
            for (app in installedApps(pm)) {
                val pkg = app.packageName
                if (store.isExcluded(pkg, isPureSystem(app))) continue
                val requested = requestedPermissions(pm, pkg)
                val entries = JSONArray()
                for (perm in TempPermissionStore.MONITORED_PERMISSIONS) {
                    val k = TempPermissionStore.key(pkg, perm)
                    val granted = pm.checkPermission(perm, pkg) == PackageManager.PERMISSION_GRANTED
                    val isPermanent = permanent.contains(k)
                    val expireAt = pending[k] ?: 0L
                    if (!granted && !isPermanent && expireAt == 0L && !requested.contains(perm)) continue
                    entries.put(
                        JSONObject()
                            .put("permission", perm)
                            .put("label", permissionLabel(pm, perm))
                            .put("granted", granted)
                            .put("permanent", isPermanent)
                            .put("expireAt", expireAt)
                    )
                }
                if (entries.length() > 0) {
                    packages.put(JSONObject().put("packageName", pkg).put("permissions", entries))
                }
            }
        }
        root.put("packages", packages)
        return root.toString()
    }

    // DENIED revokes immediately and is policy-fixed (app cannot re-prompt);
    // resetting to DEFAULT right after lifts that fix while leaving the grant
    // revoked, so the permission is only temporarily withheld.
    private val SIBLING_PERMISSIONS = mapOf(
        "android.permission.READ_CONTACTS" to listOf(
            "android.permission.WRITE_CONTACTS",
            "android.permission.GET_ACCOUNTS"
        ),
        "android.permission.READ_CALENDAR" to listOf("android.permission.WRITE_CALENDAR"),
        "android.permission.READ_EXTERNAL_STORAGE" to listOf("android.permission.WRITE_EXTERNAL_STORAGE"),
        "android.permission.ACCESS_FINE_LOCATION" to listOf(
            "android.permission.ACCESS_COARSE_LOCATION",
            "android.permission.ACCESS_BACKGROUND_LOCATION"
        ),
        "android.permission.ACCESS_COARSE_LOCATION" to listOf(
            "android.permission.ACCESS_FINE_LOCATION",
            "android.permission.ACCESS_BACKGROUND_LOCATION"
        ),
        "android.permission.READ_PHONE_STATE" to listOf(
            "android.permission.READ_PHONE_NUMBERS",
            "android.permission.CALL_PHONE",
            "android.permission.ANSWER_PHONE_CALLS"
        ),
        "android.permission.READ_PHONE_NUMBERS" to listOf("android.permission.READ_PHONE_STATE"),
        "android.permission.READ_MEDIA_IMAGES" to listOf(
            "android.permission.ACCESS_MEDIA_LOCATION",
            "android.permission.READ_MEDIA_VISUAL_USER_SELECTED"
        ),
        "android.permission.READ_MEDIA_VIDEO" to listOf(
            "android.permission.ACCESS_MEDIA_LOCATION",
            "android.permission.READ_MEDIA_VISUAL_USER_SELECTED"
        )
    )

    private fun revokePermission(context: Context, pkg: String, perm: String): Boolean {
        val denied = setGrantState(context, pkg, perm, DevicePolicyManager.PERMISSION_GRANT_STATE_DENIED)
        setGrantState(context, pkg, perm, DevicePolicyManager.PERMISSION_GRANT_STATE_DEFAULT)
        for (sibling in SIBLING_PERMISSIONS[perm].orEmpty()) {
            setGrantState(context, pkg, sibling, DevicePolicyManager.PERMISSION_GRANT_STATE_DENIED)
            setGrantState(context, pkg, sibling, DevicePolicyManager.PERMISSION_GRANT_STATE_DEFAULT)
        }
        return denied
    }

    private fun setGrantState(context: Context, pkg: String, perm: String, state: Int): Boolean {
        // Recheck at the write boundary as well as each entry point: neither a
        // stale alarm nor a future caller may alter permissions in a personal user.
        if (!Utility.isManagedProfileOwner(context)) return false
        // The explicit work microphone block outranks temporary/permanent grants
        // and their DEFAULT reset. DENIED must remain policy-fixed while active.
        if (perm == Manifest.permission.RECORD_AUDIO &&
            state != DevicePolicyManager.PERMISSION_GRANT_STATE_DENIED &&
            PolicyHardeningManager.currentFlags(context).microphoneDisabled
        ) return false
        val dpm = context.getSystemService(DevicePolicyManager::class.java) ?: return false
        val admin = ComponentName(context.applicationContext, ShelterDeviceAdminReceiver::class.java)
        return try {
            dpm.setPermissionGrantState(admin, pkg, perm, state)
        } catch (e: RuntimeException) {
            Log.w(TAG, "setPermissionGrantState($state) failed for $pkg/$perm: ${e.message}")
            false
        }
    }

    private fun revokeExpiredInternal(context: Context, store: TempPermissionStore) {
        for ((pkg, perm) in store.dueExpirations(System.currentTimeMillis())) {
            revokePermission(context, pkg, perm)
            store.removeExpiration(pkg, perm)
            cancelAlarm(context, pkg, perm)
            cancelNotification(context, pkg, perm)
        }
    }

    private fun rearmAlarms(context: Context, store: TempPermissionStore) {
        val now = System.currentTimeMillis()
        for ((key, expireAt) in store.pendingExpirations()) {
            if (expireAt <= now) continue
            val (pkg, perm) = TempPermissionStore.parseKey(key) ?: continue
            scheduleAlarm(context, pkg, perm, expireAt)
        }
    }

    private fun detectNew(context: Context, store: TempPermissionStore) {
        val pm = context.packageManager
        val now = System.currentTimeMillis()
        val duration = store.durationMinutes
        val known = store.knownGranted()
        val permanent = store.permanentGrants()
        val pending = store.pendingExpirations().keys.toMutableSet()
        for (app in installedApps(pm)) {
            val pkg = app.packageName
            if (store.isExcluded(pkg, isPureSystem(app))) continue
            val appLabel = pm.getApplicationLabel(app).toString()
            for (perm in TempPermissionStore.MONITORED_PERMISSIONS) {
                if (pm.checkPermission(perm, pkg) != PackageManager.PERMISSION_GRANTED) continue
                val k = TempPermissionStore.key(pkg, perm)
                if (permanent.contains(k) || pending.contains(k) || known.contains(k)) continue
                val expireAt = now + duration * 60_000L
                store.scheduleExpiration(pkg, perm, expireAt)
                pending.add(k)
                scheduleAlarm(context, pkg, perm, expireAt)
                showNotification(context, pkg, perm, appLabel, permissionLabel(pm, perm), duration)
            }
        }
    }

    private fun captureBaseline(context: Context, store: TempPermissionStore) {
        val pm = context.packageManager
        val baseline = HashSet<String>()
        for (app in installedApps(pm)) {
            val pkg = app.packageName
            if (store.isExcluded(pkg, isPureSystem(app))) continue
            for (perm in TempPermissionStore.MONITORED_PERMISSIONS) {
                if (pm.checkPermission(perm, pkg) == PackageManager.PERMISSION_GRANTED) {
                    baseline.add(TempPermissionStore.key(pkg, perm))
                }
            }
        }
        store.setKnownGranted(baseline)
    }

    private fun installedApps(pm: PackageManager): List<ApplicationInfo> = try {
        pm.getInstalledApplications(PackageManager.MATCH_DISABLED_COMPONENTS)
    } catch (e: RuntimeException) {
        emptyList()
    }

    private fun isPureSystem(app: ApplicationInfo): Boolean =
        (app.flags and ApplicationInfo.FLAG_SYSTEM) != 0 &&
            (app.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0

    private fun requestedPermissions(pm: PackageManager, pkg: String): Set<String> = try {
        pm.getPackageInfo(pkg, PackageManager.GET_PERMISSIONS).requestedPermissions?.toSet() ?: emptySet()
    } catch (e: RuntimeException) {
        emptySet()
    }

    private fun permissionLabel(pm: PackageManager, perm: String): String = try {
        pm.getPermissionInfo(perm, 0).loadLabel(pm).toString()
    } catch (e: PackageManager.NameNotFoundException) {
        perm.removePrefix("android.permission.")
    }

    private fun scheduleAlarm(context: Context, pkg: String, perm: String, expireAtMs: Long) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val pi = alarmPendingIntent(context, pkg, perm)
        val exact = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) am.canScheduleExactAlarms() else true
        if (exact) {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, expireAtMs, pi)
        } else {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, expireAtMs, pi)
        }
    }

    private fun cancelAlarm(context: Context, pkg: String, perm: String) {
        context.getSystemService(AlarmManager::class.java)?.cancel(alarmPendingIntent(context, pkg, perm))
    }

    private fun alarmPendingIntent(context: Context, pkg: String, perm: String): PendingIntent {
        val intent = Intent(context, TempPermissionAlarmReceiver::class.java)
            .setAction(ACTION_ALARM)
            .putExtra(EXTRA_PKG, pkg)
            .putExtra(EXTRA_PERM, perm)
        return PendingIntent.getBroadcast(
            context, TempPermissionStore.key(pkg, perm).hashCode(), intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun actionPendingIntent(context: Context, pkg: String, perm: String, action: String): PendingIntent {
        val intent = Intent(context, TempPermissionActionReceiver::class.java)
            .setAction(action)
            .putExtra(EXTRA_PKG, pkg)
            .putExtra(EXTRA_PERM, perm)
        return PendingIntent.getBroadcast(
            context, (TempPermissionStore.key(pkg, perm) + action).hashCode(), intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun showNotification(
        context: Context,
        pkg: String,
        perm: String,
        appLabel: String,
        permLabel: String,
        durationMin: Int
    ) {
        ensureChannel(context)
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_white_24dp)
            .setContentTitle("$appLabel · $permLabel")
            .setContentText(context.getString(R.string.ph_temp_perms_notif_text, durationMin))
            .setAutoCancel(true)
            .addAction(0, context.getString(R.string.ph_temp_perms_notif_permanent),
                actionPendingIntent(context, pkg, perm, ACTION_MARK_PERMANENT))
            .addAction(0, context.getString(R.string.ph_temp_perms_revoke),
                actionPendingIntent(context, pkg, perm, ACTION_REVOKE_NOW))
            .build()
        nm.notify(notificationId(pkg, perm), notification)
    }

    private fun cancelNotification(context: Context, pkg: String, perm: String) {
        context.getSystemService(NotificationManager::class.java)?.cancel(notificationId(pkg, perm))
    }

    private fun notificationId(pkg: String, perm: String): Int =
        TempPermissionStore.key(pkg, perm).hashCode()

    private fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CHANNEL_ID) != null) return
        nm.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.ph_temp_perms_channel),
                NotificationManager.IMPORTANCE_DEFAULT
            )
        )
    }
}
