package dev.phantom.app.security.auth

import android.content.Context
import android.content.Intent
import dev.phantom.app.security.SecureStorageManager
import dev.phantom.app.security.VaultSession
import dev.phantom.app.ui.DummyActivity
import dev.phantom.app.util.LocalStorageManager
import dev.phantom.app.util.Utility
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class VaultLockState { LOCKED, UNLOCKED_REAL, UNLOCKED_DECOY }

// Master PIN + Duress PIN + biometrics + panic responses.
// PIN material never leaves EncryptedSharedPreferences; nothing about the
// duress path is ever logged.
object PhantomVaultAuth {
    private val _lockState = MutableStateFlow(VaultLockState.LOCKED)
    val lockState: StateFlow<VaultLockState> = _lockState.asStateFlow()

    @Volatile
    var lastError: String? = null
        private set

    @JvmStatic
    fun isConfigured(): Boolean = SecureStorageManager.isVaultConfigured()

    @JvmStatic
    fun isBiometricEnabled(): Boolean =
        SecureStorageManager.getBoolean(SecureStorageManager.KEY_BIOMETRIC_ENABLED, false)

    @JvmStatic
    fun setBiometricEnabled(enabled: Boolean) {
        SecureStorageManager.setBoolean(SecureStorageManager.KEY_BIOMETRIC_ENABLED, enabled)
    }

    @JvmStatic
    fun duressAction(): DuressAction =
        DuressAction.fromName(SecureStorageManager.getString(SecureStorageManager.KEY_DURESS_ACTION))

    @JvmStatic
    fun hasDuressPin(): Boolean =
        SecureStorageManager.getString(SecureStorageManager.KEY_DURESS_PIN_HASH) != null

    @JvmStatic
    fun setupMasterPin(pin: String): Boolean {
        if (!PinHasher.isValidPin(pin)) {
            lastError = "PIN length must be ${PinHasher.MIN_PIN_LENGTH}..${PinHasher.MAX_PIN_LENGTH}"
            return false
        }
        if (hasDuressPin()) {
            val length = SecureStorageManager.getString(SecureStorageManager.KEY_DURESS_PIN_LENGTH)?.toIntOrNull()
            if (length == null || pin.length != length) {
                lastError = "Configure the duress PIN again before changing the master PIN length"
                return false
            }
        }
        // Master and duress must never collide
        if (evaluate(pin) == VaultAuthCore.PinVerdict.DURESS) {
            lastError = "Master PIN must differ from duress PIN"
            return false
        }
        val salt = PinHasher.newSalt()
        SecureStorageManager.setString(SecureStorageManager.KEY_MASTER_PIN_SALT, hex(salt))
        SecureStorageManager.setString(SecureStorageManager.KEY_MASTER_PIN_HASH, hex(PinHasher.hash(pin, salt)))
        SecureStorageManager.setString(SecureStorageManager.KEY_MASTER_PIN_LENGTH, pin.length.toString())
        return true
    }

    @JvmStatic
    fun setupDuressPin(pin: String, action: DuressAction): Boolean {
        if (!PinHasher.isValidPin(pin)) {
            lastError = "PIN length must be ${PinHasher.MIN_PIN_LENGTH}..${PinHasher.MAX_PIN_LENGTH}"
            return false
        }
        val masterLength = SecureStorageManager.getString(SecureStorageManager.KEY_MASTER_PIN_LENGTH)?.toIntOrNull()
        if (masterLength == null || pin.length != masterLength) {
            lastError = if (masterLength == null) "Unlock with the master PIN before setting a duress PIN" else "Duress PIN must have the same length as the master PIN"
            return false
        }
        if (evaluate(pin) != VaultAuthCore.PinVerdict.NONE) {
            lastError = "Duress PIN must differ from master PIN"
            return false
        }
        val salt = PinHasher.newSalt()
        SecureStorageManager.setString(SecureStorageManager.KEY_DURESS_PIN_SALT, hex(salt))
        SecureStorageManager.setString(SecureStorageManager.KEY_DURESS_PIN_HASH, hex(PinHasher.hash(pin, salt)))
        SecureStorageManager.setString(SecureStorageManager.KEY_DURESS_PIN_LENGTH, pin.length.toString())
        SecureStorageManager.setString(SecureStorageManager.KEY_DURESS_ACTION, action.name)
        return true
    }

    @JvmStatic
    fun clearDuressPin() {
        SecureStorageManager.remove(SecureStorageManager.KEY_DURESS_PIN_HASH)
        SecureStorageManager.remove(SecureStorageManager.KEY_DURESS_PIN_SALT)
        SecureStorageManager.remove(SecureStorageManager.KEY_DURESS_PIN_LENGTH)
        SecureStorageManager.remove(SecureStorageManager.KEY_DURESS_ACTION)
    }

