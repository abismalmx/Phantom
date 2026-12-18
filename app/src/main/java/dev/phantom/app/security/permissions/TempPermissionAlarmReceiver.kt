package dev.phantom.app.security.permissions

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dev.phantom.app.util.Utility

// Fires when a temporary-permission timer expires; revokes every due grant and
// clears its notification. Heavy work runs off the broadcast main thread.
class TempPermissionAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (!Utility.isProfileOwner(context)) return
        val pending = goAsync()
        TempPermissionManager.runAsync(context) { ctx ->
            try {
                TempPermissionManager.revokeExpired(ctx)
            } finally {
                pending.finish()
            }
        }
    }
}
