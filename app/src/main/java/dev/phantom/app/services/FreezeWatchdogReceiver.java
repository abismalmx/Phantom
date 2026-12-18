package dev.phantom.app.services;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import androidx.core.content.ContextCompat;

// Restores the persisted freeze queue after process death or reboot.
// Scheduled as an AlarmManager watchdog by FreezeService on every screen lock
// and re-armed on BOOT_COMPLETED while a queue is still pending.
public class FreezeWatchdogReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (!FreezeService.hasPendingAppToFreeze(context)) {
            return;
        }
        if (Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) {
            AlarmManager am = context.getSystemService(AlarmManager.class);
            am.set(AlarmManager.RTC_WAKEUP, System.currentTimeMillis() + 5_000,
                    watchdogIntent(context));
            return;
        }
        Intent service = new Intent(context, FreezeService.class);
        service.putExtra(FreezeService.EXTRA_FREEZE_NOW, true);
        ContextCompat.startForegroundService(context, service);
    }

    private PendingIntent watchdogIntent(Context context) {
        Intent watchdog = new Intent(context, FreezeWatchdogReceiver.class);
        watchdog.setAction(FreezeService.ACTION_WATCHDOG);
        return PendingIntent.getBroadcast(context, 0, watchdog,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }
}
