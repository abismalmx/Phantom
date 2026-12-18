package dev.phantom.app.security.permissions

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dev.phantom.app.util.Utility

// Handles the interactive notification actions: keep permanent or revoke now.
class TempPermissionActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (!Utility.isProfileOwner(context)) return
        val pkg = intent.getStringExtra(TempPermissionManager.EXTRA_PKG) ?: return
        val perm = intent.getStringExtra(TempPermissionManager.EXTRA_PERM) ?: return
        val action = intent.action ?: return
        val pending = goAsync()
        TempPermissionManager.runAsync(context) { ctx ->
            try {
                when (action) {
                    TempPermissionManager.ACTION_MARK_PERMANENT ->
                        TempPermissionManager.setPermanent(ctx, pkg, perm, true)
                    TempPermissionManager.ACTION_REVOKE_NOW ->
                        TempPermissionManager.revokeNow(ctx, pkg, perm)
                }
            } finally {
                pending.finish()
            }
        }
    }
}
