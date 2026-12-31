package dev.phantom.app.ui.vault

import android.content.Intent
import android.content.ActivityNotFoundException
import android.net.Uri
import android.os.Bundle
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.res.stringResource
import dev.phantom.app.R
import dev.phantom.app.BuildConfig
import dev.phantom.app.update.ReleaseUpdateChecker
import dev.phantom.app.privilege.ShizukuPrivilegeBridge
import dev.phantom.app.security.auth.PhantomVaultAuth
import dev.phantom.app.security.auth.ScreenSecurity
import dev.phantom.app.security.auth.VaultInactivityLock
import dev.phantom.app.security.auth.VaultLockState
import dev.phantom.app.ui.SetupWizardActivity
import dev.phantom.app.util.LocalStorageManager
import dev.phantom.app.util.SettingsManager
import dev.phantom.app.util.Utility

class VaultActivity : AppCompatActivity() {
    private lateinit var bridge: ServiceBridge
    private val vm: VaultViewModel by viewModels()

    private val setupLauncher = registerForActivityResult(
        SetupWizardActivity.SetupWizardContract()
    ) { ok ->
        if (ok) {
            SettingsManager.getInstance().applyAll()
            vm.startServices()
        }
        // On cancel (including the wizard being cleared by a singleTask
        // relaunch) stay open: the dashboard shows the setup card.
    }

