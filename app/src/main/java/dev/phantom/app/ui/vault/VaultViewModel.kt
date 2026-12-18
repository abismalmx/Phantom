package dev.phantom.app.ui.vault

import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.graphics.Bitmap
import android.graphics.drawable.Icon
import android.os.RemoteException
import android.provider.Settings
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.phantom.app.R
import dev.phantom.app.privilege.ShizukuPrivilegeBridge
import dev.phantom.app.security.SecureStorageManager
import dev.phantom.app.security.auth.DuressAction
import dev.phantom.app.security.auth.PhantomVaultAuth
import dev.phantom.app.security.auth.VaultInactivityLock
import dev.phantom.app.security.auth.VaultLockState
import dev.phantom.app.security.disguise.Disguise
import dev.phantom.app.security.disguise.DisguiseManager
import dev.phantom.app.security.policy.HardeningFlags
import dev.phantom.app.security.policy.PolicyFlags
import dev.phantom.app.security.policy.PolicyHardeningManager
import dev.phantom.app.security.privacy.AppOpsPrivacyShield
import dev.phantom.app.security.privacy.SharedPreferencesShieldStore
import dev.phantom.app.security.privacy.ShieldStatus
import dev.phantom.app.security.privacy.ShieldTarget
import dev.phantom.app.security.privacy.ShizukuAppOpsGateway
import dev.phantom.app.security.vpn.CommunityVpnConnector
import dev.phantom.app.security.vpn.VpnMode
import dev.phantom.app.services.IAppInstallCallback
import dev.phantom.app.services.IGetAppsCallback
import dev.phantom.app.services.ILoadIconCallback
import dev.phantom.app.services.IShelterService
import dev.phantom.app.services.PersonalCaptureTileService
import dev.phantom.app.ui.DummyActivity
import dev.phantom.app.util.ApplicationInfoWrapper
import dev.phantom.app.util.LocalStorageManager
import dev.phantom.app.util.SettingsManager
import dev.phantom.app.util.Utility
import org.json.JSONArray
import org.json.JSONObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.os.Build
import androidx.core.app.NotificationCompat
import dev.phantom.app.BuildConfig
import dev.phantom.app.clone.CloneUpdateChecker
import dev.phantom.app.clone.CloneUpdateInfo
import dev.phantom.app.clone.CloneUpdateState

data class AppItem(val wrapper: ApplicationInfoWrapper, val icon: ImageBitmap?)

data class PrefsState(
    val toggles: Map<String, Boolean>,
    val vpnMode: VpnMode,
    val vpnPackage: String?,
    val disguise: Disguise,
    val biometricEnabled: Boolean,
    val hasDuress: Boolean,
    val duressAction: DuressAction,
    val vaultConfigured: Boolean,
    val flagSecure: Boolean,
    val allowExternalShortcuts: Boolean,
    val fileSanitizer: Boolean,
    val gallerySanitizer: Boolean,
    val autoLockTimeout: Int,
    val personalCaptureGuard: Boolean
)

data class TempPermsConfig(val enabled: Boolean, val durationMinutes: Int)

data class TempPermEntry(
    val permission: String,
    val label: String,
    val granted: Boolean,
    val permanent: Boolean,
    val expireAt: Long
)

data class CloneUpdateProgress(val done: Int, val total: Int, val currentPackage: String)

private const val CLONE_UPDATE_NOTIF_ID = 0x4355
private const val CLONE_UPDATE_CHANNEL = "phantom_clone_updates"

class VaultViewModel(app: Application) : AndroidViewModel(app) {
    private lateinit var bridge: ServiceBridge

    private val _appsMain = MutableStateFlow<List<AppItem>>(emptyList())
    val appsMain: StateFlow<List<AppItem>> = _appsMain.asStateFlow()
    private val _appsWork = MutableStateFlow<List<AppItem>>(emptyList())
    val appsWork: StateFlow<List<AppItem>> = _appsWork.asStateFlow()
    private val _refreshing = MutableStateFlow(false)
    val refreshing: StateFlow<Boolean> = _refreshing.asStateFlow()
    private val _workUserId = MutableStateFlow(-1)
    val workUserId: StateFlow<Int> = _workUserId.asStateFlow()
    private val _vpnPackages = MutableStateFlow<List<String>>(emptyList())
    val vpnPackages: StateFlow<List<String>> = _vpnPackages.asStateFlow()
    private val _verifiedCommunity = MutableStateFlow<List<String>>(emptyList())
    val verifiedCommunity: StateFlow<List<String>> = _verifiedCommunity.asStateFlow()
    private val _separateWorkLock = MutableStateFlow(false)
    val separateWorkLock: StateFlow<Boolean> = _separateWorkLock.asStateFlow()
    private val _safeImes = MutableStateFlow<List<String>>(emptyList())
    val safeImes: StateFlow<List<String>> = _safeImes.asStateFlow()
    private val _safeImeRestricted = MutableStateFlow(false)
    val safeImeRestricted: StateFlow<Boolean> = _safeImeRestricted.asStateFlow()
    private val _vpnLockdownActive = MutableStateFlow(false)
    val vpnLockdownActive: StateFlow<Boolean> = _vpnLockdownActive.asStateFlow()
    private val _workStorageGranted = MutableStateFlow(false)
    val workStorageGranted: StateFlow<Boolean> = _workStorageGranted.asStateFlow()
    private val _shieldBusy = MutableStateFlow(false)
    val shieldBusy: StateFlow<Boolean> = _shieldBusy.asStateFlow()
    private val _personalCaptureServiceEnabled = MutableStateFlow(
        PersonalCaptureTileService.isAccessibilityServiceEnabled(getApplication())
    )
    val personalCaptureServiceEnabled: StateFlow<Boolean> =
        _personalCaptureServiceEnabled.asStateFlow()
    private val _pendingShortcutPkg = MutableStateFlow<String?>(null)
    val pendingShortcutPkg: StateFlow<String?> = _pendingShortcutPkg.asStateFlow()

