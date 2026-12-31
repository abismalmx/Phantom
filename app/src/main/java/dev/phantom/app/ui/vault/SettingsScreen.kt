package dev.phantom.app.ui.vault

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import dev.phantom.app.R
import dev.phantom.app.BuildConfig
import dev.phantom.app.privilege.ShizukuPrivilegeBridge
import dev.phantom.app.security.auth.DuressAction
import dev.phantom.app.security.auth.PhantomVaultAuth
import dev.phantom.app.security.disguise.Disguise
import dev.phantom.app.security.policy.PolicyFlags
import dev.phantom.app.security.vpn.VpnMode
import dev.phantom.app.update.ReleaseUpdateChecker

@Composable
fun SettingsScreen(vm: VaultViewModel, decoy: Boolean) {
    val rawPrefs by vm.prefs.collectAsState()
    // A decoy session must look like a fresh, unconfigured installation
    val prefs = if (decoy) {
        rawPrefs.copy(vaultConfigured = false, hasDuress = false, biometricEnabled = false)
    } else {
        rawPrefs
    }
    val shizuku by vm.shizukuState.collectAsState()
    val vpnPackages by vm.vpnPackages.collectAsState()
    val verifiedCommunity by vm.verifiedCommunity.collectAsState()
    val safeImes by vm.safeImes.collectAsState()
    val safeImeRestricted by vm.safeImeRestricted.collectAsState()
    val vpnLockdownActive by vm.vpnLockdownActive.collectAsState()
    val workStorageGranted by vm.workStorageGranted.collectAsState()
    val shieldStatus by vm.shieldStatus.collectAsState()
    val tempPerms by vm.tempPermsConfig.collectAsState()
    val workReady by vm.servicesReady.collectAsState()
    val shieldBusy by vm.shieldBusy.collectAsState()
    val exactAlarmGranted by vm.exactAlarmGranted.collectAsState()

    var showMasterPinDialog by remember { mutableStateOf(false) }
    var showDuressDialog by remember { mutableStateOf(false) }
    var showBiometricWarning by remember { mutableStateOf(false) }
    var showVpnPackageDialog by remember { mutableStateOf(false) }
    var showAutoLockDialog by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 8.dp)
    ) {
        PageIntro(stringResource(R.string.ph_ui_settings_title), stringResource(R.string.ph_ui_settings_desc))
        run {
            SectionCard(stringResource(R.string.ph_settings_vault)) {
                ActionRow(
                    if (prefs.vaultConfigured) stringResource(R.string.ph_master_pin_change)
                    else stringResource(R.string.ph_master_pin_set)
                ) { showMasterPinDialog = true }

                if (prefs.vaultConfigured) {
                    ActionRow(
                        if (prefs.hasDuress) stringResource(R.string.ph_duress_pin_set)
                        else stringResource(R.string.ph_duress_pin)
                    ) { showDuressDialog = true }
                    if (prefs.hasDuress) {
                        Text(
                            stringResource(R.string.ph_duress_action) + ": " +
                                stringResource(duressActionLabel(prefs.duressAction)),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        TextButton(onClick = { vm.clearDuressPin() }) {
                            Text(stringResource(R.string.ph_duress_pin_clear))
                        }
                    }
                    ToggleRow(
                        stringResource(R.string.ph_biometric),
                        prefs.biometricEnabled,
                        subtitle = if (prefs.hasDuress) stringResource(R.string.ph_biometric_warning) else null
                    ) { enabled ->
                        if (enabled && prefs.hasDuress) {
                            showBiometricWarning = true
                        } else {
                            vm.setBiometricEnabled(enabled)
                        }
                    }
                }
                ToggleRow(stringResource(R.string.ph_flag_secure), prefs.flagSecure) { vm.setFlagSecure(it) }
                ActionRow(
                    stringResource(R.string.ph_auto_lock) + ": " + autoLockLabel(prefs.autoLockTimeout)
                ) { showAutoLockDialog = true }
                ExactAlarmSettingRow(exactAlarmGranted) { vm.openExactAlarmSettings() }
            }

            SectionCard(stringResource(R.string.ph_settings_privacy)) {
                ToggleRow(stringResource(R.string.ph_toggle_capture),
                    prefs.toggles.getValue(PolicyFlags.PREF_BLOCK_SCREEN_CAPTURE)) {
                    vm.setToggle(PolicyFlags.PREF_BLOCK_SCREEN_CAPTURE, it)
                }
                ToggleRow(stringResource(R.string.ph_toggle_clipboard),
                    prefs.toggles.getValue(PolicyFlags.PREF_BLOCK_CLIPBOARD)) {
                    vm.setToggle(PolicyFlags.PREF_BLOCK_CLIPBOARD, it)
                }
                ToggleRow(stringResource(R.string.ph_toggle_contacts),
                    prefs.toggles.getValue(PolicyFlags.PREF_BLOCK_CONTACTS_SEARCHING)) {
                    vm.setToggle(PolicyFlags.PREF_BLOCK_CONTACTS_SEARCHING, it)
                }
                ToggleRow(stringResource(R.string.ph_toggle_camera),
                    prefs.toggles.getValue(PolicyFlags.PREF_BLOCK_CAMERA)) {
                    vm.setToggle(PolicyFlags.PREF_BLOCK_CAMERA, it)
                }
                ToggleRow(stringResource(R.string.ph_toggle_microphone),
                    prefs.toggles.getValue(PolicyFlags.PREF_BLOCK_MICROPHONE)) {
                    vm.setToggle(PolicyFlags.PREF_BLOCK_MICROPHONE, it)
                }
                ToggleRow(stringResource(R.string.ph_toggle_usb),
                    prefs.toggles.getValue(PolicyFlags.PREF_BLOCK_USB)) {
                    vm.setToggle(PolicyFlags.PREF_BLOCK_USB, it)
                }
                ToggleRow(stringResource(R.string.ph_toggle_debug),
                    prefs.toggles.getValue(PolicyFlags.PREF_BLOCK_DEBUGGING)) {
                    vm.setToggle(PolicyFlags.PREF_BLOCK_DEBUGGING, it)
                }
                ToggleRow(stringResource(R.string.ph_toggle_app_linking),
                    prefs.toggles.getValue(PolicyFlags.PREF_BLOCK_APP_LINKING)) {
                    vm.setToggle(PolicyFlags.PREF_BLOCK_APP_LINKING, it)
                }
                ToggleRow(
                    stringResource(R.string.ph_toggle_zero_bridge),
                    prefs.toggles.getValue(PolicyFlags.PREF_ZERO_BRIDGE),
                    subtitle = stringResource(R.string.ph_zero_bridge_desc)
                ) { vm.setToggle(PolicyFlags.PREF_ZERO_BRIDGE, it) }
                ToggleRow(
                    stringResource(R.string.ph_allow_work_accessibility),
                    prefs.toggles.getValue(PolicyFlags.PREF_ALLOW_WORK_ACCESSIBILITY),
                    subtitle = stringResource(R.string.ph_allow_work_accessibility_desc)
                ) { vm.setToggle(PolicyFlags.PREF_ALLOW_WORK_ACCESSIBILITY, it) }
                ToggleRow(
                    stringResource(R.string.ph_allow_external_shortcuts),
                    prefs.allowExternalShortcuts,
                    subtitle = stringResource(R.string.ph_allow_external_shortcuts_desc)
                ) { vm.setAllowExternalShortcuts(it) }
            }

            // Keyboard restriction is an independent lock, not a consequence of
            // quarantine mode: it only narrows which IMEs can type into the
            // work profile.
            SectionCard(stringResource(R.string.ph_settings_keyboard)) {
                ToggleRow(
                    stringResource(R.string.ph_toggle_safe_ime),
                    prefs.toggles.getValue(PolicyFlags.PREF_SAFE_IME_ONLY),
                    subtitle = stringResource(R.string.ph_safe_ime_desc)
                ) { vm.setToggle(PolicyFlags.PREF_SAFE_IME_ONLY, it) }
                Text(
                    if (safeImes.isEmpty()) stringResource(R.string.ph_safe_ime_none_detected)
                    else stringResource(R.string.ph_safe_ime_detected, safeImes.joinToString(", ")),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp)
                )
                if (prefs.toggles.getValue(PolicyFlags.PREF_SAFE_IME_ONLY)) {
                    Text(
                        stringResource(
                            if (safeImeRestricted) R.string.ph_safe_ime_active
                            else R.string.ph_safe_ime_pending
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (safeImeRestricted) PhantomStatusOk
                        else MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
            }

            SectionCard(stringResource(R.string.ph_settings_network)) {
                VpnModeOption(stringResource(R.string.ph_vpn_disabled), prefs.vpnMode == VpnMode.DISABLED) {
                    vm.setVpnMode(VpnMode.DISABLED)
                }
                VpnModeOption(stringResource(R.string.ph_vpn_external), prefs.vpnMode == VpnMode.EXTERNAL_LOCKDOWN) {
                    vm.setVpnMode(VpnMode.EXTERNAL_LOCKDOWN)
                }
                VpnModeOption(stringResource(R.string.ph_vpn_community), prefs.vpnMode == VpnMode.COMMUNITY_OPT_IN) {
                    vm.setVpnMode(VpnMode.COMMUNITY_OPT_IN)
                }
                if (prefs.vpnMode != VpnMode.DISABLED) {
                    Text(
                        stringResource(
                            if (vpnLockdownActive) R.string.ph_vpn_lockdown_active
                            else R.string.ph_vpn_lockdown_pending
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (vpnLockdownActive) PhantomStatusOk
                        else MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
                if (prefs.vpnMode == VpnMode.EXTERNAL_LOCKDOWN || prefs.vpnMode == VpnMode.COMMUNITY_OPT_IN) {
                    Text(
                        stringResource(R.string.ph_vpn_package) + ": " +
                            (prefs.vpnPackage ?: "—"),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                    Row(modifier = Modifier.padding(top = 8.dp)) {
                        Button(onClick = { showVpnPackageDialog = true }) {
                            Text(stringResource(R.string.ph_vpn_activate))
                        }
                        OutlinedButton(
                            onClick = { vm.setVpnMode(VpnMode.DISABLED) },
                            modifier = Modifier.padding(start = 8.dp)
                        ) {
                            Text(stringResource(R.string.ph_vpn_deactivate))
                        }
                    }
                }
            }

            SectionCard(stringResource(R.string.ph_settings_disguise)) {
                DisguiseOption(stringResource(R.string.ph_disguise_phantom), prefs.disguise == Disguise.PHANTOM) {
                    vm.setDisguise(Disguise.PHANTOM)
                }
                DisguiseOption(stringResource(R.string.disguise_calculator), prefs.disguise == Disguise.CALCULATOR) {
                    vm.setDisguise(Disguise.CALCULATOR)
                }
                DisguiseOption(stringResource(R.string.disguise_notes), prefs.disguise == Disguise.NOTES) {
                    vm.setDisguise(Disguise.NOTES)
                }
                DisguiseOption(stringResource(R.string.disguise_clock), prefs.disguise == Disguise.CLOCK) {
                    vm.setDisguise(Disguise.CLOCK)
                }
                Text(
                    stringResource(R.string.ph_disguise_notice),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        SectionCard(stringResource(R.string.ph_about)) {
            Text(
                stringResource(R.string.ph_author, "abismalmx"),
                style = MaterialTheme.typography.bodyMedium
            )
            Text(
                stringResource(R.string.ph_version, BuildConfig.VERSION_NAME),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        UpdateSettings()

        SectionCard(stringResource(R.string.ph_language_title)) {
            Text(
                stringResource(R.string.ph_language_description),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            val appLocales = AppCompatDelegate.getApplicationLocales().toLanguageTags()
            val selectedLanguage = when {
                appLocales.isBlank() -> "auto"
                appLocales.startsWith("en") -> "en"
                appLocales.startsWith("es") -> "es"
                else -> "auto"
            }
            LanguageOption(stringResource(R.string.ph_language_auto), selectedLanguage == "auto") {
                AppCompatDelegate.setApplicationLocales(LocaleListCompat.getEmptyLocaleList())
            }
            LanguageOption(stringResource(R.string.ph_language_english), selectedLanguage == "en") {
                AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags("en"))
            }
            LanguageOption(stringResource(R.string.ph_language_spanish), selectedLanguage == "es") {
                AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags("es"))
            }
        }
    }

    if (showMasterPinDialog) {
        PinDialog(
            title = stringResource(R.string.ph_master_pin),
            onDismiss = { showMasterPinDialog = false },
            onSave = { pin ->
                val ok = vm.setupMasterPin(pin)
                if (ok) showMasterPinDialog = false
                ok
            }
        )
    }

    if (showDuressDialog) {
        DuressDialog(
            onDismiss = { showDuressDialog = false },
            onSave = { pin, action ->
                val ok = vm.setupDuressPin(pin, action)
                if (ok) showDuressDialog = false
                ok
            }
        )
    }

    if (showBiometricWarning) {
        AlertDialog(
            onDismissRequest = { showBiometricWarning = false },
            title = { Text(stringResource(R.string.ph_biometric)) },
            text = { Text(stringResource(R.string.ph_biometric_warning)) },
            confirmButton = {
                TextButton(onClick = {
                    vm.setBiometricEnabled(true)
                    showBiometricWarning = false
                }) { Text(stringResource(R.string.ph_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { showBiometricWarning = false }) {
                    Text(stringResource(R.string.ph_cancel))
                }
            }
        )
    }

    if (showAutoLockDialog) {
        AlertDialog(
            onDismissRequest = { showAutoLockDialog = false },
            title = { Text(stringResource(R.string.ph_auto_lock)) },
            text = {
                Column {
                    for (seconds in AUTO_LOCK_OPTIONS) {
                        VpnModeOption(autoLockLabel(seconds), prefs.autoLockTimeout == seconds) {
                            vm.setAutoLockTimeout(seconds)
                            showAutoLockDialog = false
                        }
                    }
                    if (prefs.vaultConfigured && !exactAlarmGranted) {
                        Text(
                            stringResource(R.string.ph_exact_alarm_warning),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(top = 8.dp)
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showAutoLockDialog = false }) {
                    Text(stringResource(R.string.ph_cancel))
                }
            }
        )
    }

    if (showVpnPackageDialog) {
        val candidates = if (prefs.vpnMode == VpnMode.COMMUNITY_OPT_IN) verifiedCommunity else vpnPackages
        AlertDialog(
            onDismissRequest = { showVpnPackageDialog = false },
            title = { Text(stringResource(R.string.ph_vpn_package)) },
            text = {
                Column {
                    if (candidates.isEmpty()) {
                        Text(stringResource(R.string.ph_vpn_none_found))
                    }
                    for (pkg in candidates) {
                        TextButton(onClick = {
                            vm.activateVpn(pkg, prefs.vpnMode)
                            showVpnPackageDialog = false
                        }) { Text(pkg) }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showVpnPackageDialog = false }) {
                    Text(stringResource(R.string.ph_cancel))
                }
            }
        )
    }
}

@Composable
private fun UpdateSettings() {
    val context = LocalContext.current
    var request by remember { mutableStateOf(0) }
    var checking by remember { mutableStateOf(false) }
    var update by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(request) {
        checking = true
        update = ReleaseUpdateChecker.latestNewerThan(BuildConfig.VERSION_NAME)
        checking = false
    }

    SectionCard(stringResource(R.string.ph_updates_title)) {
        Text(
            stringResource(R.string.ph_updates_description),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        TextButton(onClick = { request++ }, enabled = !checking) {
            Text(stringResource(if (checking) R.string.ph_updates_checking else R.string.ph_updates_check))
        }
        update?.let { version ->
            Text(
                stringResource(R.string.ph_updates_available, version),
                style = MaterialTheme.typography.bodyMedium
            )
            TextButton(onClick = {
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(ReleaseUpdateChecker.RELEASES_URL))
                try {
                    context.startActivity(intent)
                } catch (_: android.content.ActivityNotFoundException) {
                    // No browser is available on this device.
                }
            }) { Text(stringResource(R.string.ph_updates_open)) }
        }
    }
}

@Composable
private fun LanguageOption(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Text(label, style = MaterialTheme.typography.bodyMedium)
    }
}

private val AUTO_LOCK_OPTIONS = listOf(0, 15, 30, 60, 300, 900)
private val TEMP_PERMS_DURATIONS = listOf(5, 15, 30, 60)

@Composable
private fun autoLockLabel(seconds: Int): String = when {
    seconds <= 0 -> stringResource(R.string.ph_auto_lock_immediate)
    seconds < 60 -> stringResource(R.string.ph_auto_lock_seconds, seconds)
    else -> stringResource(R.string.ph_auto_lock_minutes, seconds / 60)
}

@Composable
internal fun ActionRow(label: String, onClick: () -> Unit) {
    androidx.compose.material3.Surface(
        onClick = onClick,
        color = androidx.compose.ui.graphics.Color.Transparent,
        shape = MaterialTheme.shapes.small
    ) {
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f).padding(end = 12.dp))
            androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.AutoMirrored.Outlined.ArrowForward,
                contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
private fun ExactAlarmSettingRow(granted: Boolean, onClick: () -> Unit) {
    val statusColor = if (granted) PhantomStatusOk else MaterialTheme.colorScheme.error
    androidx.compose.material3.Surface(
        onClick = onClick,
        color = androidx.compose.ui.graphics.Color.Transparent,
        shape = MaterialTheme.shapes.small
    ) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                stringResource(R.string.ph_exact_alarm_title),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f).padding(end = 12.dp)
            )
            StatusBadge(
                stringResource(
                    if (granted) R.string.ph_exact_alarm_status_granted
                    else R.string.ph_exact_alarm_status_not_granted
                ),
                statusColor
            )
            androidx.compose.material3.Icon(
                androidx.compose.material.icons.Icons.AutoMirrored.Outlined.ArrowForward,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 8.dp).size(20.dp)
            )
        }
    }
}

@Composable
internal fun VpnModeOption(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().selectable(selected = selected, role = androidx.compose.ui.semantics.Role.RadioButton, onClick = onClick).heightIn(min = 56.dp).padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(label, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun DisguiseOption(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().selectable(selected = selected, role = androidx.compose.ui.semantics.Role.RadioButton, onClick = onClick).heightIn(min = 56.dp).padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(label, style = MaterialTheme.typography.bodyMedium)
    }
}

private fun duressActionLabel(action: DuressAction): Int = when (action) {
    DuressAction.DECOY_AND_FREEZE -> R.string.ph_duress_decoy_freeze
    DuressAction.WIPE_PROFILE -> R.string.ph_duress_wipe
    DuressAction.DECOY_AND_WIPE -> R.string.ph_duress_decoy_wipe
}

@Composable
internal fun PinDialog(title: String, onDismiss: () -> Unit, onSave: (String) -> Boolean) {
    var pin by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val mismatchText = stringResource(R.string.ph_pin_mismatch)
    val invalidText = stringResource(R.string.ph_invalid_pin)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(
                    value = pin,
                    onValueChange = { pin = it },
                    label = { Text(stringResource(R.string.ph_new_pin)) },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                        keyboardType = androidx.compose.ui.text.input.KeyboardType.NumberPassword),
                    singleLine = true
                )
                OutlinedTextField(
                    value = confirm,
                    onValueChange = { confirm = it },
                    label = { Text(stringResource(R.string.ph_pin_confirm)) },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                        keyboardType = androidx.compose.ui.text.input.KeyboardType.NumberPassword),
                    singleLine = true,
                    modifier = Modifier.padding(top = 8.dp)
                )
                if (error != null) {
                    Text(
                        error!!,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (pin != confirm) {
                    error = mismatchText
                } else if (!onSave(pin)) {
                    error = PhantomVaultAuth.lastError ?: invalidText
                }
            }) { Text(stringResource(R.string.ph_save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.ph_cancel)) }
        }
    )
}

@Composable
internal fun DuressDialog(onDismiss: () -> Unit, onSave: (String, DuressAction) -> Boolean) {
    var pin by remember { mutableStateOf("") }
    var action by remember { mutableStateOf(DuressAction.DECOY_AND_FREEZE) }
    var wipeConfirmed by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val needsWipeConfirm = action != DuressAction.DECOY_AND_FREEZE
    val confirmRequiredText = stringResource(R.string.ph_confirm_required)
    val invalidText = stringResource(R.string.ph_invalid_pin)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.ph_duress_pin)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(
                    value = pin,
                    onValueChange = { pin = it },
                    label = { Text(stringResource(R.string.ph_duress_pin_input)) },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                        keyboardType = androidx.compose.ui.text.input.KeyboardType.NumberPassword),
                    singleLine = true
                )
                VpnModeOption(stringResource(R.string.ph_duress_decoy_freeze), action == DuressAction.DECOY_AND_FREEZE) {
                    action = DuressAction.DECOY_AND_FREEZE
                }
                VpnModeOption(stringResource(R.string.ph_duress_wipe), action == DuressAction.WIPE_PROFILE) {
                    action = DuressAction.WIPE_PROFILE
                }
                VpnModeOption(stringResource(R.string.ph_duress_decoy_wipe), action == DuressAction.DECOY_AND_WIPE) {
                    action = DuressAction.DECOY_AND_WIPE
                }
                if (needsWipeConfirm) {
                    Text(
                        stringResource(R.string.ph_duress_wipe_confirm_text),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.selectable(selected = wipeConfirmed, onClick = { wipeConfirmed = !wipeConfirmed })
                    ) {
                        RadioButton(selected = wipeConfirmed, onClick = { wipeConfirmed = !wipeConfirmed })
                        Text(stringResource(R.string.ph_duress_wipe_confirm_title), style = MaterialTheme.typography.bodySmall)
                    }
                }
                if (error != null) {
                    Text(
                        error!!,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (needsWipeConfirm && !wipeConfirmed) {
                        error = confirmRequiredText
                    } else if (!onSave(pin, action)) {
                        error = PhantomVaultAuth.lastError ?: invalidText
                    }
                }
            ) { Text(stringResource(R.string.ph_save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.ph_cancel)) }
        }
    )
}
