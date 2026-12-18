package dev.phantom.app.security.permissions

import dev.phantom.app.BuildConfig

// Persistence abstraction so the store logic is pure and JVM-testable without
// Android. The production impl is SharedPreferencesTempPermsPrefs.
interface TempPermsPrefs {
    fun getBoolean(key: String, def: Boolean): Boolean
    fun putBoolean(key: String, value: Boolean)
    fun getInt(key: String, def: Int): Int
    fun putInt(key: String, value: Int)
    fun getStringSet(key: String): Set<String>
    fun putStringSet(key: String, value: Set<String>)
}

// Pure state of the temporary-permission system: config, permanent grants,
// pending expirations and the initial baseline of already-granted permissions.
class TempPermissionStore(private val prefs: TempPermsPrefs) {

    var isEnabled: Boolean
        get() = prefs.getBoolean(PREF_ENABLED, false)
        set(value) = prefs.putBoolean(PREF_ENABLED, value)

    var durationMinutes: Int
        get() = prefs.getInt(PREF_DURATION, DEFAULT_DURATION_MIN).coerceAtLeast(1)
        set(value) = prefs.putInt(PREF_DURATION, value.coerceAtLeast(1))

    fun permanentGrants(): Set<String> = prefs.getStringSet(KEY_PERMANENT)

    fun knownGranted(): Set<String> = prefs.getStringSet(KEY_KNOWN)

    fun pendingExpirations(): Map<String, Long> = decodeExpirations(prefs.getStringSet(KEY_PENDING))

    fun isPermanent(pkg: String, perm: String): Boolean = permanentGrants().contains(key(pkg, perm))

    fun markPermanent(pkg: String, perm: String) {
        prefs.putStringSet(KEY_PERMANENT, permanentGrants() + key(pkg, perm))
        removeExpiration(pkg, perm)
    }

    fun unmarkPermanent(pkg: String, perm: String) {
        prefs.putStringSet(KEY_PERMANENT, permanentGrants() - key(pkg, perm))
    }

    fun scheduleExpiration(pkg: String, perm: String, expireAtMs: Long) {
        val map = pendingExpirations().toMutableMap()
        map[key(pkg, perm)] = expireAtMs
        prefs.putStringSet(KEY_PENDING, encodeExpirations(map))
    }

    fun removeExpiration(pkg: String, perm: String) {
        val map = pendingExpirations().toMutableMap()
        if (map.remove(key(pkg, perm)) != null) {
            prefs.putStringSet(KEY_PENDING, encodeExpirations(map))
        }
    }

    fun clearPendingExpirations() = prefs.putStringSet(KEY_PENDING, emptySet())

    fun dueExpirations(nowMs: Long): List<Pair<String, String>> =
        pendingExpirations().filterValues { it <= nowMs }.keys.mapNotNull { parseKey(it) }

    fun setKnownGranted(keys: Set<String>) = prefs.putStringSet(KEY_KNOWN, keys)

    fun addKnownGranted(pkg: String, perm: String) =
        prefs.putStringSet(KEY_KNOWN, knownGranted() + key(pkg, perm))

    fun isExcluded(pkg: String, isSystem: Boolean): Boolean =
        pkg == BuildConfig.APPLICATION_ID || isSystem

    companion object {
        const val PREF_ENABLED = "temp_perms_enabled"
        const val PREF_DURATION = "temp_perms_duration_min"
        const val DEFAULT_DURATION_MIN = 15
        val DURATION_OPTIONS = listOf(5, 15, 30, 60)

        private const val KEY_PERMANENT = "permanent_grants"
        private const val KEY_PENDING = "pending_expirations"
        private const val KEY_KNOWN = "known_granted"

        // Sensitive runtime permissions monitored in the work profile. Literal
        // strings (== Manifest.permission.*) avoid API-gated field lint on minSdk 24.
        val MONITORED_PERMISSIONS = listOf(
            "android.permission.CAMERA",
            "android.permission.RECORD_AUDIO",
            "android.permission.ACCESS_FINE_LOCATION",
            "android.permission.ACCESS_COARSE_LOCATION",
            "android.permission.READ_PHONE_STATE",
            "android.permission.READ_PHONE_NUMBERS",
            "android.permission.READ_CONTACTS",
            "android.permission.READ_CALENDAR",
            "android.permission.ACTIVITY_RECOGNITION",
            "android.permission.READ_MEDIA_IMAGES",
            "android.permission.READ_MEDIA_VIDEO",
            "android.permission.READ_EXTERNAL_STORAGE"
        )

        fun key(pkg: String, perm: String): String = "$pkg|$perm"

        fun parseKey(key: String): Pair<String, String>? {
            val i = key.indexOf('|')
            if (i <= 0 || i == key.length - 1) return null
            return key.substring(0, i) to key.substring(i + 1)
        }

        private fun encodeExpirations(map: Map<String, Long>): Set<String> =
            map.map { (k, v) -> "$k=$v" }.toSet()

        private fun decodeExpirations(entries: Set<String>): Map<String, Long> {
            val out = HashMap<String, Long>()
            for (entry in entries) {
                val i = entry.lastIndexOf('=')
                if (i <= 0) continue
                val value = entry.substring(i + 1).toLongOrNull() ?: continue
                out[entry.substring(0, i)] = value
            }
            return out
        }
    }
}
