package dev.phantom.app.ui.vault

import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.Image
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import dev.phantom.app.R
import dev.phantom.app.security.auth.VaultLockState

@Composable
fun LockScreen(vm: VaultViewModel, activity: FragmentActivity) {
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf(false) }
    // Random keypad order: shuffled on every lock-screen entry and after each
    // failed attempt, so position (not digits) cannot be learned by observation.
    var digits by remember { mutableStateOf((0..9).shuffled()) }
    val prefs by vm.prefs.collectAsState()

    val appendDigit: (Int) -> Unit = { digit ->
        error = false
        if (pin.length < 64) pin += digit.toString()
    }

    LockPanel(
        pinLength = pin.length, digits = digits, error = error,
        biometricEnabled = prefs.biometricEnabled,
        onDigit = appendDigit,
        onBackspace = { if (pin.isNotEmpty()) pin = pin.dropLast(1) },
        onUnlock = {
            val state = vm.unlockWithPin(pin)
            if (state == VaultLockState.LOCKED) {
                error = true
                pin = ""
                digits = (0..9).shuffled()
            }
        },
        onBiometric = { showBiometricPrompt(activity, vm) }
    )
}

@Composable
internal fun LockPanel(
    pinLength: Int, digits: List<Int>, error: Boolean, biometricEnabled: Boolean,
    onDigit: (Int) -> Unit, onBackspace: () -> Unit, onUnlock: () -> Unit,
    onBiometric: () -> Unit
) {
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).safeDrawingPadding(),
        contentAlignment = Alignment.Center) {
        Column(
            Modifier.widthIn(max = 380.dp).fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Image(painterResource(R.drawable.phantom_logo_original), null, Modifier.size(88.dp))
            Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineLarge,
                modifier = Modifier.padding(top = 12.dp))
            Text(stringResource(R.string.ph_enter_pin), style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
            val pinDescription = stringResource(R.string.ph_ui_pin_count, pinLength)
            Row(Modifier.heightIn(min = 48.dp).padding(vertical = 16.dp)
                .semantics { contentDescription = pinDescription },
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                repeat(maxOf(6, pinLength.coerceAtMost(12))) { index ->
                    Box(Modifier.size(10.dp).clip(CircleShape).background(
                        if (index < pinLength) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant))
                }
            }
            // Reserve one line so a failed attempt never moves the keypad.
            Text(if (error) stringResource(R.string.ph_invalid_pin) else stringResource(R.string.ph_ui_pin_hint),
                style = MaterialTheme.typography.bodySmall,
                color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 20.dp))
            Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.widthIn(max = 288.dp)) {
                for (row in 0 until 3) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        for (col in 0 until 3) {
                            val digit = digits[row * 3 + col]
                            KeyButton(digit.toString(), Modifier.weight(1f)) { onDigit(digit) }
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f).size(64.dp))
                    KeyButton(digits[9].toString(), Modifier.weight(1f)) { onDigit(digits[9]) }
                    IconButton(onClick = onBackspace, modifier = Modifier.weight(1f).size(64.dp)) {
                        Icon(Icons.AutoMirrored.Filled.Backspace, stringResource(R.string.ph_pin_backspace))
                    }
                }
                Button(onClick = onUnlock, enabled = pinLength > 0,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(top = 8.dp),
                    shape = MaterialTheme.shapes.small) {
                    Text(stringResource(R.string.ph_unlock))
                }
            }
            if (biometricEnabled) {
                TextButton(onClick = onBiometric, modifier = Modifier.padding(top = 8.dp)) {
                    Text(stringResource(R.string.ph_biometric_unlock))
                }
            }
        }
    }
}

@Composable
private fun KeyButton(digit: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Button(onClick = onClick, modifier = modifier.heightIn(min = 64.dp),
        shape = MaterialTheme.shapes.medium,
        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.surfaceVariant,
            contentColor = MaterialTheme.colorScheme.onSurface)) {
        Text(digit, style = MaterialTheme.typography.headlineSmall)
    }
}

private fun showBiometricPrompt(activity: FragmentActivity, vm: VaultViewModel) {
    val manager = BiometricManager.from(activity)
    if (manager.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG)
        != BiometricManager.BIOMETRIC_SUCCESS
    ) {
        return
    }
    val prompt = BiometricPrompt(
        activity,
        ContextCompat.getMainExecutor(activity),
        object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                vm.onBiometricSuccess()
            }
        }
    )
    val info = BiometricPrompt.PromptInfo.Builder()
        .setTitle(activity.getString(R.string.ph_biometric_title))
        .setSubtitle(activity.getString(R.string.ph_biometric_subtitle))
        .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
        .setNegativeButtonText(activity.getString(R.string.ph_cancel))
        .build()
    prompt.authenticate(info)
}
