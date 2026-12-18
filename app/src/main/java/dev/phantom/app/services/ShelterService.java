package dev.phantom.app.services;

import android.app.Activity;
import android.app.Service;
import android.app.admin.DevicePolicyManager;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.database.ContentObserver;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Binder;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.RemoteException;
import android.provider.MediaStore;

import androidx.annotation.Nullable;

import dev.phantom.app.R;
import dev.phantom.app.ShelterApplication;
import dev.phantom.app.security.CrossProfileAuthCore;
import dev.phantom.app.security.SecureStorageManager;
import dev.phantom.app.security.policy.PolicyHardeningManager;
import dev.phantom.app.security.permissions.PermissionWatchJobService;
import dev.phantom.app.security.permissions.TempPermissionManager;
import dev.phantom.app.security.sanitize.GalleryMediaSanitizer;
import dev.phantom.app.security.sanitize.GallerySanitizerJobService;
import dev.phantom.app.security.vpn.CommunityVpnConnector;
import dev.phantom.app.receivers.ShelterDeviceAdminReceiver;
import dev.phantom.app.ui.DummyActivity;
import dev.phantom.app.util.ApplicationInfoWrapper;
import dev.phantom.app.util.FileProviderProxy;
import dev.phantom.app.util.UriForwardProxy;
import dev.phantom.app.util.Utility;

import javax.crypto.KeyGenerator;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

public class ShelterService extends Service {
    public static final int RESULT_CANNOT_INSTALL_SYSTEM_APP = 100001;