    fun setPendingShortcutPkg(pkg: String?) {
        if (!pkg.isNullOrEmpty()) _pendingShortcutPkg.value = pkg
    }

    fun consumePendingShortcutPkg(): String? {
        val pkg = _pendingShortcutPkg.value
        _pendingShortcutPkg.value = null
        return pkg
    }
    private val _prefs = MutableStateFlow(readPrefs())
    val prefs: StateFlow<PrefsState> = _prefs.asStateFlow()
    private val _message = MutableStateFlow<Int?>(null)
    val message: StateFlow<Int?> = _message.asStateFlow()
    private val _failure = MutableStateFlow<String?>(null)
    val failure: StateFlow<String?> = _failure.asStateFlow()
    private val _servicesReady = MutableStateFlow(false)
    val servicesReady: StateFlow<Boolean> = _servicesReady.asStateFlow()

    val lockState: StateFlow<VaultLockState> = PhantomVaultAuth.lockState

    // "Alarms & reminders" (SCHEDULE_EXACT_ALARM): without it Android may delay
    // the inactivity alarm, so the vault could close later than configured.
    private val _exactAlarmGranted = MutableStateFlow(VaultInactivityLock.canScheduleExactAlarms())
    val exactAlarmGranted: StateFlow<Boolean> = _exactAlarmGranted.asStateFlow()
    private val _exactAlarmPromptDismissed =
        MutableStateFlow(VaultInactivityLock.isPromptDismissed())
    val exactAlarmPromptDismissed: StateFlow<Boolean> = _exactAlarmPromptDismissed.asStateFlow()

    fun refreshExactAlarmState() {
        _exactAlarmGranted.value = VaultInactivityLock.canScheduleExactAlarms()
        _exactAlarmPromptDismissed.value = VaultInactivityLock.isPromptDismissed()
    }

    fun openExactAlarmSettings() {
        if (decoyMode) return
        val intent = VaultInactivityLock.exactAlarmSettingsIntent(getApplication()) ?: return
        try {
            getApplication<Application>().startActivity(intent)
        } catch (e: RuntimeException) {
            _message.value = R.string.ph_action_failed
        }
    }

    fun dismissExactAlarmPrompt() {
        VaultInactivityLock.dismissPrompt()
        _exactAlarmPromptDismissed.value = true
    }
    val shizukuState: StateFlow<ShizukuPrivilegeBridge.State> = ShizukuPrivilegeBridge.state

    private val shield = AppOpsPrivacyShield(
        gateway = ShizukuAppOpsGateway(),
        store = SharedPreferencesShieldStore(getApplication()),
        isBound = { ShizukuPrivilegeBridge.state.value == ShizukuPrivilegeBridge.State.BOUND }
    )
    private val _shieldStatus = MutableStateFlow(shield.status())
    val shieldStatus: StateFlow<ShieldStatus> = _shieldStatus.asStateFlow()

    private val _tempPermsConfig = MutableStateFlow(TempPermsConfig(false, 15))
    val tempPermsConfig: StateFlow<TempPermsConfig> = _tempPermsConfig.asStateFlow()
    private val _tempPermsSnapshot = MutableStateFlow<Map<String, List<TempPermEntry>>>(emptyMap())
    val tempPermsSnapshot: StateFlow<Map<String, List<TempPermEntry>>> = _tempPermsSnapshot.asStateFlow()

    private val _cloneUpdates = MutableStateFlow<List<CloneUpdateInfo>>(emptyList())
    val cloneUpdates: StateFlow<List<CloneUpdateInfo>> = _cloneUpdates.asStateFlow()
    private val _failedUpdates = MutableStateFlow<Map<String, String>>(emptyMap())
    private val _updatingAll = MutableStateFlow(false)
    val updatingAll: StateFlow<Boolean> = _updatingAll.asStateFlow()
    private val _updateProgress = MutableStateFlow<CloneUpdateProgress?>(null)
    val updateProgress: StateFlow<CloneUpdateProgress?> = _updateProgress.asStateFlow()

    private val iconCache = HashMap<String, ImageBitmap>()
    private var showAll = false

    // In a decoy session every mutation is inert: the UI looks like a clean
    // install and nothing an inspector does can touch the real posture.
    @Volatile
    var decoyMode = false

    fun attach(bridge: ServiceBridge) {
        this.bridge = bridge
        viewModelScope.launch {
            bridge.main.collect { service ->
                if (service != null) loadApps(service, work = false)
            }
        }
        viewModelScope.launch {
            bridge.work.collect { service ->
                if (service != null) onWorkReady(service)
            }
        }
        viewModelScope.launch {
            bridge.failure.collect { _failure.value = it }
        }
        viewModelScope.launch {
            kotlinx.coroutines.flow.combine(bridge.main, bridge.work) { m, w ->
                m != null && w != null
            }.collect { _servicesReady.value = it }
        }
        viewModelScope.launch {
            ShizukuPrivilegeBridge.state.collect { state ->
                if (state == ShizukuPrivilegeBridge.State.BOUND) syncPrivacyShield()
            }
        }
        viewModelScope.launch {
            servicesReady.collect { ready ->
                if (ready) checkCloneUpdates(clearFailures = true, notify = true)
            }
        }
    }

    private var lastStartAttempt = 0L