    private val resumeSetupLauncher = registerForActivityResult(
        SetupWizardActivity.ResumeSetupContract()
    ) { ok ->
        if (ok) vm.startServices()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        ScreenSecurity.apply(this)
        VaultInactivityLock.initialize(this)
        ShizukuPrivilegeBridge.init(this)
        vm.setPendingShortcutPkg(intent?.getStringExtra("pending_shortcut_pkg"))

        bridge = ServiceBridge(this)
        vm.attach(bridge)

        setContent {
            PhantomTheme {
                PhantomRoot(vm, this, onSetup = {
                    if (vm.decoyMode) return@PhantomRoot
                    setupLauncher.launch(null)
                })
            }
        }

        val storage = LocalStorageManager.getInstance()
        val state = PhantomVaultAuth.lockState.value
        // Set decoy mode synchronously so a recreated activity never binds real
        // services before the LaunchedEffect runs (decoy race).
        vm.decoyMode = state == VaultLockState.UNLOCKED_DECOY
        val vaultLocked = PhantomVaultAuth.isConfigured() && state == VaultLockState.LOCKED
        when {
            vaultLocked -> {
                // Lock screen is rendered by PhantomRoot; services start after unlock
            }
            vm.decoyMode -> {
                // Decoy session: no real services and no provisioning wizard.
            }
            storage.getBoolean(LocalStorageManager.PREF_IS_SETTING_UP) &&
                !Utility.isWorkProfileAvailable(this) -> resumeSetupLauncher.launch(null)
            !storage.getBoolean(LocalStorageManager.PREF_HAS_SETUP) -> setupLauncher.launch(null)
            else -> {
                SettingsManager.getInstance().applyAll()
                vm.startServices()
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        vm.setPendingShortcutPkg(intent.getStringExtra("pending_shortcut_pkg"))
    }

    override fun onResume() {
        super.onResume()
        vm.refreshSecurityChecklist()
        vm.refreshPersonalCaptureState()
        vm.refreshExactAlarmState()
        // Returning from system settings (e.g. after setting the work profile
        // lock) must not leave a stale failed handshake behind.
        if (PhantomVaultAuth.lockState.value == VaultLockState.UNLOCKED_REAL &&
            !vm.servicesReady()
        ) {
            vm.startServices()
        }
    }

    override fun onStart() {
        super.onStart()
        // Covers a return after the phone was locked, after another app was in
        // front, and after the alarm could not fire (Doze, process frozen).
        VaultInactivityLock.lockIfExpired()
    }

    override fun onStop() {
        super.onStop()
        // 0s means "lock as soon as it leaves the foreground"; otherwise the
        // alarm is armed so the vault closes while Phantom is in the background.
        VaultInactivityLock.onAppBackgrounded()
    }

    override fun onUserInteraction() {
        super.onUserInteraction()
        VaultInactivityLock.touch()
    }
}

@Composable
private fun PhantomRoot(vm: VaultViewModel, activity: AppCompatActivity, onSetup: () -> Unit) {
    val lockState by vm.lockState.collectAsState()
    val prefs by vm.prefs.collectAsState()
    val message by vm.message.collectAsState()
    val servicesReady by vm.servicesReady.collectAsState()
    val pendingShortcut by vm.pendingShortcutPkg.collectAsState()
    var tab by rememberSaveable { mutableStateOf(0) }

    var availableUpdate by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        availableUpdate = ReleaseUpdateChecker.latestNewerThan(BuildConfig.VERSION_NAME)
    }
    if (availableUpdate != null &&
        (lockState == VaultLockState.UNLOCKED_REAL || !prefs.vaultConfigured) &&
        lockState != VaultLockState.UNLOCKED_DECOY && lockState != VaultLockState.LOCKED
    ) {
        AlertDialog(
            onDismissRequest = { availableUpdate = null },
            title = { Text(stringResource(R.string.ph_updates_title)) },
            text = { Text(stringResource(R.string.ph_updates_available, availableUpdate.orEmpty())) },
            confirmButton = {
                TextButton(onClick = {
                    try {
                        activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(ReleaseUpdateChecker.RELEASES_URL)))
                    } catch (_: ActivityNotFoundException) {
                        // No browser is available on this device.
                    }
                    availableUpdate = null
                }) { Text(stringResource(R.string.ph_updates_open)) }
            },
            dismissButton = {
                TextButton(onClick = { availableUpdate = null }) {
                    Text(stringResource(R.string.ph_cancel))
                }
            }
        )
    }

    val snackbarState = androidx.compose.runtime.remember { androidx.compose.material3.SnackbarHostState() }
    LaunchedEffect(lockState) {
        vm.decoyMode = lockState == VaultLockState.UNLOCKED_DECOY
        if (lockState == VaultLockState.UNLOCKED_DECOY) {
            vm.consumePendingShortcutPkg()
        }
    }
    LaunchedEffect(lockState, servicesReady, pendingShortcut) {
        if ((lockState == VaultLockState.UNLOCKED_REAL || !prefs.vaultConfigured) &&
            servicesReady && pendingShortcut != null
        ) {
            vm.consumePendingShortcutPkg()?.let { pkg ->
                vm.launchApp(pkg)
            }
        }
    }
    LaunchedEffect(message) {
        message?.let {
            snackbarState.showSnackbar(activity.getString(it))
            vm.consumeMessage()
        }
    }

    // "Alarms & reminders" (SCHEDULE_EXACT_ALARM) is what makes the inactivity
    // timer exact. Never shown in a decoy session: it must look like a clean
    // install.
    val exactAlarmGranted by vm.exactAlarmGranted.collectAsState()
    val exactAlarmPromptDismissed by vm.exactAlarmPromptDismissed.collectAsState()
    if (lockState == VaultLockState.UNLOCKED_REAL && prefs.vaultConfigured &&
        !exactAlarmGranted && !exactAlarmPromptDismissed
    ) {
        AlertDialog(
            onDismissRequest = { vm.dismissExactAlarmPrompt() },
            title = { Text(stringResource(R.string.ph_exact_alarm_title)) },
            text = { Text(stringResource(R.string.ph_exact_alarm_desc)) },
            confirmButton = {
                TextButton(onClick = { vm.openExactAlarmSettings() }) {
                    Text(stringResource(R.string.ph_exact_alarm_grant))
                }
            },
            dismissButton = {
                TextButton(onClick = { vm.dismissExactAlarmPrompt() }) {
                    Text(stringResource(R.string.ph_exact_alarm_later))
                }
            }
        )
    }

    if (lockState == VaultLockState.LOCKED && prefs.vaultConfigured) {
        LockScreen(vm, activity)
        return
    }

    // A decoy session is visually indistinguishable from a clean, empty install
    val decoy = lockState == VaultLockState.UNLOCKED_DECOY

    VaultShell(
        tab = tab,
        onTab = { tab = it },
        onLock = if (prefs.vaultConfigured && !decoy) ({ vm.lockVault() }) else null,
        snackbarHost = { androidx.compose.material3.SnackbarHost(snackbarState) }
    ) {
        when (tab) {
            0 -> DashboardScreen(vm, decoy, onSetup, onOpenSettings = { tab = 3 })
            1 -> AppsScreen(vm, decoy)
            2 -> PrivacyScreen(vm, decoy)
            else -> SettingsScreen(vm, decoy)
        }
    }
}
