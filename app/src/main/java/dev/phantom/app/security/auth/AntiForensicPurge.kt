package dev.phantom.app.security.auth

import android.content.Context
import dev.phantom.app.security.policy.PolicyFlags
import dev.phantom.app.util.AuthenticationUtility
import dev.phantom.app.util.FileProviderProxy
import dev.phantom.app.util.LocalStorageManager
import java.io.File

// Anti-forensic purge executed in the personal profile (user 0) alongside a
// work-profile wipe, so the decoy vault keeps no residue of the destroyed
// profile: caches, forward-proxy handles, setup flags, freeze queues, VPN
// configuration and the now-useless cross-profile auth key.
object AntiForensicPurge {
    @JvmStatic
    fun purge(context: Context) {
        clearContents(context.cacheDir)
        context.externalCacheDir?.let { clearContents(it) }

        // FileShuttle transfers are pipe-backed; the only residual handle is
        // the static forward proxy used for cross-profile APK installs.
        FileProviderProxy.clearForwardProxy()

        val storage = LocalStorageManager.getInstance()
        storage.setBoolean(LocalStorageManager.PREF_HAS_SETUP, false)
        storage.setBoolean(LocalStorageManager.PREF_IS_SETTING_UP, false)
        storage.setStringList(LocalStorageManager.PREF_AUTO_FREEZE_LIST_WORK_PROFILE, emptyArray())
        storage.setStringList(LocalStorageManager.PREF_PENDING_FREEZE_QUEUE, emptyArray())
        storage.remove(PolicyFlags.PREF_VPN_MODE)
        storage.remove(PolicyFlags.PREF_VPN_PACKAGE)

        AuthenticationUtility.reset()
    }

    private fun clearContents(dir: File) {
        val children = dir.listFiles() ?: return
        for (child in children) {
            if (child.isDirectory) {
                clearContents(child)
                child.delete()
            } else {
                child.delete()
            }
        }
    }
}
