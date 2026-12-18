package dev.phantom.app.services;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.PendingIntent;
import android.app.Service;
import android.app.admin.DevicePolicyManager;
import android.app.usage.UsageStats;
import android.app.usage.UsageStatsManager;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.IBinder;
import android.os.PowerManager;

import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

import dev.phantom.app.R;
import dev.phantom.app.receivers.ShelterDeviceAdminReceiver;
import dev.phantom.app.security.PendingFreezeQueue;
import dev.phantom.app.security.policy.PolicyHardeningManager;
import dev.phantom.app.ui.DummyActivity;
import dev.phantom.app.util.LocalStorageManager;
import dev.phantom.app.util.SettingsManager;
import dev.phantom.app.util.Utility;

// Freezes apps launched through "Unfreeze & Launch" when the screen locks.
// The pending queue is persisted so it survives process death; a watchdog
// alarm (and boot receiver) guarantees the freeze still happens if this
// process was killed between screen-off and the delayed freeze work.
public class FreezeService extends Service {
    public static final String EXTRA_FREEZE_NOW = "dev.phantom.app.extra.FREEZE_NOW";
    public static final String ACTION_WATCHDOG = "dev.phantom.app.action.FREEZE_WATCHDOG";
    private static final long WATCHDOG_GRACE_MS = 60_000;

    private static volatile PendingFreezeQueue sQueue;

    private static PendingFreezeQueue queue(Context context) {
        if (sQueue == null) {
            synchronized (FreezeService.class) {
                if (sQueue == null) {
                    LocalStorageManager storage = LocalStorageManager.getInstance();
                    sQueue = new PendingFreezeQueue(new PendingFreezeQueue.Store() {
                        @Override
                        public List<String> load() {
                            String[] arr = storage.getStringList(LocalStorageManager.PREF_PENDING_FREEZE_QUEUE);
                            List<String> list = new ArrayList<>();
                            for (String s : arr) {
                                if (s != null && !s.isEmpty()) list.add(s);
                            }
                            return list;
                        }

                        @Override
                        public void save(List<String> queue) {
                            storage.setStringList(LocalStorageManager.PREF_PENDING_FREEZE_QUEUE,
                                    queue.toArray(new String[0]));
                        }
                    });
                }
            }
        }
        return sQueue;
    }

    public static void registerAppToFreeze(Context context, String app) {
        if (PolicyHardeningManager.isVpnExcluded(context, app)) {
            return;
        }
        queue(context).add(app);
    }

    public static boolean hasPendingAppToFreeze(Context context) {
        return !queue(context).isEmpty();
    }

    public static void clearPendingApps(Context context) {
        queue(context).clear();
    }

    // An app being inactive for this amount of time will be frozen
    private static final long APP_INACTIVE_TIMEOUT = 1000;

    private static final int NOTIFICATION_ID = 0xe49c0;

    // Tracks whether mUnlockReceiver is currently registered so that
    // unregister can never throw IllegalArgumentException or leak.
    private final AtomicBoolean mUnlockReceiverRegistered = new AtomicBoolean(false);

    private final BroadcastReceiver mLockReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            // Capture usage statistics at the exact moment of screen lock:
            // no app is foreground afterwards.
            mScreenLockTime = System.currentTimeMillis();
            if (SettingsManager.getInstance().getSkipForegroundEnabled() &&
                    Utility.checkUsageStatsPermission(FreezeService.this)) {
                UsageStatsManager usm = getSystemService(UsageStatsManager.class);
                mUsageStats = usm.queryAndAggregateUsageStats(
                        mScreenLockTime - APP_INACTIVE_TIMEOUT, mScreenLockTime);
            }

            long freezeAt = System.currentTimeMillis()
                    + ((long) SettingsManager.getInstance().getAutoFreezeDelay()) * 1000;
            mAlarmManager.set(AlarmManager.RTC_WAKEUP, freezeAt, null, mFreezeWork, null);

            if (mUnlockReceiverRegistered.compareAndSet(false, true)) {
                ContextCompat.registerReceiver(FreezeService.this, mUnlockReceiver,
                        new IntentFilter(Intent.ACTION_SCREEN_ON), ContextCompat.RECEIVER_NOT_EXPORTED);
            }