    fun startServices() {
        if (decoyMode) return
        if (PhantomVaultAuth.isConfigured() &&
            PhantomVaultAuth.lockState.value != dev.phantom.app.security.auth.VaultLockState.UNLOCKED_REAL
        ) return
        // A paused profile cannot answer the handshake. Attempting it launches
        // the cross-profile forwarder, which pauses and resumes this activity
        // and used to retrigger onResume in a loop — visible as screen flicker.
        if (Utility.isWorkProfileQuiesced(getApplication())) return
        val now = android.os.SystemClock.elapsedRealtime()
        if (now - lastStartAttempt < 2000L) return
        lastStartAttempt = now
        bridge.start()
    }

    fun servicesReady(): Boolean = bridge.isHealthy()

    // The profile can exist while the service handshake is down (profile was
    // just created/locked, or a transient failure); the UI must not claim the
    // profile is missing in that case.
    fun workProfileExists(): Boolean = Utility.isWorkProfileAvailable(getApplication())

    // True while the system has the work profile paused ("Stop work apps");
    // retrying cannot succeed until the user resumes it from the system UI.
    fun isWorkProfilePaused(): Boolean = Utility.isWorkProfileQuiesced(getApplication())

    // Try to lift quiet mode directly (profile owner). On builds that reject
    // the cross-profile request, the dashboard keeps the system instruction.
    fun resumeWorkProfile() {
        if (decoyMode) return
        if (Utility.tryResumeWorkProfile(getApplication())) {
            viewModelScope.launch {
                kotlinx.coroutines.delay(1500)
                startServices()
            }
        }
    }

    fun retryServices() {
        if (decoyMode) return
        if (Utility.isWorkProfileQuiesced(getApplication())) return
        bridge.start()
    }