    private static final int NOTIFICATION_ID = 0x49a11;
    private DevicePolicyManager mPolicyManager = null;
    private boolean mIsProfileOwner = false;
    private PackageManager mPackageManager = null;
    private ComponentName mAdminComponent = null;
    private ContentObserver mGalleryObserver = null;
    private ScheduledExecutorService mGalleryExecutor = null;
    private ScheduledFuture<?> mPendingGalleryScan = null;
    // When we need to start an activity, we need something else to do it for us
    // as per background limitation of Android 10
    // We mostly need this for app cloning / installation
    // (we could probably just invoke DummyActivity directly from the other side,
    //  but there are cases where DummyActivity isn't needed, e.g. when cloning
    //  system applications. These cases can be handled without DummyActivity
    //  and without any visual interference.)
    // Note that this proxy can only start activity that is accessible to the
    // main profile and within the application itself.
    private IStartActivityProxy mStartActivityProxy = null;
    private IShelterService.Stub mBinder = new IShelterService.Stub() {
        @Override
        public void ping() {
            enforceCallerIsSelf();
            // Do nothing, just let the other side know we are alive
        }

        @Override
        public String getAuthKey() {
            enforceCallerIsSelf();
            return SecureStorageManager.getAuthKey();
        }

        @Override
        public void stopShelterService(boolean kill) {
            enforceCallerIsSelf();
            // dirty: just wait for some time and kill this service itself
            new Thread(() -> {
                try {
                    Thread.sleep(1);
                } catch (Exception e) {

                }

                ((ShelterApplication) getApplication()).unbindShelterService();

                if (kill && !(mIsProfileOwner && FreezeService.hasPendingAppToFreeze(ShelterService.this))) {
                    // Just kill the entire process if this signal is received and the process has nothing to do
                    System.exit(0);
                }
            }).start();
        }

        @Override
        public void getApps(IGetAppsCallback callback, boolean showAll) {
            enforceCallerIsSelf();
            new Thread(() -> {
                int pmFlags = PackageManager.MATCH_DISABLED_COMPONENTS | PackageManager.MATCH_UNINSTALLED_PACKAGES;
                List<ApplicationInfoWrapper> list = mPackageManager.getInstalledApplications(pmFlags)
                        .stream()
                        .filter((it) -> !it.packageName.equals(getPackageName()))
                        .filter((it) -> {
                            boolean isSystem = (it.flags & ApplicationInfo.FLAG_SYSTEM) != 0;
                            boolean isHidden = isHidden(it.packageName);
                            boolean isInstalled = (it.flags & ApplicationInfo.FLAG_INSTALLED) != 0;
                            boolean canLaunch = mPackageManager.getLaunchIntentForPackage(it.packageName) != null;

                            return showAll || (!isSystem && isInstalled) || isHidden || canLaunch;
                        })
                        .map(ApplicationInfoWrapper::new)
                        .map((it) -> it.loadLabel(mPackageManager)
                                .setHidden(isHidden(it.getPackageName()))
                                .setVersionCode(versionCodeOf(it.getPackageName())))
                        .sorted((x, y) -> {
                            // Sort hidden apps at the last
                            if (x.isHidden() && !y.isHidden()) {
                                return 1;
                            } else if (!x.isHidden() && y.isHidden()) {
                                return -1;
                            } else {
                                return x.getLabel().compareTo(y.getLabel());
                            }
                        })
                        .collect(Collectors.toList());

                try {
                    callback.callback(list);
                } catch (RemoteException e) {
                    // Do Nothing
                }
            }).start();
        }

        @Override
        public void loadIcon(ApplicationInfoWrapper info, ILoadIconCallback callback) {
            enforceCallerIsSelf();
            new Thread(() -> {
                Bitmap icon = Utility.drawableToBitmap(info.getInfo().loadUnbadgedIcon(mPackageManager));

                try {
                    callback.callback(icon);
                } catch (RemoteException e) {
                    // Do Nothing
                }
            }).start();
        }

        @Override
        public void installApp(ApplicationInfoWrapper app, IAppInstallCallback callback) throws RemoteException {
            enforceCallerIsSelf();
            if (!app.isSystem()) {
                // Installing a non-system app requires firing up PackageInstaller
                // Delegate this operation to DummyActivity because
                // Only it can receive a result
                Intent intent = new Intent(DummyActivity.INSTALL_PACKAGE);
                intent.setComponent(new ComponentName(ShelterService.this, DummyActivity.class));
                intent.putExtra("package", app.getPackageName());
                intent.putExtra("apk", app.getSourceDir());
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                    intent.putExtra("split_apks", app.getSplitApks());

                // Send the callback to the DummyActivity
                Bundle callbackExtra = new Bundle();
                callbackExtra.putBinder("callback", callback.asBinder());
                intent.putExtra("callback", callbackExtra);
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                DummyActivity.registerSameProcessRequest(intent);
                if (mStartActivityProxy != null)
                    mStartActivityProxy.startActivity(intent);
            } else {
                if (mIsProfileOwner) {
                    // We can only enable system apps in our own profile
                    mPolicyManager.enableSystemApp(
                            mAdminComponent,
                            app.getPackageName());

                    // Also set the hidden state to false.
                    mPolicyManager.setApplicationHidden(
                            mAdminComponent,
                            app.getPackageName(), false);

                    callback.callback(Activity.RESULT_OK);
                } else {
                    callback.callback(RESULT_CANNOT_INSTALL_SYSTEM_APP);
                }
            }
        }

        @Override
        public void installApk(UriForwardProxy uriForwarder, IAppInstallCallback callback) throws RemoteException {
            enforceCallerIsSelf();
            // Directly install an APK through a given Fd
            // instead of installing an existing one
            Intent intent = new Intent(DummyActivity.INSTALL_PACKAGE);
            intent.setComponent(new ComponentName(ShelterService.this, DummyActivity.class));
            // Generate a content Uri pointing to the Fd
            // DummyActivity is expected to release the Fd after finishing
            Uri uri = FileProviderProxy.setUriForwardProxy(uriForwarder, "apk");
            intent.putExtra("direct_install_apk", uri);

            // Send the callback to the DummyActivity
            Bundle callbackExtra = new Bundle();
            callbackExtra.putBinder("callback", callback.asBinder());
            intent.putExtra("callback", callbackExtra);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            DummyActivity.registerSameProcessRequest(intent);
            if (mStartActivityProxy != null)
                mStartActivityProxy.startActivity(intent);
        }

        @Override
        public void uninstallApp(ApplicationInfoWrapper app, IAppInstallCallback callback) throws RemoteException {
            enforceCallerIsSelf();
            if (!app.isSystem()) {
                // Similarly, fire up DummyActivity to do uninstallation for us
                Intent intent = new Intent(DummyActivity.UNINSTALL_PACKAGE);
                intent.setComponent(new ComponentName(ShelterService.this, DummyActivity.class));
                intent.putExtra("package", app.getPackageName());

                // Send the callback to the DummyActivity
                Bundle callbackExtra = new Bundle();
                callbackExtra.putBinder("callback", callback.asBinder());
                intent.putExtra("callback", callbackExtra);
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                DummyActivity.registerSameProcessRequest(intent);

                if (mStartActivityProxy != null)
                    mStartActivityProxy.startActivity(intent);
            } else {
                if (mIsProfileOwner) {
                    // This is essentially the same as disabling the system app
                    // There is no way to reverse the "enableSystemApp" operation here
                    mPolicyManager.setApplicationHidden(
                            mAdminComponent,
                            app.getPackageName(), true);
                    callback.callback(Activity.RESULT_OK);
                } else {
                    callback.callback(RESULT_CANNOT_INSTALL_SYSTEM_APP);
                }
            }
        }

        @Override
        public void freezeApp(ApplicationInfoWrapper app) {
            enforceCallerIsSelf();
            if (!mIsProfileOwner)
                throw new IllegalArgumentException("Cannot freeze app without being profile owner");

            mPolicyManager.setApplicationHidden(
                    mAdminComponent,
                    app.getPackageName(), true);
        }

        @Override
        public void unfreezeApp(ApplicationInfoWrapper app) {
            enforceCallerIsSelf();
            if (!mIsProfileOwner)
                throw new IllegalArgumentException("Cannot unfreeze app without being profile owner");

            mPolicyManager.setApplicationHidden(
                    mAdminComponent,
                    app.getPackageName(), false);
        }

        @Override
        public boolean hasUsageStatsPermission() {
            enforceCallerIsSelf();
            return Utility.checkUsageStatsPermission(ShelterService.this);
        }

        @Override
        public boolean hasSystemAlertPermission() {
            enforceCallerIsSelf();
            return Utility.checkSystemAlertPermission(ShelterService.this);
        }

        @Override
        public boolean hasAllFileAccessPermission() {
            enforceCallerIsSelf();
            return Utility.checkAllFileAccessPermission();
        }

        @Override
        public List<String> getCrossProfileWidgetProviders() {
            enforceCallerIsSelf();
            if (!mIsProfileOwner)
                throw new IllegalStateException("Cannot access cross-profile widget providers without being profile owner");
            return mPolicyManager.getCrossProfileWidgetProviders(mAdminComponent);
        }

        @Override
        public boolean setCrossProfileWidgetProviderEnabled(String pkgName, boolean enabled) {
            enforceCallerIsSelf();
            if (!mIsProfileOwner)
                throw new IllegalStateException("Cannot access cross-profile widget providers without being profile owner");
            if (enabled) {
                return mPolicyManager.addCrossProfileWidgetProvider(mAdminComponent, pkgName);
            } else {
                return mPolicyManager.removeCrossProfileWidgetProvider(mAdminComponent, pkgName);
            }
        }

        @Override
        public void setStartActivityProxy(IStartActivityProxy proxy) {
            enforceCallerIsSelf();
            mStartActivityProxy = proxy;
        }

        @Override
        public List<String> getCrossProfilePackages() throws RemoteException {
            enforceCallerIsSelf();
            if (!mIsProfileOwner)
                throw new IllegalStateException("Cannot access cross-profile packages without being profile owner");
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R)
                throw new IllegalStateException("Cross-profile packages support is only available on Android 11 and later");
            return new ArrayList<>(mPolicyManager.getCrossProfilePackages(mAdminComponent));
        }

