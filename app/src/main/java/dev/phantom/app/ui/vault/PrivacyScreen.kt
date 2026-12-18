package dev.phantom.app.ui.vault

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.phantom.app.R
import dev.phantom.app.privilege.ShizukuPrivilegeBridge

private val TEMP_PERMS_DURATIONS = listOf(5, 15, 30, 60)

@Composable
fun PrivacyScreen(vm: VaultViewModel, decoy: Boolean) {
    val prefs by vm.prefs.collectAsState()
    val shizuku by vm.shizukuState.collectAsState()
    val workStorageGranted by vm.workStorageGranted.collectAsState()
    val shieldStatus by vm.shieldStatus.collectAsState()
    val shieldBusy by vm.shieldBusy.collectAsState()
    val tempPerms by vm.tempPermsConfig.collectAsState()
    val workReady by vm.servicesReady.collectAsState()
    val captureServiceEnabled by vm.personalCaptureServiceEnabled.collectAsState()

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 8.dp)
    ) {
        PageIntro(stringResource(R.string.ph_ui_privacy_title), stringResource(R.string.ph_ui_privacy_desc))
        if (!decoy) {
            SectionCard(stringResource(R.string.ph_personal_capture_title)) {
                ToggleRow(
                    stringResource(R.string.ph_personal_capture_toggle),
                    checked = prefs.personalCaptureGuard && captureServiceEnabled,
                    subtitle = stringResource(R.string.ph_personal_capture_desc),
                    enabled = captureServiceEnabled
                ) { vm.setPersonalCaptureGuard(it) }
                if (!captureServiceEnabled) {
                    Text(
                        stringResource(R.string.ph_personal_capture_service_off),
                        style = MaterialTheme.typography.bodySmall,
                        color = PhantomStatusWarning,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                    Button(
                        onClick = { vm.openPersonalCaptureAccessibilitySettings() },
                        modifier = Modifier.padding(top = 8.dp)
                    ) {
                        Text(stringResource(R.string.ph_personal_capture_enable_service))
                    }
                } else {
                    Text(
                        stringResource(if (prefs.personalCaptureGuard) R.string.ph_personal_capture_service_on
                            else R.string.ph_ui_capture_paused),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (prefs.personalCaptureGuard) PhantomStatusOk else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
            }

            SectionCard(stringResource(R.string.ph_settings_temp_perms)) {
                ToggleRow(
                    stringResource(R.string.ph_temp_perms_toggle),
                    checked = tempPerms.enabled,
                    subtitle = stringResource(R.string.ph_temp_perms_toggle_desc),
                    enabled = workReady
                ) { vm.setTempPermsEnabled(it) }
                if (!workReady) {
                    Text(
                        stringResource(R.string.ph_temp_perms_requires_work),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
                if (tempPerms.enabled) {
                    Text(
                        stringResource(R.string.ph_temp_perms_duration),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                    for (minutes in TEMP_PERMS_DURATIONS) {
                        VpnModeOption(
                            stringResource(R.string.ph_temp_perms_duration_option, minutes),
                            tempPerms.durationMinutes == minutes
                        ) { vm.setTempPermsDuration(minutes) }
                    }
                }
            }

            SectionCard(stringResource(R.string.ph_privacy_media_card)) {
                ToggleRow(stringResource(R.string.ph_file_sanitizer), prefs.fileSanitizer) {
                    vm.setFileSanitizer(it)
                }
                ToggleRow(
                    stringResource(R.string.ph_gallery_sanitizer),
                    prefs.gallerySanitizer,
                    subtitle = stringResource(R.string.ph_gallery_sanitizer_desc)
                ) { vm.setGallerySanitizer(it) }
                if (prefs.gallerySanitizer) {
                    if (!workStorageGranted) {
                        ActionRow(stringResource(R.string.ph_gallery_storage_grant)) {
                            vm.openWorkStorageSettings()
                        }
                    } else {
                        ActionRow(stringResource(R.string.ph_gallery_sanitize_now)) {
                            vm.sanitizeWorkGalleryNow()
                        }
                    }
                }
            }
        }

        SectionCard(stringResource(R.string.ph_settings_shizuku)) {
            val shieldBound = !decoy && shizuku == ShizukuPrivilegeBridge.State.BOUND
            val effectiveShizuku = if (decoy) ShizukuPrivilegeBridge.State.UNAVAILABLE else shizuku
            Text(
                stringResource(
                    when (effectiveShizuku) {
                        ShizukuPrivilegeBridge.State.UNAVAILABLE -> R.string.ph_shizuku_unavailable_desc
                        ShizukuPrivilegeBridge.State.PERMISSION_NEEDED -> R.string.ph_shizuku_permission_needed
                        ShizukuPrivilegeBridge.State.READY -> R.string.ph_shizuku_ready
                        ShizukuPrivilegeBridge.State.BOUND -> R.string.ph_shizuku_bound
                    }
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = if (shieldBound) PhantomStatusOk else MaterialTheme.colorScheme.error
            )
            when (effectiveShizuku) {
                ShizukuPrivilegeBridge.State.UNAVAILABLE ->
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(top = 8.dp)
                    ) {
                        Button(onClick = { vm.openShizukuApp() }) {
                            Text(stringResource(R.string.ph_shizuku_open))
                        }
                        OutlinedButton(onClick = { vm.retryShizukuConnection() }) {
                            Text(stringResource(R.string.ph_shizuku_retry))
                        }
                    }
                ShizukuPrivilegeBridge.State.PERMISSION_NEEDED ->
                    Button(onClick = { vm.requestShizukuPermission() }, modifier = Modifier.padding(top = 8.dp)) {
                        Text(stringResource(R.string.ph_shizuku_grant))
                    }
                ShizukuPrivilegeBridge.State.READY ->
                    Button(onClick = { vm.bindShizuku() }, modifier = Modifier.padding(top = 8.dp)) {
                        Text(stringResource(R.string.ph_shizuku_bind))
                    }
                else -> {}
            }

            ToggleRow(
                stringResource(R.string.ph_toggle_privacy_shield),
                checked = !decoy && shieldStatus.enabled,
                subtitle = stringResource(R.string.ph_privacy_shield_desc),
                enabled = shieldBound && !shieldBusy
            ) { vm.setPrivacyShield(it) }
            if (shieldBusy && !decoy) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(top = 4.dp)
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp
                    )
                    Text(
                        stringResource(R.string.ph_privacy_shield_working),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            } else {
                Text(
                    when {
                        !shieldBound -> stringResource(R.string.ph_privacy_shield_requires_shizuku)
                        shieldStatus.pendingResync -> stringResource(R.string.ph_privacy_shield_pending)
                        shieldStatus.enabled ->
                            stringResource(R.string.ph_privacy_shield_protected, shieldStatus.protectedCount)
                        else -> stringResource(R.string.ph_privacy_shield_off)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = when {
                        !shieldBound -> MaterialTheme.colorScheme.error
                        shieldStatus.enabled && !shieldStatus.pendingResync -> PhantomStatusOk
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        }
    }
}