            // Watchdog: if this process dies before the freeze work runs,
            // the alarm still fires and restores the persisted queue.
            mAlarmManager.set(AlarmManager.RTC_WAKEUP, freezeAt + WATCHDOG_GRACE_MS,
                    watchdogPendingIntent());
        }
    };

    private final BroadcastReceiver mUnlockReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            mAlarmManager.cancel(mFreezeWork);
            mAlarmManager.cancel(watchdogPendingIntent());
            unregisterUnlockReceiver();
        }
    };

    private Map<String, UsageStats> mUsageStats = new HashMap<>();
    private long mScreenLockTime = -1;

    private AlarmManager mAlarmManager;

    private final AlarmManager.OnAlarmListener mFreezeWork = () -> {
        synchronized (FreezeService.class) {
            unregisterUnlockReceiver();
            mAlarmManager.cancel(watchdogPendingIntent());
            freezePendingApps(true);
            stopSelf();
        }
    };

    private void unregisterUnlockReceiver() {
        if (mUnlockReceiverRegistered.compareAndSet(true, false)) {
            try {
                unregisterReceiver(mUnlockReceiver);
            } catch (IllegalArgumentException ignored) {
                // Already unregistered by the system; state flag is now consistent.
            }
        }
    }

    private void freezePendingApps(boolean honorForegroundSkip) {
        PendingFreezeQueue queue = queue(this);
        if (queue.isEmpty()) {
            return;
        }
        DevicePolicyManager dpm = getSystemService(DevicePolicyManager.class);
        ComponentName adminComponent = new ComponentName(this, ShelterDeviceAdminReceiver.class);
        for (String app : queue.snapshot()) {
            boolean shouldFreeze = !PolicyHardeningManager.isVpnExcluded(this, app);
            if (honorForegroundSkip) {
                UsageStats stats = mUsageStats.get(app);
                if (stats != null && mScreenLockTime - stats.getLastTimeUsed() <= APP_INACTIVE_TIMEOUT &&
                        stats.getTotalTimeInForeground() >= APP_INACTIVE_TIMEOUT) {
                    shouldFreeze = false;
                }
            }
            if (shouldFreeze) {
                try {
                    dpm.setApplicationHidden(adminComponent, app, true);
                } catch (SecurityException ignored) {
                    // Not profile owner (anymore); nothing we can do for this app.
                }
            }
        }
        queue.clear();
    }

    private PendingIntent watchdogPendingIntent() {
        Intent intent = new Intent(this, FreezeWatchdogReceiver.class);
        intent.setAction(ACTION_WATCHDOG);
        return PendingIntent.getBroadcast(this, 0, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    @Override
    public void onCreate() {
        super.onCreate();
        mAlarmManager = getSystemService(AlarmManager.class);
        // Restore any queue persisted by a previous process incarnation
        queue(this);
        ContextCompat.registerReceiver(this, mLockReceiver,
                new IntentFilter(Intent.ACTION_SCREEN_OFF), ContextCompat.RECEIVER_NOT_EXPORTED);
        setForeground();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && intent.getBooleanExtra(EXTRA_FREEZE_NOW, false)) {
            // Watchdog / boot recovery: freeze everything still pending, immediately.
            synchronized (FreezeService.class) {
                mAlarmManager.cancel(mFreezeWork);
                mAlarmManager.cancel(watchdogPendingIntent());
                unregisterUnlockReceiver();
                freezePendingApps(false);
                stopSelf();
            }
        }
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        unregisterUnlockReceiver();
        try {
            unregisterReceiver(mLockReceiver);
        } catch (IllegalArgumentException ignored) {
            // Already unregistered
        }
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private void setForeground() {
        Notification notification = Utility.buildNotification(this,
                getString(R.string.service_auto_freeze_title),
                getString(R.string.service_auto_freeze_title),
                getString(R.string.service_auto_freeze_desc),
                R.drawable.ic_lock_open_white_24dp
        );

        // Quick action: freeze everything now. Unsigned on purpose: the notification
        // PendingIntent outlives any signature window. PUBLIC_FREEZE_ALL is gated by
        // the external-shortcuts preference and only ever reduces exposure.
        Intent intentFreeze = new Intent(DummyActivity.PUBLIC_FREEZE_ALL);
        Utility.transferIntentToProfileUnsigned(this, intentFreeze);
        notification.actions = new Notification.Action[] {
                new Notification.Action.Builder(
                        null, getString(R.string.service_auto_freeze_now),
                        PendingIntent.getActivity(this, 0, intentFreeze,
                                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE)
                ).build()
        };

        startForeground(NOTIFICATION_ID, notification);
    }
}
