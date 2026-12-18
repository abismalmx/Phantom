package dev.phantom.app.security.auth

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import androidx.core.content.ContextCompat
import dev.phantom.app.util.LocalStorageManager

// Real inactivity lock for the vault. Three independent triggers converge here:
//  1. a wall-clock alarm that fires even when the process is frozen or killed
//  2. ACTION_SCREEN_OFF / ACTION_USER_PRESENT (dynamic receiver only; the
//     manifest cannot receive those broadcasts)
//  3. every foreground resume and every user interaction
// The last-activity stamp is persisted, so a process restart cannot silently
// extend an unlocked session.
object VaultInactivityLock {
    const val ACTION_LOCK_ALARM = "dev.phantom.app.action.VAULT_LOCK_ALARM"
    const val KEY_PROMPT_DISMISSED = "exact_alarm_prompt_dismissed"

    private const val PREFS = "phantom_vault_lock"
    private const val KEY_LAST_ELAPSED = "last_activity_elapsed"
    private const val KEY_LAST_WALL = "last_activity_wall"
    private const val REQUEST_CODE = 0x7A11
    private const val RESCHEDULE_THROTTLE_MS = 1_000L

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var receiverRegistered = false

    @Volatile
    private var lastScheduledAt = 0L

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> onScreenOff()
                Intent.ACTION_USER_PRESENT -> lockIfExpired()
            }
        }
    }

    @JvmStatic
    fun initialize(context: Context) {
        val app = context.applicationContext
        appContext = app
        if (receiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        ContextCompat.registerReceiver(
            app, screenReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED
        )
        receiverRegistered = true
    }

    @JvmStatic
    fun timeoutSeconds(): Int = LocalStorageManager.getInstance().getInt(
        LocalStorageManager.PREF_AUTO_LOCK_TIMEOUT,
        LocalStorageManager.DEFAULT_AUTO_LOCK_TIMEOUT_SECONDS
    )

    private fun isArmed(): Boolean = PhantomVaultAuth.isConfigured() &&
        PhantomVaultAuth.lockState.value != VaultLockState.LOCKED

    private fun prefs(context: Context): SharedPreferences =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    // Records user activity and re-arms the alarm for the new deadline.
    @JvmStatic
    fun touch() {
        val context = appContext ?: return
        if (!isArmed()) return
        prefs(context).edit()
            .putLong(KEY_LAST_ELAPSED, SystemClock.elapsedRealtime())
            .putLong(KEY_LAST_WALL, System.currentTimeMillis())
            .apply()
        schedule(context, force = false)
    }

    // The vault left the foreground: either the screen went off or another app
    // came in front. With a 0s timeout this locks right away.
    @JvmStatic
    fun onScreenOff() = onLeftForeground()

    @JvmStatic
    fun onAppBackgrounded() = onLeftForeground()

    private fun onLeftForeground() {
        if (!isArmed()) return
        val context = appContext ?: return
        if (timeoutSeconds() <= 0) {
            lockNow()
            return
        }
        schedule(context, force = true)
    }

    // Called on every resume, on USER_PRESENT and when the alarm fires.
    @JvmStatic
    fun lockIfExpired() {
        val context = appContext ?: return
        if (!isArmed()) return
        val timeout = timeoutSeconds()
        if (timeout <= 0) return
        val stored = prefs(context)
        val inactiveFor = InactivityLockCore.inactiveForMs(
            SystemClock.elapsedRealtime(), stored.getLong(KEY_LAST_ELAPSED, 0L),
            System.currentTimeMillis(), stored.getLong(KEY_LAST_WALL, 0L)
        )
        if (InactivityLockCore.shouldLock(timeout, inactiveFor)) {
            lockNow()
        } else {
            schedule(context, force = true)
        }
    }

    @JvmStatic
    fun lockNow() {
        PhantomVaultAuth.lock()
        appContext?.let { cancelAlarm(it) }
    }

    private fun schedule(context: Context, force: Boolean) {
        val timeout = timeoutSeconds()
        if (timeout <= 0) return
        val lastWall = prefs(context).getLong(KEY_LAST_WALL, 0L)
        if (lastWall <= 0L) return
        val now = SystemClock.elapsedRealtime()
        if (!force && now - lastScheduledAt < RESCHEDULE_THROTTLE_MS) return
        lastScheduledAt = now
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        val pendingIntent = alarmPendingIntent(context)
        alarmManager.cancel(pendingIntent)
        val deadline = InactivityLockCore.deadlineWallMs(timeout, lastWall)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !alarmManager.canScheduleExactAlarms()) {
            // Without "Alarms & reminders" Doze may delay this alarm; the
            // screen-off and resume checks still cover the common cases.
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, deadline, pendingIntent)
        } else {
            alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, deadline, pendingIntent)
        }
    }

    private fun cancelAlarm(context: Context) {
        lastScheduledAt = 0L
        context.getSystemService(AlarmManager::class.java)?.cancel(alarmPendingIntent(context))
    }

    private fun alarmPendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, VaultLockAlarmReceiver::class.java)
            .setAction(ACTION_LOCK_ALARM)
        return PendingIntent.getBroadcast(
            context, REQUEST_CODE, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    // === "Alarms & reminders" (SCHEDULE_EXACT_ALARM) ===

    @JvmStatic
    fun canScheduleExactAlarms(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        val alarmManager = appContext?.getSystemService(AlarmManager::class.java) ?: return false
        return alarmManager.canScheduleExactAlarms()
    }

    @JvmStatic
    fun exactAlarmSettingsIntent(context: Context): Intent? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null
        return Intent(
            Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
            Uri.parse("package:" + context.packageName)
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    @JvmStatic
    fun isPromptDismissed(): Boolean =
        appContext?.let { prefs(it).getBoolean(KEY_PROMPT_DISMISSED, false) } ?: false

    @JvmStatic
    fun dismissPrompt() {
        appContext?.let { prefs(it).edit().putBoolean(KEY_PROMPT_DISMISSED, true).apply() }
    }
}