        @Override
        public int getProfileUserId() {
            enforceCallerIsSelf();
            return android.os.Process.myUid() / 100000;
        }

        @Override
        public List<String> getVpnPackages() {
            enforceCallerIsSelf();
            return CommunityVpnConnector.vpnPackages(ShelterService.this);
        }

        @Override
        public List<String> getVerifiedCommunityVpns() {
            enforceCallerIsSelf();
            List<String> result = new ArrayList<>();
            for (CommunityVpnConnector.CommunityClient client :
                    CommunityVpnConnector.verifiedClients(ShelterService.this)) {
                result.add(client.getPackageName());
            }
            return result;
        }

        @Override
        public boolean isSeparateWorkLockConfigured() {
            enforceCallerIsSelf();
            if (!mIsProfileOwner) return false;
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    // Unified (parent-shared) locks are not a separate work lock.
                    if (mPolicyManager.isUsingUnifiedPassword(mAdminComponent)) {
                        return false;
                    }
                }
                // Direct check of this profile's own credential. Do not rely on
                // isActivePasswordSufficient() alone: with no password policy it
                // can report true even when no lock exists.
                android.app.KeyguardManager keyguard = getSystemService(android.app.KeyguardManager.class);
                if (keyguard != null) {
                    return keyguard.isDeviceSecure();
                }
                return mPolicyManager.isActivePasswordSufficient();
            } catch (RuntimeException e) {
                return false;
            }
        }

        @Override
        public List<String> getInstalledSafeImes() {
            enforceCallerIsSelf();
            return PolicyHardeningManager.installedSafeImes(ShelterService.this);
        }

        @Override
        public boolean isSafeImeRestricted() {
            enforceCallerIsSelf();
            if (!mIsProfileOwner || Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
                return false;
            }
            try {
                return PolicyHardeningManager.isSafeImeEnforced(
                        ShelterService.this, mPolicyManager, mAdminComponent);
            } catch (RuntimeException e) {
                return false;
            }
        }

        @Override
        public boolean isVpnLockdownActive() {
            enforceCallerIsSelf();
            if (!mIsProfileOwner) return false;
            try {
                if (mPolicyManager.getAlwaysOnVpnPackage(mAdminComponent) == null) {
                    return false;
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    return mPolicyManager.isAlwaysOnVpnLockdownEnabled(mAdminComponent);
                }
                return true;
            } catch (RuntimeException e) {
                return false;
            }
        }

        @Override
        public void setCrossProfilePackages(List<String> packages) throws RemoteException {
            enforceCallerIsSelf();
            if (!mIsProfileOwner)
                throw new IllegalStateException("Cannot access cross-profile packages without being profile owner");
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R)
                throw new IllegalStateException("Cross-profile packages support is only available on Android 11 and later");
            mPolicyManager.setCrossProfilePackages(mAdminComponent, new HashSet<>(packages));
        }

        @Override
        public boolean isWorkStorageManagerGranted() {
            enforceCallerIsSelf();
            return GalleryMediaSanitizer.hasStoragePermission(ShelterService.this);
        }

        @Override
        public int sanitizeWorkGalleryNow() {
            enforceCallerIsSelf();
            GalleryMediaSanitizer.ScanResult result =
                    GalleryMediaSanitizer.sanitizeAll(ShelterService.this);
            return result.getImagesCleaned() + result.getVideosCleaned();
        }

        @Override
        public void setTempPermsConfig(boolean enabled, int durationMinutes) {
            enforceCallerIsSelf();
            TempPermissionManager.configure(ShelterService.this, enabled, durationMinutes);
        }

        @Override
        public String getTempPermsSnapshotJson() {
            enforceCallerIsSelf();
            return TempPermissionManager.snapshotJson(ShelterService.this);
        }

        @Override
        public void markPermissionPermanent(String packageName, String permission, boolean permanent) {
            enforceCallerIsSelf();
            TempPermissionManager.setPermanent(ShelterService.this, packageName, permission, permanent);
        }

        @Override
        public void grantPermissionTemporarily(String packageName, String permission, int durationMinutes) {
            enforceCallerIsSelf();
            TempPermissionManager.grantTemporarily(ShelterService.this, packageName, permission, durationMinutes);
        }

        @Override
        public void revokePermissionNow(String packageName, String permission) {
            enforceCallerIsSelf();
            TempPermissionManager.revokeNow(ShelterService.this, packageName, permission);
        }
    };

    @Override
    public void onCreate() {
        mPolicyManager = getSystemService(DevicePolicyManager.class);
        mPackageManager = getPackageManager();
        mIsProfileOwner = mPolicyManager.isProfileOwnerApp(getPackageName());
        mAdminComponent = new ComponentName(getApplicationContext(), ShelterDeviceAdminReceiver.class);
        if (mIsProfileOwner && SecureStorageManager.getAuthKey() == null) {
            // The profile owner is the single source of truth for the shared key.
            // It is handed to the main profile only through this authenticated binder.
            try {
                KeyGenerator keyGen = KeyGenerator.getInstance("HmacSHA256");
                keyGen.init(256);
                SecureStorageManager.setAuthKey(
                        CrossProfileAuthCore.bytesToHex(keyGen.generateKey().getEncoded()));
            } catch (NoSuchAlgorithmException e) {
                throw new IllegalStateException("HmacSHA256 key generation unavailable", e);
            }
        }
        if (mIsProfileOwner) {
            registerGalleryObserver();
            GallerySanitizerJobService.schedule(this);
            // Re-arm temporary-permission timers after (re)start / reboot and
            // revoke anything that expired while the profile was down.
            PermissionWatchJobService.schedule(this);
            TempPermissionManager.scanAndEnforceAsync(this);
        }
    }

    private void registerGalleryObserver() {
        mGalleryExecutor = Executors.newSingleThreadScheduledExecutor();
        mGalleryObserver = new ContentObserver(new Handler(Looper.getMainLooper())) {
            @Override
            public void onChange(boolean selfChange) {
                scheduleGallerySanitize(1500L);
            }
        };
        getContentResolver().registerContentObserver(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI, true, mGalleryObserver);
        getContentResolver().registerContentObserver(
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI, true, mGalleryObserver);
        scheduleGallerySanitize(300L);
    }

    private synchronized void scheduleGallerySanitize(long delayMs) {
        if (mGalleryExecutor == null || mGalleryExecutor.isShutdown()) return;
        if (mPendingGalleryScan != null) {
            mPendingGalleryScan.cancel(false);
        }
        mPendingGalleryScan = mGalleryExecutor.schedule(
                () -> GalleryMediaSanitizer.sanitizeAll(ShelterService.this),
                delayMs,
                TimeUnit.MILLISECONDS);
    }

    // The binder is protected by BIND_DEVICE_ADMIN, but the activity-result
    // handshake could hand it to another app in the same profile. Every call
    // must therefore originate from our own package (same package name in the
    // other profile is guaranteed by the system to share our signature).
    private void enforceCallerIsSelf() {
        int callingUid = Binder.getCallingUid();
        int myUid = android.os.Process.myUid();
        // getPackagesForUid() throws for UIDs of another profile, so compare
        // app IDs: the system guarantees the same package name (and signature)
        // for the same app ID across users; a foreign app has a different ID.
        // Android per-user UID range (UserHandle.PER_USER_RANGE is @hide)
        int range = 100000;
        if (callingUid % range != myUid % range) {
            throw new SecurityException("Caller is not Phantom");
        }
        if (callingUid / range == myUid / range) {
            String[] packages = getPackageManager().getPackagesForUid(callingUid);
            if (packages != null) {
                for (String pkg : packages) {
                    if (getPackageName().equals(pkg)) {
                        return;
                    }
                }
            }
            throw new SecurityException("Caller is not Phantom");
        }
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        if (intent.getBooleanExtra("foreground", false)) {
            setForeground();
        }
        return mBinder;
    }

    @Override
    public boolean onUnbind(Intent intent) {
        // Stop our foreground notification (if it was created at all) when
        // all clients have disconnected.
        // This helps to ensure no notification is left when the Shelter activity
        // is closed.
        stopForeground(true);
        return false;
    }

    private boolean isHidden(String packageName) {
        return mIsProfileOwner && mPolicyManager.isApplicationHidden(mAdminComponent, packageName);
    }

    // longVersionCode (API 28+) for the clone update detector; falls back to the
    // int versionCode on older APIs and to 0 if the package cannot be read.
    private long versionCodeOf(String packageName) {
        try {
            android.content.pm.PackageInfo pi = mPackageManager.getPackageInfo(packageName, 0);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                return pi.getLongVersionCode();
            }
            return pi.versionCode;
        } catch (PackageManager.NameNotFoundException e) {
            return 0L;
        }
    }

    @Override
    public void onDestroy() {
        if (mGalleryObserver != null) {
            getContentResolver().unregisterContentObserver(mGalleryObserver);
            mGalleryObserver = null;
        }
        if (mGalleryExecutor != null) {
            mGalleryExecutor.shutdownNow();
            mGalleryExecutor = null;
        }
        super.onDestroy();
    }

    private void setForeground() {
        startForeground(NOTIFICATION_ID, Utility.buildNotification(this,
                getString(R.string.app_name),
                getString(R.string.service_title),
                getString(R.string.service_desc),
                R.drawable.ic_notification_white_24dp));
    }
}
