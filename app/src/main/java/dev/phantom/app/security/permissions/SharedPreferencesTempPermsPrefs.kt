package dev.phantom.app.security.permissions

import android.content.Context

// Work-profile persistence for the temporary-permission system. String sets are
// copied on read/write because SharedPreferences forbids mutating the returned set.
class SharedPreferencesTempPermsPrefs(context: Context) : TempPermsPrefs {
    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun getBoolean(key: String, def: Boolean): Boolean = prefs.getBoolean(key, def)

    override fun putBoolean(key: String, value: Boolean) {
        prefs.edit().putBoolean(key, value).apply()
    }

    override fun getInt(key: String, def: Int): Int = prefs.getInt(key, def)

    override fun putInt(key: String, value: Int) {
        prefs.edit().putInt(key, value).apply()
    }

    override fun getStringSet(key: String): Set<String> =
        HashSet(prefs.getStringSet(key, emptySet()) ?: emptySet())

    override fun putStringSet(key: String, value: Set<String>) {
        prefs.edit().putStringSet(key, HashSet(value)).apply()
    }

    private companion object {
        const val PREFS_NAME = "phantom_temp_permissions"
    }
}