    private fun onWorkReady(service: IShelterService) {
        loadApps(service, work = true)
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val workUser = service.profileUserId
                _workUserId.value = workUser
                _vpnPackages.value = service.vpnPackages
                _verifiedCommunity.value = service.verifiedCommunityVpns
                _separateWorkLock.value = service.isSeparateWorkLockConfigured
                _safeImes.value = service.installedSafeImes
                val restricted = service.isSafeImeRestricted
                _safeImeRestricted.value = restricted
                _vpnLockdownActive.value = service.isVpnLockdownActive
                _workStorageGranted.value = service.isWorkStorageManagerGranted
                // A recreated work profile starts with default prefs. Push the
                // persisted posture once per profile generation, and self-heal
                // whenever the safe-IME policy is enabled but not enforced.
                val storage = LocalStorageManager.getInstance()
                val safeImeWanted = storage.getBoolean(PolicyFlags.PREF_SAFE_IME_ONLY, false)
                val revisionOk = storage.getInt(LocalStorageManager.PREF_SYNCED_PROFILE_REVISION) ==
                    LocalStorageManager.SYNC_REVISION
                val policyPending = storage.getBoolean(
                    LocalStorageManager.PREF_POLICY_SYNC_PENDING, false
                )
                val capturePending = storage.getBoolean(
                    LocalStorageManager.PREF_CAPTURE_SYNC_PENDING, false
                )
                if (policyPending || capturePending ||
                    storage.getInt(LocalStorageManager.PREF_SYNCED_PROFILE_USER) != workUser ||
                    !revisionOk ||
                    (safeImeWanted && !restricted)
                ) {
                    if (SettingsManager.getInstance().syncPolicyPrefsToProfile()) {
                        storage.setBoolean(LocalStorageManager.PREF_POLICY_SYNC_PENDING, false)
                        storage.clearCapturePending()
                        storage.setInt(LocalStorageManager.PREF_SYNCED_PROFILE_USER, workUser)
                        storage.setInt(
                            LocalStorageManager.PREF_SYNCED_PROFILE_REVISION,
                            LocalStorageManager.SYNC_REVISION
                        )
                    }
                }
                loadTempPerms(service)
            } catch (e: RemoteException) {
                // Work service died; posture will show degraded state
            }
        }
    }

    fun refreshSecurityChecklist() {
        val service = bridge.work.value ?: return
        viewModelScope.launch(Dispatchers.IO) {
            try {
                _separateWorkLock.value = service.isSeparateWorkLockConfigured
                _safeImes.value = service.installedSafeImes
                _safeImeRestricted.value = service.isSafeImeRestricted
                _vpnLockdownActive.value = service.isVpnLockdownActive
                _workStorageGranted.value = service.isWorkStorageManagerGranted
            } catch (e: RemoteException) {
                // Ignore if service disconnected
            }
        }
    }

    fun openWorkProfileLockSetup() {
        if (decoyMode) return
        val app = getApplication<Application>()
        val intent = Intent(DummyActivity.OPEN_WORK_LOCK_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            Utility.transferIntentToProfile(app, intent)
            app.startActivity(intent)
        } catch (e: Exception) {
            // Work profile unavailable
        }
    }

    fun openWorkStorageSettings() {
        if (decoyMode) return
        val app = getApplication<Application>()
        val intent = Intent(DummyActivity.OPEN_WORK_STORAGE_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            Utility.transferIntentToProfile(app, intent)
            app.startActivity(intent)
        } catch (e: Exception) {
            // Work profile unavailable
        }
    }

    fun sanitizeWorkGalleryNow() {
        if (decoyMode) return
        val service = bridge.work.value ?: return
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val granted = service.isWorkStorageManagerGranted
                _workStorageGranted.value = granted
                if (!granted) {
                    openWorkStorageSettings()
                    return@launch
                }
                service.sanitizeWorkGalleryNow()
                _message.value = R.string.ph_gallery_sanitizer_done
            } catch (e: RemoteException) {
                _message.value = R.string.ph_action_failed
            }
        }
    }

    fun refreshApps() {
        bridge.main.value?.let { loadApps(it, work = false) }
        bridge.work.value?.let { loadApps(it, work = true) }
    }

    // Each profile's list loads as soon as its own service is ready, so a
    // failed or slow work-profile bind never empties the personal list.
    private fun loadApps(service: IShelterService, work: Boolean) {
        try {
            service.getApps(object : IGetAppsCallback.Stub() {
                override fun callback(apps: List<ApplicationInfoWrapper>) {
                    viewModelScope.launch(Dispatchers.Main) {
                        if (work) {
                            Utility.deleteMissingApps(
                                LocalStorageManager.PREF_AUTO_FREEZE_LIST_WORK_PROFILE, apps
                            )
                            Utility.deleteMissingApps(
                                LocalStorageManager.PREF_DECOY_VISIBLE_LIST, apps
                            )
                            _appsWork.value = apps.map { AppItem(it, iconCache[it.packageName]) }
                            syncPrivacyShield()
                        } else {
                            _appsMain.value = apps.map { AppItem(it, iconCache[it.packageName]) }
                        }
                        loadIcons(apps, work)
                        checkCloneUpdates()
                    }
                }
            }, showAll)
        } catch (e: RemoteException) {
            if (work) _failure.value = "work_profile_not_found"
        }
    }

    fun setShowAll(value: Boolean) {
        if (decoyMode) return
        showAll = value
        refreshApps()
    }

    private fun loadIcons(apps: List<ApplicationInfoWrapper>, work: Boolean) {
        val service = if (work) bridge.work.value else bridge.main.value
        if (service == null) return
        for (app in apps) {
            if (iconCache.containsKey(app.packageName)) continue
            try {
                service.loadIcon(app, object : ILoadIconCallback.Stub() {
                    override fun callback(icon: Bitmap?) {
                        if (icon == null) return
                        val image = icon.asImageBitmap()
                        iconCache[app.packageName] = image
                        viewModelScope.launch(Dispatchers.Main) {
                            val flow = if (work) _appsWork else _appsMain
                            flow.value = flow.value.map {
                                if (it.wrapper.packageName == app.packageName) it.copy(icon = image) else it
                            }
                        }
                    }
                })
            } catch (e: RemoteException) {
                return
            }
        }
    }

    // === App actions ===

    fun freezeApp(item: AppItem) {
        if (decoyMode) return
        val service = bridge.work.value ?: return
        try {
            service.freezeApp(item.wrapper)
            _message.value = R.string.ph_frozen
            refreshApps()
        } catch (e: RemoteException) {
            _message.value = R.string.ph_action_failed
        }
    }

    fun unfreezeApp(item: AppItem) {
        if (decoyMode) return
        val service = bridge.work.value ?: return
        try {
            service.unfreezeApp(item.wrapper)
            _message.value = R.string.ph_unfrozen
            refreshApps()
        } catch (e: RemoteException) {
            _message.value = R.string.ph_action_failed
        }
    }

    fun cloneApp(item: AppItem, fromWork: Boolean) {
        if (decoyMode) return
        val target = if (fromWork) bridge.main.value else bridge.work.value
        if (target == null) {
            _message.value = R.string.ph_action_failed
            return
        }
        try {
            target.installApp(item.wrapper, object : IAppInstallCallback.Stub() {
                override fun callback(result: Int) {
                    viewModelScope.launch(Dispatchers.Main) {
                        _message.value = if (result == android.app.Activity.RESULT_OK) {
                            R.string.ph_cloned
                        } else {
                            R.string.ph_clone_failed
                        }
                        refreshApps()
                    }
                }
            })
        } catch (e: RemoteException) {
            _message.value = R.string.ph_action_failed
        }
    }

    fun uninstallApp(item: AppItem, work: Boolean) {
        if (decoyMode) return
        val service = if (work) bridge.work.value else bridge.main.value
        if (service == null) {
            _message.value = R.string.ph_action_failed
            return
        }
        try {
            service.uninstallApp(item.wrapper, object : IAppInstallCallback.Stub() {
                override fun callback(result: Int) {
                    viewModelScope.launch(Dispatchers.Main) {
                        _message.value = if (result == android.app.Activity.RESULT_OK) {
                            R.string.ph_uninstalled
                        } else {
                            R.string.ph_action_failed
                        }
                        refreshApps()
                    }
                }
            })
        } catch (e: RemoteException) {
            _message.value = R.string.ph_action_failed
        }
    }

    fun launchApp(packageName: String) {
        if (decoyMode) return
        val context = getApplication<Application>()
        val intent = Intent(DummyActivity.UNFREEZE_AND_LAUNCH)
        intent.component = ComponentName(context, DummyActivity::class.java)
        intent.putExtra("packageName", packageName)
        intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK
        DummyActivity.registerSameProcessRequest(intent)
        context.startActivity(intent)
    }

    fun createUnfreezeShortcut(item: AppItem) {
        if (decoyMode) return
        val context = getApplication<Application>()
        val service = bridge.work.value ?: return
        try {
            service.loadIcon(item.wrapper, object : ILoadIconCallback.Stub() {
                override fun callback(icon: Bitmap?) {
                    viewModelScope.launch(Dispatchers.Main) {
                        val launchIntent = Intent(DummyActivity.PUBLIC_UNFREEZE_AND_LAUNCH)
                        launchIntent.component = ComponentName(context, DummyActivity::class.java)
                        launchIntent.putExtra("packageName", item.wrapper.packageName)
                        launchIntent.flags = Intent.FLAG_ACTIVITY_NEW_TASK
                        val iconRes = if (icon != null) {
                            Icon.createWithBitmap(icon)
                        } else {
                            Icon.createWithResource(context, R.mipmap.ic_launcher_phantom)
                        }
                        Utility.createLauncherShortcut(
                            context, launchIntent, iconRes,
                            "phantom-" + item.wrapper.packageName, item.wrapper.label
                        )
                    }
                }
            })
        } catch (e: RemoteException) {
            _message.value = R.string.ph_action_failed
        }
    }

    fun hardenApp(packageName: String) {
        if (decoyMode) return
        val userId = _workUserId.value
        if (userId < 0 || !ShizukuPrivilegeBridge.isBound()) {
            _message.value = R.string.ph_shizuku_unavailable
            return
        }
        viewModelScope.launch {
            val ok = ShizukuPrivilegeBridge.hardenAppOps(packageName, userId)
            _message.value = if (ok) R.string.ph_hardened else R.string.ph_action_failed
        }
    }

    fun toggleAutoFreeze(packageName: String) {
        if (decoyMode) return
        val storage = LocalStorageManager.getInstance()
        if (PolicyHardeningManager.isVpnExcluded(getApplication(), packageName)) {
            _message.value = R.string.ph_vpn_excluded
            return
        }
        if (storage.stringListContains(LocalStorageManager.PREF_AUTO_FREEZE_LIST_WORK_PROFILE, packageName)) {
            storage.removeFromStringList(LocalStorageManager.PREF_AUTO_FREEZE_LIST_WORK_PROFILE, packageName)
        } else {
            storage.appendStringList(LocalStorageManager.PREF_AUTO_FREEZE_LIST_WORK_PROFILE, packageName)
        }
    }

    fun isAutoFreeze(packageName: String): Boolean =
        LocalStorageManager.getInstance().stringListContains(
            LocalStorageManager.PREF_AUTO_FREEZE_LIST_WORK_PROFILE, packageName
        )

    // Decoy whitelist: apps that stay visible in the work launcher when the
    // duress PIN triggers DECOY_AND_FREEZE. Persisted here and synced to the
    // work profile; the duress intent also carries the authoritative list.
    fun toggleDecoyVisible(packageName: String) {
        if (decoyMode) return
        val storage = LocalStorageManager.getInstance()
        if (storage.stringListContains(LocalStorageManager.PREF_DECOY_VISIBLE_LIST, packageName)) {
            storage.removeFromStringList(LocalStorageManager.PREF_DECOY_VISIBLE_LIST, packageName)
        } else {
            storage.appendStringList(LocalStorageManager.PREF_DECOY_VISIBLE_LIST, packageName)
        }
        try {
            SettingsManager.getInstance().syncSettingsToProfileString(
                LocalStorageManager.PREF_DECOY_VISIBLE_LIST,
                storage.getString(LocalStorageManager.PREF_DECOY_VISIBLE_LIST) ?: ""
            )
        } catch (e: IllegalStateException) {
            // Work profile unavailable; the duress intent carries the
            // authoritative list, so the local copy is enough for now.
        }
    }

    fun isDecoyVisible(packageName: String): Boolean =
        LocalStorageManager.getInstance().stringListContains(
            LocalStorageManager.PREF_DECOY_VISIBLE_LIST, packageName
        )

    // === Posture / settings ===

    fun currentFlags(): HardeningFlags = PolicyHardeningManager.currentFlags(getApplication())

    fun securityScore(): Int {
        val flags = currentFlags()
        var score = 0
        if (flags.screenCaptureDisabled) score += 15
        if (flags.clipboardBlocked) score += 15
        if (flags.contactsBlocked) score += 10
        if (flags.usbBlocked) score += 10
        if (flags.debuggingBlocked) score += 10
        if (flags.appLinkingBlocked) score += 10
        if (flags.zeroBridge) score += 15
        if (_prefs.value.vpnMode != VpnMode.DISABLED) score += 15
        return score
    }

    fun setToggle(key: String, value: Boolean) {
        if (decoyMode) return
        PolicyHardeningManager.setBooleanPref(getApplication(), key, value)
        SettingsManager.getInstance().applyAll()
        _prefs.value = readPrefs()
    }

    fun setFlagSecure(value: Boolean) {
        if (decoyMode) return
        SecureStorageManager.setBoolean(SecureStorageManager.KEY_FLAG_SECURE, value)
        _prefs.value = readPrefs()
    }

    fun refreshPersonalCaptureState() {
        _personalCaptureServiceEnabled.value =
            PersonalCaptureTileService.isAccessibilityServiceEnabled(getApplication())
    }

    fun setPersonalCaptureGuard(value: Boolean) {
        if (decoyMode) return
        LocalStorageManager.getInstance()
            .setBoolean(LocalStorageManager.PREF_PERSONAL_CAPTURE_GUARD, value)
        _prefs.value = readPrefs()
    }

    fun openPersonalCaptureAccessibilitySettings() {
        if (decoyMode) return
        val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            getApplication<Application>().startActivity(intent)
        } catch (e: RuntimeException) {
            // Settings unavailable on this build
        }
    }

    fun setAllowExternalShortcuts(value: Boolean) {
        if (decoyMode) return
        LocalStorageManager.getInstance().setBoolean(LocalStorageManager.PREF_ALLOW_EXTERNAL_SHORTCUTS, value)
        _prefs.value = readPrefs()
    }

    fun setAutoLockTimeout(seconds: Int) {
        if (decoyMode) return
        LocalStorageManager.getInstance().setInt(LocalStorageManager.PREF_AUTO_LOCK_TIMEOUT, seconds)
        _prefs.value = readPrefs()
        // Re-arm the alarm against the new deadline
        VaultInactivityLock.touch()
    }

    fun setFileSanitizer(value: Boolean) {
        if (decoyMode) return
        PolicyHardeningManager.setBooleanPref(getApplication(), PolicyFlags.PREF_FILE_SANITIZER, value)
        _prefs.value = readPrefs()
    }

    fun setGallerySanitizer(value: Boolean) {
        if (decoyMode) return
        PolicyHardeningManager.setBooleanPref(getApplication(), PolicyFlags.PREF_GALLERY_SANITIZER, value)
        _prefs.value = readPrefs()
        if (value) {
            sanitizeWorkGalleryNow()
        }
    }

    fun setVpnMode(mode: VpnMode) {
        if (decoyMode) return
        if (mode == VpnMode.DISABLED) {
            CommunityVpnConnector.deactivate(getApplication())
        } else {
            PolicyHardeningManager.setStringPref(getApplication(), PolicyFlags.PREF_VPN_MODE, mode.name)
        }
        _prefs.value = readPrefs()
    }

    fun activateVpn(packageName: String, mode: VpnMode) {
        if (decoyMode) return
        val preVerified = mode == VpnMode.COMMUNITY_OPT_IN &&
            packageName in _verifiedCommunity.value
        if (mode == VpnMode.COMMUNITY_OPT_IN && !preVerified) {
            _message.value = R.string.ph_vpn_unverified
            return
        }
        val ok = CommunityVpnConnector.activate(getApplication(), packageName, mode, preVerified)
        _message.value = if (ok) R.string.ph_vpn_activated else R.string.ph_action_failed
        _prefs.value = readPrefs()
    }

    fun setDisguise(disguise: Disguise) {
        if (decoyMode) return
        val ok = DisguiseManager.apply(getApplication(), disguise)
        _message.value = if (ok) R.string.ph_disguise_applied else R.string.ph_action_failed
        _prefs.value = readPrefs()
    }

    // === Vault ===

    fun unlockWithPin(pin: String): VaultLockState {
        val state = PhantomVaultAuth.unlockWithPin(getApplication(), pin)
        // A fresh session starts a new inactivity window (real and decoy alike).
        if (state != VaultLockState.LOCKED) VaultInactivityLock.touch()
        if (state == VaultLockState.UNLOCKED_REAL) {
            startServices()
            syncPrivacyShield()
        }
        return state
    }

    fun onBiometricSuccess() {
        val state = PhantomVaultAuth.unlockWithBiometric()
        if (state != VaultLockState.LOCKED) VaultInactivityLock.touch()
        if (state == VaultLockState.UNLOCKED_REAL) {
            startServices()
            syncPrivacyShield()
        }
    }

    fun lockVault() {
        PhantomVaultAuth.lock()
    }

    fun setupMasterPin(pin: String): Boolean {
        if (decoyMode) return false
        val ok = PhantomVaultAuth.setupMasterPin(pin)
        if (ok) {
            // The PIN was just verified by setup; open the real session with it
            PhantomVaultAuth.unlockWithPin(getApplication(), pin)
            VaultInactivityLock.touch()
            startServices()
        }
        _prefs.value = readPrefs()
        return ok
    }

    fun setupDuressPin(pin: String, action: DuressAction): Boolean {
        if (decoyMode) return false
        val ok = PhantomVaultAuth.setupDuressPin(pin, action)
        _prefs.value = readPrefs()
        return ok
    }

    fun clearDuressPin() {
        if (decoyMode) return
        PhantomVaultAuth.clearDuressPin()
        _prefs.value = readPrefs()
    }

    fun setBiometricEnabled(enabled: Boolean) {
        if (decoyMode) return
        PhantomVaultAuth.setBiometricEnabled(enabled)
        _prefs.value = readPrefs()
    }

    fun panicFreezeAll() {
        if (decoyMode) return
        PhantomVaultAuth.panicFreezeAll(getApplication())
        _message.value = R.string.ph_panic_frozen
    }

    fun panicWipeProfile() {
        if (decoyMode) return
        PhantomVaultAuth.panicWipeProfile(getApplication())
        _message.value = R.string.ph_panic_wiped
    }

    // === Shizuku ===

    fun requestShizukuPermission() {
        if (decoyMode) return
        ShizukuPrivilegeBridge.requestPermission()
    }

    fun bindShizuku() {
        if (decoyMode) return
        val ok = ShizukuPrivilegeBridge.bind(getApplication())
        if (!ok) _message.value = R.string.ph_shizuku_unavailable
    }

    fun openShizukuApp() {
        if (decoyMode) return
        val app = getApplication<Application>()
        val launch = app.packageManager.getLaunchIntentForPackage("moe.shizuku.privileged.api")
        if (launch != null) {
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            app.startActivity(launch)
        } else {
            _message.value = R.string.ph_shizuku_not_installed
        }
    }

    fun retryShizukuConnection() {
        if (decoyMode) return
        when (ShizukuPrivilegeBridge.recheck(getApplication())) {
            ShizukuPrivilegeBridge.State.UNAVAILABLE ->
                _message.value = R.string.ph_shizuku_unavailable
            ShizukuPrivilegeBridge.State.PERMISSION_NEEDED ->
                requestShizukuPermission()
            ShizukuPrivilegeBridge.State.READY ->
                bindShizuku()
            ShizukuPrivilegeBridge.State.BOUND -> {}
        }
    }

    fun setPrivacyShield(enabled: Boolean) {
        if (decoyMode || _shieldBusy.value) return
        val userId = _workUserId.value
        if (userId < 0) {
            _message.value = R.string.ph_action_failed
            return
        }
        _shieldBusy.value = true
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val result = if (enabled) {
                    shield.enable(userId, currentShieldTargets())
                } else {
                    shield.disable(userId)
                }
                _shieldStatus.value = shield.status()
                _message.value = when (result) {
                    AppOpsPrivacyShield.Result.ShizukuRequired -> R.string.ph_shizuku_unavailable
                    AppOpsPrivacyShield.Result.Success ->
                        if (enabled) R.string.ph_privacy_shield_enabled
                        else R.string.ph_privacy_shield_disabled
                }
            } finally {
                _shieldBusy.value = false
            }
        }
    }

    // Re-asserts the shield over the work profile: clears a pending re-sync and
    // covers any package installed/cloned since the last pass. Idempotent and
    // binder-cheap because already-covered packages are skipped.
    private fun syncPrivacyShield() {
        if (decoyMode) return
        if (!shield.status().enabled) return
        val userId = _workUserId.value
        if (userId < 0) return
        val targets = currentShieldTargets()
        viewModelScope.launch(Dispatchers.IO) {
            shield.resyncIfPending(userId, targets)
            for (target in targets) shield.applyToPackageIfEnabled(userId, target)
            _shieldStatus.value = shield.status()
        }
    }

    private fun currentShieldTargets(): List<ShieldTarget> =
        _appsWork.value.map { ShieldTarget(it.wrapper.packageName, isPureSystem(it.wrapper)) }

    private fun isPureSystem(wrapper: ApplicationInfoWrapper): Boolean {
        val flags = wrapper.info.flags
        return (flags and ApplicationInfo.FLAG_SYSTEM) != 0 &&
            (flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0
    }

    // === Temporary permissions (work profile, Profile Owner) ===

    fun refreshTempPerms() {
        val service = bridge.work.value ?: return
        viewModelScope.launch(Dispatchers.IO) { loadTempPerms(service) }
    }

    fun setTempPermsEnabled(enabled: Boolean) {
        if (decoyMode) return
        val service = bridge.work.value ?: return
        viewModelScope.launch(Dispatchers.IO) {
            try {
                service.setTempPermsConfig(enabled, _tempPermsConfig.value.durationMinutes)
                loadTempPerms(service)
                _message.value = if (enabled) R.string.ph_temp_perms_enabled else R.string.ph_temp_perms_disabled
            } catch (e: RemoteException) {
                _message.value = R.string.ph_action_failed
            }
        }
    }

    fun setTempPermsDuration(minutes: Int) {
        if (decoyMode) return
        val service = bridge.work.value ?: return
        viewModelScope.launch(Dispatchers.IO) {
            try {
                service.setTempPermsConfig(_tempPermsConfig.value.enabled, minutes)
                loadTempPerms(service)
            } catch (e: RemoteException) {
                _message.value = R.string.ph_action_failed
            }
        }
    }

    fun markPermissionPermanent(packageName: String, permission: String, permanent: Boolean) {
        if (decoyMode) return
        val service = bridge.work.value ?: return
        viewModelScope.launch(Dispatchers.IO) {
            try {
                service.markPermissionPermanent(packageName, permission, permanent)
                loadTempPerms(service)
            } catch (e: RemoteException) {
                _message.value = R.string.ph_action_failed
            }
        }
    }

    fun grantPermissionTemporarily(packageName: String, permission: String, minutes: Int) {
        if (decoyMode) return
        val service = bridge.work.value ?: return
        viewModelScope.launch(Dispatchers.IO) {
            try {
                service.grantPermissionTemporarily(packageName, permission, minutes)
                loadTempPerms(service)
            } catch (e: RemoteException) {
                _message.value = R.string.ph_action_failed
            }
        }
    }

    fun revokePermissionNow(packageName: String, permission: String) {
        if (decoyMode) return
        val service = bridge.work.value ?: return
        viewModelScope.launch(Dispatchers.IO) {
            try {
                service.revokePermissionNow(packageName, permission)
                loadTempPerms(service)
            } catch (e: RemoteException) {
                _message.value = R.string.ph_action_failed
            }
        }
    }

    private fun loadTempPerms(service: IShelterService) {
        val json = try {
            service.tempPermsSnapshotJson
        } catch (e: RemoteException) {
            return
        }
        try {
            val root = JSONObject(json)
            _tempPermsConfig.value = TempPermsConfig(
                root.optBoolean("enabled", false),
                root.optInt("durationMinutes", 15)
            )
            val map = HashMap<String, List<TempPermEntry>>()
            val packages = root.optJSONArray("packages") ?: JSONArray()
            for (i in 0 until packages.length()) {
                val p = packages.getJSONObject(i)
                val perms = p.getJSONArray("permissions")
                val list = ArrayList<TempPermEntry>(perms.length())
                for (j in 0 until perms.length()) {
                    val o = perms.getJSONObject(j)
                    val permission = o.getString("permission")
                    list.add(
                        TempPermEntry(
                            permission = permission,
                            label = o.optString("label", permission),
                            granted = o.optBoolean("granted", false),
                            permanent = o.optBoolean("permanent", false),
                            expireAt = o.optLong("expireAt", 0L)
                        )
                    )
                }
                map[p.getString("packageName")] = list
            }
            _tempPermsSnapshot.value = map
        } catch (e: org.json.JSONException) {
            // Malformed snapshot; keep the previous state
        }
    }

    // === Cloned-app updates (native 1:1 personal -> work, manual) ===

    fun checkCloneUpdates(clearFailures: Boolean = false, notify: Boolean = false) {
        if (clearFailures) _failedUpdates.value = emptyMap()
        val personal = _appsMain.value
            .filter { !it.wrapper.isSystem && it.wrapper.packageName != BuildConfig.APPLICATION_ID }
            .associate { it.wrapper.packageName to it.wrapper.versionCode }
        val work = _appsWork.value
            .filter { !it.wrapper.isSystem && it.wrapper.packageName != BuildConfig.APPLICATION_ID }
            .associate { it.wrapper.packageName to it.wrapper.versionCode }
        val failures = _failedUpdates.value
        val infos = CloneUpdateChecker.evaluateAll(personal, work).map { info ->
            val err = failures[info.packageName]
            if (err != null) info.copy(state = CloneUpdateState.FAILED, error = err) else info
        }
        _cloneUpdates.value = infos
        if (notify && _servicesReady.value) {
            notifyCloneUpdates(CloneUpdateChecker.updatable(infos).size)
        }
    }

    fun updateClone(packageName: String) {
        if (decoyMode) return
        viewModelScope.launch(Dispatchers.IO) {
            val ok = performUpdate(packageName)
            withContext(Dispatchers.Main) {
                if (ok) {
                    _failedUpdates.value = _failedUpdates.value - packageName
                    _message.value = R.string.ph_clone_updated
                    refreshApps()
                } else {
                    _failedUpdates.value = _failedUpdates.value + (packageName to updateFailReason())
                    _message.value = R.string.ph_clone_update_failed
                    checkCloneUpdates()
                }
            }
        }
    }

    fun updateAllClones() {
        if (decoyMode || _updatingAll.value) return
        val targets = CloneUpdateChecker.updatable(_cloneUpdates.value).map { it.packageName }
        if (targets.isEmpty()) return
        _updatingAll.value = true
        viewModelScope.launch(Dispatchers.IO) {
            var done = 0
            for (pkg in targets) {
                withContext(Dispatchers.Main) {
                    _updateProgress.value = CloneUpdateProgress(done, targets.size, pkg)
                }
                val ok = performUpdate(pkg)
                withContext(Dispatchers.Main) {
                    if (ok) {
                        _failedUpdates.value = _failedUpdates.value - pkg
                        refreshApps()
                    } else {
                        _failedUpdates.value = _failedUpdates.value + (pkg to updateFailReason())
                    }
                    done++
                    _updateProgress.value = CloneUpdateProgress(done, targets.size, pkg)
                }
            }
            withContext(Dispatchers.Main) {
                _updatingAll.value = false
                _updateProgress.value = null
                checkCloneUpdates()
                _message.value = R.string.ph_clone_update_all_done
            }
        }
    }

    // Reuses the work service's installApp (same package + cert => in-place update
    // preserving data and push). Awaits the multi-stage F23 install callback so
    // updates never run concurrently and no session is left hanging.
    private suspend fun performUpdate(packageName: String): Boolean {
        val service = bridge.work.value ?: return false
        val origin = _appsMain.value.find { it.wrapper.packageName == packageName }?.wrapper ?: return false
        val deferred = CompletableDeferred<Int>()
        return try {
            service.installApp(origin, object : IAppInstallCallback.Stub() {
                override fun callback(result: Int) {
                    deferred.complete(result)
                }
            })
            val result = withTimeoutOrNull(180_000L) { deferred.await() }
            result == android.app.Activity.RESULT_OK
        } catch (e: RemoteException) {
            false
        }
    }

    private fun updateFailReason(): String =
        getApplication<Application>().getString(R.string.ph_clone_update_failed_reason)

    private fun notifyCloneUpdates(count: Int) {
        val app = getApplication<Application>()
        val nm = app.getSystemService(NotificationManager::class.java) ?: return
        if (count <= 0) {
            nm.cancel(CLONE_UPDATE_NOTIF_ID)
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(
                NotificationChannel(
                    CLONE_UPDATE_CHANNEL,
                    app.getString(R.string.ph_clone_updates_title),
                    NotificationManager.IMPORTANCE_LOW
                )
            )
        }
        val launch = app.packageManager.getLaunchIntentForPackage(app.packageName)
        val pi = launch?.let {
            PendingIntent.getActivity(app, 0, it, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        }
        val notification = NotificationCompat.Builder(app, CLONE_UPDATE_CHANNEL)
            .setSmallIcon(R.drawable.ic_notification_white_24dp)
            .setContentTitle(app.getString(R.string.ph_clone_updates_title))
            .setContentText(app.getString(R.string.ph_clone_updates_summary, count))
            .setNumber(count)
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()
        nm.notify(CLONE_UPDATE_NOTIF_ID, notification)
    }

    fun consumeMessage() {
        _message.value = null
    }

    private fun readPrefs(): PrefsState {
        val storage = LocalStorageManager.getInstance()
        val toggles = PolicyFlags.defaults().keys.associateWith { key ->
            storage.getBoolean(key, PolicyFlags.defaults().getValue(key))
        }
        return PrefsState(
            toggles = toggles,
            vpnMode = VpnMode.fromName(storage.getString(PolicyFlags.PREF_VPN_MODE)),
            vpnPackage = storage.getString(PolicyFlags.PREF_VPN_PACKAGE),
            disguise = DisguiseManager.active(getApplication()),
            biometricEnabled = PhantomVaultAuth.isBiometricEnabled(),
            hasDuress = PhantomVaultAuth.hasDuressPin(),
            duressAction = PhantomVaultAuth.duressAction(),
            vaultConfigured = PhantomVaultAuth.isConfigured(),
            flagSecure = SecureStorageManager.getBoolean(SecureStorageManager.KEY_FLAG_SECURE, true),
            allowExternalShortcuts = storage.getBoolean(LocalStorageManager.PREF_ALLOW_EXTERNAL_SHORTCUTS, true),
            fileSanitizer = storage.getBoolean(PolicyFlags.PREF_FILE_SANITIZER, true),
            gallerySanitizer = storage.getBoolean(PolicyFlags.PREF_GALLERY_SANITIZER, true),
            autoLockTimeout = storage.getInt(
                LocalStorageManager.PREF_AUTO_LOCK_TIMEOUT,
                LocalStorageManager.DEFAULT_AUTO_LOCK_TIMEOUT_SECONDS
            ),
            personalCaptureGuard = storage.getBoolean(
                LocalStorageManager.PREF_PERSONAL_CAPTURE_GUARD, true
            )
        )
    }

    override fun onCleared() {
        super.onCleared()
        if (::bridge.isInitialized) {
            bridge.destroy()
        }
        ShizukuPrivilegeBridge.unbind()
    }
}
