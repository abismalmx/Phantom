package dev.phantom.app.security.disguise

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import dev.phantom.app.security.SecureStorageManager

// Dynamic launcher identity through <activity-alias> components.
// Exactly one alias is enabled at a time in the personal profile; all of them
// stay disabled inside the work profile (enforced by Utility).
enum class Disguise(val aliasClass: String) {
    PHANTOM("dev.phantom.app.ui.AliasPhantom"),
    CALCULATOR("dev.phantom.app.ui.AliasCalculator"),
    NOTES("dev.phantom.app.ui.AliasNotes"),
    CLOCK("dev.phantom.app.ui.AliasClock");

    companion object {
        @JvmStatic
        fun fromName(name: String?): Disguise =
            entries.firstOrNull { it.name == name } ?: PHANTOM
    }
}

object DisguiseManager {
    @JvmStatic
    fun active(context: Context): Disguise =
        Disguise.fromName(SecureStorageManager.getString(SecureStorageManager.KEY_DISGUISE))

    // Some launchers take a few seconds to refresh the shortcut; the caller
    // should surface that notice. DONT_KILL_APP keeps the process alive.
    @JvmStatic
    fun apply(context: Context, disguise: Disguise): Boolean {
        val pm = context.packageManager
        var allSucceeded = true
        for (entry in Disguise.entries) {
            val component = ComponentName(context.packageName, entry.aliasClass)
            val state = if (entry == disguise) {
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            } else {
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED
            }
            try {
                pm.setComponentEnabledSetting(component, state, PackageManager.DONT_KILL_APP)
            } catch (e: IllegalArgumentException) {
                allSucceeded = false
            }
        }
        if (allSucceeded) {
            SecureStorageManager.setString(SecureStorageManager.KEY_DISGUISE, disguise.name)
        }
        return allSucceeded
    }

    @JvmStatic
    fun allAliasClasses(): List<String> = Disguise.entries.map { it.aliasClass }
}
