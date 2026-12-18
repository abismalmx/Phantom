package dev.phantom.app.security.privacy

import android.content.Context

// Snapshot entries use "$pkg|$op" keys; the two state flags live under reserved
// keys without '|', so readSnapshot/clearSnapshot only ever touch op entries.
class SharedPreferencesShieldStore(context: Context) : ShieldStore {
    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun readSnapshot(): Map<String, Int> =
        prefs.all.filterKeys { it.contains('|') }.mapValues { (_, value) -> value as Int }

    override fun writeSnapshot(snapshot: Map<String, Int>) {
        val editor = prefs.edit()
        prefs.all.keys.filter { it.contains('|') }.forEach { editor.remove(it) }
        snapshot.forEach { (key, mode) -> editor.putInt(key, mode) }
        editor.apply()
    }

    override fun clearSnapshot() {
        val editor = prefs.edit()
        prefs.all.keys.filter { it.contains('|') }.forEach { editor.remove(it) }
        editor.apply()
    }

    override fun isShieldEnabled(): Boolean = prefs.getBoolean(KEY_ENABLED, false)

    override fun setShieldEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_ENABLED, enabled).apply()
    }

    override fun isPendingResync(): Boolean = prefs.getBoolean(KEY_PENDING, false)

    override fun setPendingResync(pending: Boolean) {
        prefs.edit().putBoolean(KEY_PENDING, pending).apply()
    }

    private companion object {
        const val PREFS_NAME = "phantom_privacy_shield_snapshot"
        const val KEY_ENABLED = "shield_enabled"
        const val KEY_PENDING = "shield_pending_resync"
    }
}