    // Returns the resulting state. A duress verdict silently executes the
    // configured response plan before returning the decoy state.
    @JvmStatic
    fun unlockWithPin(context: Context, pin: String): VaultLockState {
        val verdict = evaluate(pin)
        // Duress is never throttled: panic must stay available under coercion even
        // after an attacker burned many failed attempts.
        if (verdict == VaultAuthCore.PinVerdict.DURESS) {
            resetPinAttempts()
            executeDuressPlan(context, DuressPlan.forAction(duressAction()))
            return _lockState.value
        }
        val now = System.currentTimeMillis()
        val lockoutUntil = SecureStorageManager
            .getString(SecureStorageManager.KEY_PIN_LOCKOUT_UNTIL)?.toLongOrNull() ?: 0L
        if (now < lockoutUntil) {
            lastError = "Too many attempts; try again later"
            return _lockState.value
        }
        when (verdict) {
            VaultAuthCore.PinVerdict.MASTER -> {
                SecureStorageManager.setString(SecureStorageManager.KEY_MASTER_PIN_LENGTH, pin.length.toString())
                resetPinAttempts()
                setState(VaultLockState.UNLOCKED_REAL)
            }
            else -> {
                val fails = (SecureStorageManager
                    .getString(SecureStorageManager.KEY_PIN_FAIL_COUNT)?.toIntOrNull() ?: 0) + 1
                SecureStorageManager.setString(SecureStorageManager.KEY_PIN_FAIL_COUNT, fails.toString())
                val cooldown = PinAttemptThrottle.cooldownMs(fails)
                if (cooldown > 0L) {
                    SecureStorageManager.setString(
                        SecureStorageManager.KEY_PIN_LOCKOUT_UNTIL, (now + cooldown).toString())
                }
                lastError = "Invalid PIN"
            }
        }
        return _lockState.value
    }

    private fun resetPinAttempts() {
        SecureStorageManager.remove(SecureStorageManager.KEY_PIN_FAIL_COUNT)
        SecureStorageManager.remove(SecureStorageManager.KEY_PIN_LOCKOUT_UNTIL)
    }

    // Biometrics always unlock the REAL vault; callers must warn the user
    // about this when a duress PIN is configured.
    @JvmStatic
    fun unlockWithBiometric(): VaultLockState {
        if (!isConfigured() || !isBiometricEnabled()) {
            lastError = "Biometric unlock unavailable"
            return _lockState.value
        }
        setState(VaultLockState.UNLOCKED_REAL)
        return _lockState.value
    }

    @JvmStatic
    fun lock() {
        setState(VaultLockState.LOCKED)
    }

    // Panic button: freeze everything in the work profile immediately.
    @JvmStatic
    fun panicFreezeAll(context: Context) {
        sendSignedWorkIntent(context, DummyActivity.FREEZE_ALL)
    }

    // Panic wipe: irreversible; the UI must confirm before calling this.
    @JvmStatic
    fun panicWipeProfile(context: Context) {
        sendSignedWorkIntent(context, DummyActivity.WIPE_PROFILE)
        AntiForensicPurge.purge(context)
        setState(VaultLockState.LOCKED)
    }

    private fun executeDuressPlan(context: Context, plan: DuressPlan) {
        if (plan.showDecoy) {
            setState(VaultLockState.UNLOCKED_DECOY)
        }
        if (plan.freezeAll) {
            sendSignedWorkIntent(context, DummyActivity.FREEZE_ALL, duressDecoy = true)
        }
        if (plan.wipeProfile) {
            sendSignedWorkIntent(context, DummyActivity.WIPE_PROFILE)
            AntiForensicPurge.purge(context)
        }
        if (!plan.showDecoy) {
            setState(VaultLockState.LOCKED)
        }
    }

    private fun evaluate(pin: String): VaultAuthCore.PinVerdict = VaultAuthCore.evaluatePin(
        pin,
        bytes(SecureStorageManager.getString(SecureStorageManager.KEY_MASTER_PIN_HASH)),
        bytes(SecureStorageManager.getString(SecureStorageManager.KEY_MASTER_PIN_SALT)),
        bytes(SecureStorageManager.getString(SecureStorageManager.KEY_DURESS_PIN_HASH)),
        bytes(SecureStorageManager.getString(SecureStorageManager.KEY_DURESS_PIN_SALT))
    )

    private fun setState(state: VaultLockState) {
        _lockState.value = state
        VaultSession.setMode(
            when (state) {
                VaultLockState.LOCKED -> VaultSession.MODE_LOCKED
                VaultLockState.UNLOCKED_REAL -> VaultSession.MODE_REAL
                VaultLockState.UNLOCKED_DECOY -> VaultSession.MODE_DECOY
            }
        )
    }

    private fun sendSignedWorkIntent(context: Context, action: String, duressDecoy: Boolean = false) {
        val intent = Intent(action)
        intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK
        if (duressDecoy) {
            // The personal-profile copy is authoritative; sending it inside the
            // signed intent removes any race with the preference-sync intent.
            intent.putExtra("duress_decoy_mode", true)
            val whitelist = LocalStorageManager.getInstance()
                .getStringList(LocalStorageManager.PREF_DECOY_VISIBLE_LIST)
                .filter { it.isNotEmpty() }
                .toTypedArray()
            intent.putExtra("decoy_visible_list", whitelist)
        }
        try {
            // Extras are present before signing so the HMAC covers them.
            Utility.transferIntentToProfile(context, intent)
            context.startActivity(intent)
        } catch (e: IllegalStateException) {
            lastError = "Work profile unavailable"
        }
    }

    private fun hex(data: ByteArray): String =
        data.joinToString("") { "%02x".format(it) }

    private fun bytes(hexString: String?): ByteArray? {
        if (hexString == null || hexString.length % 2 != 0) return null
        return ByteArray(hexString.length / 2) { i ->
            ((Character.digit(hexString[i * 2], 16) shl 4) +
                Character.digit(hexString[i * 2 + 1], 16)).toByte()
        }
    }
}
