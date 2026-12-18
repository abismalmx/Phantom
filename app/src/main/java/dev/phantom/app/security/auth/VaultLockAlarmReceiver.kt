package dev.phantom.app.security.auth

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

// Fired by the exact alarm scheduled in VaultInactivityLock. The vault is
// locked only if the inactivity deadline really passed: an interaction that
// raced the alarm always wins.
class VaultLockAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        VaultInactivityLock.initialize(context)
        VaultInactivityLock.lockIfExpired()
    }
}
