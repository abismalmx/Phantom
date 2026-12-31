package dev.phantom.app.security

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import java.io.IOException
import java.security.GeneralSecurityException

// All secrets (cross-profile auth key, PIN hashes, duress/panic/disguise config)
// live here, encrypted with an Android Keystore-backed AES256-GCM master key.
// There is deliberately no plaintext fallback: if the Keystore is unavailable
// the app fails loudly instead of silently degrading security.
object SecureStorageManager {
    private const val FILE_NAME = "phantom_secure_prefs"
    private const val LEGACY_FILE_NAME = "prefs"
    private const val LEGACY_AUTH_KEY = "auth_key"

    const val KEY_AUTH = "auth_key"
    const val KEY_MASTER_PIN_HASH = "vault_master_pin_hash"
    const val KEY_MASTER_PIN_SALT = "vault_master_pin_salt"
    const val KEY_DURESS_PIN_HASH = "vault_duress_pin_hash"
    const val KEY_DURESS_PIN_SALT = "vault_duress_pin_salt"
    const val KEY_MASTER_PIN_LENGTH = "vault_master_pin_length"
    const val KEY_DURESS_PIN_LENGTH = "vault_duress_pin_length"
    const val KEY_DURESS_ACTION = "vault_duress_action"
    const val KEY_BIOMETRIC_ENABLED = "vault_biometric_enabled"
    const val KEY_DISGUISE = "disguise_active_alias"
    const val KEY_VAULT_LOCKED_ON_START = "vault_locked_on_start"
    const val KEY_FLAG_SECURE = "vault_flag_secure"
    const val KEY_PIN_FAIL_COUNT = "vault_pin_fail_count"
    const val KEY_PIN_LOCKOUT_UNTIL = "vault_pin_lockout_until"

    @Volatile
    private var prefs: SharedPreferences? = null

    @JvmStatic
    fun initialize(context: Context) {
        if (prefs != null) return
        val app = context.applicationContext
        try {
            val masterKey = MasterKey.Builder(app)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            val encrypted = EncryptedSharedPreferences.create(
                app,
                FILE_NAME,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
            migrateLegacyAuthKey(app, encrypted)
            prefs = encrypted
        } catch (e: GeneralSecurityException) {
            throw IllegalStateException("Android Keystore unavailable; cannot initialize secure storage", e)
        } catch (e: IOException) {
            throw IllegalStateException("Cannot initialize secure storage", e)
        }
    }

    private fun migrateLegacyAuthKey(app: Context, encrypted: SharedPreferences) {
        val legacy = app.getSharedPreferences(LEGACY_FILE_NAME, Context.MODE_PRIVATE)
        val legacyKey = legacy.getString(LEGACY_AUTH_KEY, null) ?: return
        if (encrypted.getString(KEY_AUTH, null) == null) {
            encrypted.edit().putString(KEY_AUTH, legacyKey).apply()
        }
        legacy.edit().remove(LEGACY_AUTH_KEY).apply()
    }

    @JvmStatic
    fun getInstance(): SharedPreferences =
        prefs ?: throw IllegalStateException("SecureStorageManager must be initialized at start-up")

    @JvmStatic
    fun getAuthKey(): String? = getString(KEY_AUTH)

    @JvmStatic
    fun setAuthKey(key: String) = setString(KEY_AUTH, key)

    @JvmStatic
    fun clearAuthKey() = remove(KEY_AUTH)

    @JvmStatic
    fun isVaultConfigured(): Boolean = getString(KEY_MASTER_PIN_HASH) != null

    @JvmStatic
    fun getString(key: String): String? = getInstance().getString(key, null)

    @JvmStatic
    fun setString(key: String, value: String) {
        getInstance().edit().putString(key, value).apply()
    }

    @JvmStatic
    @JvmOverloads
    fun getBoolean(key: String, default: Boolean = false): Boolean =
        getInstance().getBoolean(key, default)

    @JvmStatic
    fun setBoolean(key: String, value: Boolean) {
        getInstance().edit().putBoolean(key, value).apply()
    }

    @JvmStatic
    fun remove(key: String) {
        getInstance().edit().remove(key).apply()
    }
}
