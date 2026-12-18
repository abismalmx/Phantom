package dev.phantom.app.ui.vault

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import dev.phantom.app.R
import dev.phantom.app.privilege.ShizukuPrivilegeBridge
import dev.phantom.app.security.policy.PolicyFlags
import dev.phantom.app.security.vpn.VpnMode

@Composable
fun DashboardScreen(
    vm: VaultViewModel,
    decoy: Boolean,
    onSetup: () -> Unit,
    onOpenSettings: () -> Unit = {}
) {
    val prefs by vm.prefs.collectAsState()
    val shizuku by vm.shizukuState.collectAsState()
    val failure by vm.failure.collectAsState()
    val ready by vm.servicesReady.collectAsState()
    val separateWorkLock by vm.separateWorkLock.collectAsState()
    val safeImes by vm.safeImes.collectAsState()
    var showWipeConfirm by remember { mutableStateOf(false) }

    val workAvailable = !decoy && failure == null && ready

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 8.dp)
    ) {
        ProfileOverview(connected = workAvailable, score = if (workAvailable) vm.securityScore() else null)
        if (!workAvailable) {
            if (remember(failure, ready) { vm.isWorkProfilePaused() }) {
                // The system paused the profile: no retry can work until the
                // user resumes it, so tell them exactly where.
                SectionCard(stringResource(R.string.ph_work_paused)) {
                    Text(
                        stringResource(R.string.ph_work_paused_desc),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Button(
                        onClick = { vm.resumeWorkProfile() },
                        modifier = Modifier.padding(top = 12.dp)
                    ) {
                        Text(stringResource(R.string.ph_resume_work))
                    }
                }
            } else if (remember(failure, ready) { vm.workProfileExists() }) {
                // The profile exists; only the handshake is down. Never show
                // "set up" to an owner who already did.
                SectionCard(stringResource(R.string.ph_work_found)) {
                    Text(
                        stringResource(R.string.ph_work_found_desc),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Button(
                        onClick = { vm.retryServices() },
                        modifier = Modifier.padding(top = 12.dp)
                    ) {
                        Text(stringResource(R.string.ph_reconnect))
                    }
                }
            } else {
                // Visually identical to a clean installation with no work profile
                SectionCard(stringResource(R.string.ph_setup_profile)) {
                    Text(
                        stringResource(R.string.ph_setup_profile_desc),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Button(onClick = onSetup, modifier = Modifier.padding(top = 12.dp)) {
                        Text(stringResource(R.string.ph_setup_profile))
                    }
                }
            }
            return@Column
        }

        val flags = vm.currentFlags()

        val workStorageGranted by vm.workStorageGranted.collectAsState()
        val context = LocalContext.current
        var notifGranted by remember {
            mutableStateOf(
                Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                    ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.POST_NOTIFICATIONS
                    ) == PackageManager.PERMISSION_GRANTED
            )
        }
        val notifLauncher = rememberLauncherForActivityResult(
            ActivityResultContracts.RequestPermission()
        ) { granted -> notifGranted = granted }

        val completedSteps = listOf(
            separateWorkLock,
            prefs.vaultConfigured,
            prefs.hasDuress,
            workStorageGranted,
            notifGranted
        ).count { it }

        SectionCard(stringResource(R.string.ph_panic)) {
            Text(stringResource(R.string.ph_ui_urgent_desc), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 12.dp))
            Button(
                onClick = { vm.panicFreezeAll() },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(R.string.ph_panic_freeze))
            }
            OutlinedButton(
                onClick = { showWipeConfirm = true },
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
            ) {
                Text(stringResource(R.string.ph_panic_wipe))
            }
        }

        SectionCard(stringResource(R.string.ph_assistant_title)) {
            Text(
                stringResource(R.string.ph_assistant_progress, completedSteps, 5),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.secondary
            )
            if (completedSteps == 5) {
                Text(
                    stringResource(R.string.ph_assistant_all_done),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(top = 6.dp)
                )
            } else {
                if (!separateWorkLock) {
                    AssistantStepRow(
                        title = stringResource(R.string.ph_assistant_work_lock),
                        subtitle = stringResource(R.string.ph_assistant_work_lock_desc),
                        actionLabel = stringResource(R.string.ph_assistant_configure),
                        onClick = { vm.openWorkProfileLockSetup() }
                    )
                }
                if (!prefs.vaultConfigured) {
                    AssistantStepRow(
                        title = stringResource(R.string.ph_assistant_master_pin),
                        subtitle = null,
                        actionLabel = stringResource(R.string.ph_assistant_configure),
                        onClick = onOpenSettings
                    )
                }
                if (!prefs.hasDuress) {
                    AssistantStepRow(
                        title = stringResource(R.string.ph_assistant_duress_pin),
                        subtitle = null,
                        actionLabel = stringResource(R.string.ph_assistant_configure),
                        onClick = onOpenSettings
                    )
                }
                if (!workStorageGranted) {
                    AssistantStepRow(
                        title = stringResource(R.string.ph_assistant_storage),
                        subtitle = null,
                        actionLabel = stringResource(R.string.ph_assistant_configure),
                        onClick = { vm.openWorkStorageSettings() }
                    )
                }
                if (!notifGranted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    AssistantStepRow(
                        title = stringResource(R.string.ph_assistant_notifications),
                        subtitle = null,
                        actionLabel = stringResource(R.string.ph_assistant_enable),
                        onClick = { notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }
                    )
                }
            }
        }

        SectionCard(stringResource(R.string.ph_posture_title)) {
            PostureRow(
                stringResource(R.string.ph_profile_owner), true,
                stringResource(R.string.ph_state_active), stringResource(R.string.ph_state_inactive)
            )
            PostureRow(
                stringResource(R.string.ph_shizuku),
                shizuku == ShizukuPrivilegeBridge.State.BOUND,
                stringResource(R.string.ph_state_active), stringResource(R.string.ph_state_inactive)
            )
            PostureRow(
                stringResource(R.string.ph_vpn_lockdown),
                prefs.vpnMode != VpnMode.DISABLED,
                stringResource(R.string.ph_state_active), stringResource(R.string.ph_state_inactive)
            )
            PostureRow(
                stringResource(R.string.ph_toggle_capture), flags.screenCaptureDisabled,
                stringResource(R.string.ph_state_blocked), stringResource(R.string.ph_state_leaking)
            )
            PostureRow(
                stringResource(R.string.ph_toggle_clipboard), flags.clipboardBlocked,
                stringResource(R.string.ph_state_blocked), stringResource(R.string.ph_state_leaking)
            )
            PostureRow(
                stringResource(R.string.ph_toggle_contacts), flags.contactsBlocked,
                stringResource(R.string.ph_state_blocked), stringResource(R.string.ph_state_leaking)
            )
            PostureRow(
                stringResource(R.string.ph_toggle_microphone), flags.microphoneDisabled,
                stringResource(R.string.ph_state_blocked), stringResource(R.string.ph_state_leaking)
            )
            PostureRow(
                stringResource(R.string.ph_toggle_usb), flags.usbBlocked,
                stringResource(R.string.ph_state_blocked), stringResource(R.string.ph_state_leaking)
            )
            PostureRow(
                stringResource(R.string.ph_toggle_debug), flags.debuggingBlocked,
                stringResource(R.string.ph_state_blocked), stringResource(R.string.ph_state_leaking)
            )
            PostureRow(
                stringResource(R.string.ph_toggle_app_linking), flags.appLinkingBlocked,
                stringResource(R.string.ph_state_blocked), stringResource(R.string.ph_state_leaking)
            )
            PostureRow(
                stringResource(R.string.ph_toggle_zero_bridge), flags.zeroBridge,
                stringResource(R.string.ph_state_active), stringResource(R.string.ph_state_inactive)
            )
        }

        if (prefs.vaultConfigured) {
            TextButton(
                onClick = { vm.lockVault() },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
            ) {
                Text(stringResource(R.string.ph_lock_vault))
            }
        }
    }

    if (showWipeConfirm) {
        AlertDialog(
            onDismissRequest = { showWipeConfirm = false },
            title = { Text(stringResource(R.string.ph_panic_wipe_confirm)) },
            text = { Text(stringResource(R.string.ph_panic_wipe_warning)) },
            confirmButton = {
                TextButton(onClick = {
                    showWipeConfirm = false
                    vm.panicWipeProfile()
                }) {
                    Text(stringResource(R.string.ph_confirm), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showWipeConfirm = false }) {
                    Text(stringResource(R.string.ph_cancel))
                }
            }
        )
    }
}

@Composable
private fun AssistantStepRow(
    title: String,
    subtitle: String?,
    actionLabel: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text(title, style = MaterialTheme.typography.bodyMedium)
            if (subtitle != null) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        OutlinedButton(onClick = onClick) {
            Text(actionLabel)
        }
    }
}
