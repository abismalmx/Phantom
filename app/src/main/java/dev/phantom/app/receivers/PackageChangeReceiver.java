package dev.phantom.app.receivers;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import dev.phantom.app.security.policy.PolicyHardeningManager;
import dev.phantom.app.util.Utility;

// Re-applies the posture when a package is installed in the work profile, so
// apps installed later (e.g. from F-Droid) also get RECORD_AUDIO policy-denied
// and non-audited keyboards hidden.
public class PackageChangeReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (!Utility.isProfileOwner(context)) {
            return;
        }
        // The policy sweep touches every installed app; keep it off the
        // broadcast main thread to stay under the receiver timeout.
        final PendingResult pending = goAsync();
        final Context appContext = context.getApplicationContext();
        new Thread(() -> {
            try {
                PolicyHardeningManager.applyAll(appContext);
            } finally {
                pending.finish();
            }
        }).start();
    }
}