package dev.phantom.app.ui;

import android.Manifest;
import android.app.Activity;
import android.app.PendingIntent;
import android.app.ProgressDialog;
import android.app.admin.DevicePolicyManager;
import android.content.ComponentName;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.IBinder;
import android.os.RemoteException;
import android.os.StrictMode;
import android.os.UserManager;
import android.provider.Settings;
import android.view.LayoutInflater;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.ProgressBar;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;

import dev.phantom.app.R;
import dev.phantom.app.ShelterApplication;
import dev.phantom.app.security.FreezeCandidate;
import dev.phantom.app.security.FreezeSelection;
import dev.phantom.app.security.SameProcessTokenRegistry;
import dev.phantom.app.security.policy.PolicyHardeningManager;
import dev.phantom.app.security.SecureStorageManager;
import dev.phantom.app.security.VaultSession;
import dev.phantom.app.receivers.ShelterDeviceAdminReceiver;
import dev.phantom.app.services.FreezeService;
import dev.phantom.app.services.IAppInstallCallback;
import dev.phantom.app.services.IFileShuttleService;
import dev.phantom.app.services.IFileShuttleServiceCallback;
import dev.phantom.app.util.AuthenticationUtility;
import dev.phantom.app.util.FileProviderProxy;
import dev.phantom.app.util.InstallationProgressListener;
import dev.phantom.app.util.LocalStorageManager;
import dev.phantom.app.util.SettingsManager;
import dev.phantom.app.util.Utility;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

// DummyActivity does nothing about presenting any UI
// It is a wrapper over various different operations
// that might be required to perform across user profiles
// which is only possible through Intents that are in
// the crossProfileIntentFilter
public class DummyActivity extends Activity {
    public static final String FINALIZE_PROVISION = "dev.phantom.app.action.FINALIZE_PROVISION";
    public static final String START_SERVICE = "dev.phantom.app.action.START_SERVICE";
    public static final String TRY_START_SERVICE = "dev.phantom.app.action.TRY_START_SERVICE";
    public static final String INSTALL_PACKAGE = "dev.phantom.app.action.INSTALL_PACKAGE";
    public static final String UNINSTALL_PACKAGE = "dev.phantom.app.action.UNINSTALL_PACKAGE";
    public static final String UNFREEZE_AND_LAUNCH = "dev.phantom.app.action.UNFREEZE_AND_LAUNCH";
    public static final String PUBLIC_UNFREEZE_AND_LAUNCH = "dev.phantom.app.action.PUBLIC_UNFREEZE_AND_LAUNCH";
    public static final String PUBLIC_FREEZE_ALL = "dev.phantom.app.action.PUBLIC_FREEZE_ALL";
    public static final String FREEZE_ALL_IN_LIST = "dev.phantom.app.action.FREEZE_ALL_IN_LIST";
    // If we use the same intent for parent -> profile and profile -> parent, the user will
    // be prompted with the action chooser with only one choice in it when the intent is
    // forwarded by Utility.transferIntentToProfile()
    // This is a bad experience, so we use two to avoid this.
    public static final String START_FILE_SHUTTLE = "dev.phantom.app.action.START_FILE_SHUTTLE";
    public static final String START_FILE_SHUTTLE_2 = "dev.phantom.app.action.START_FILE_SHUTTLE_2";
    public static final String SYNCHRONIZE_PREFERENCE = "dev.phantom.app.action.SYNCHRONIZE_PREFERENCE";
    public static final String PACKAGEINSTALLER_CALLBACK = "dev.phantom.app.action.PACKAGEINSTALLER_CALLBACK";
    // Signed, profile-owner-only panic / duress / security setup responses
    public static final String FREEZE_ALL = "dev.phantom.app.action.FREEZE_ALL";
    public static final String WIPE_PROFILE = "dev.phantom.app.action.WIPE_PROFILE";
    public static final String OPEN_WORK_LOCK_SETTINGS = "dev.phantom.app.action.OPEN_WORK_LOCK_SETTINGS";
    public static final String OPEN_WORK_STORAGE_SETTINGS = "dev.phantom.app.action.OPEN_WORK_STORAGE_SETTINGS";

    // Bootstrap actions allowed without a signature. They only establish the
    // service handshake; every sensitive binder call behind them verifies the
    // caller package, and no key material ever travels through these intents.
    private static final List<String> ACTIONS_ALLOWED_WITHOUT_SIGNATURE = Arrays.asList(
            FINALIZE_PROVISION,
            START_SERVICE,
            TRY_START_SERVICE);

    // Only these actions are allowed to be called from the same process (pre-registered)
    // without a valid signature
    private static final List<String> ACTIONS_ALLOWED_WITHOUT_SIGNATURE_SAME_PROCESS = Arrays.asList(
            INSTALL_PACKAGE,
            UNINSTALL_PACKAGE,
            UNFREEZE_AND_LAUNCH);

    private static final int REQUEST_INSTALL_PACKAGE = 1;
    private static final int REQUEST_PERMISSION_EXTERNAL_STORAGE= 2;
    private static final int REQUEST_PERMISSION_POST_NOTIFICATIONS = 3;

    private static boolean sHasRequestedPermission = false;

    // Single-use cryptographic tokens bound to (action, targetPackage, expiry).
    // In-memory only: another process can never present a valid token.
    private static final SameProcessTokenRegistry SAME_PROCESS_TOKENS = new SameProcessTokenRegistry();

    // Register that an intent will be sent to this Activity without signature
    // from the same process. The token is consumed on first use.
    public static void registerSameProcessRequest(Intent intent) {
        String token = SAME_PROCESS_TOKENS.register(intent.getAction(), targetPackageOf(intent));
        intent.putExtra("same_process_token", token);
    }

    // PackageInstaller delivers its callback in multiple stages (pending user
    // action, then terminal). The token is bound to the installer sessionId when
    // known and is consumed only on the terminal stage.
    private static void registerInstallerCallback(Intent intent, Integer sessionId) {
        String token = SAME_PROCESS_TOKENS.registerMultiStage(
                PACKAGEINSTALLER_CALLBACK, targetPackageOf(intent), sessionId);
        intent.putExtra("same_process_token", token);
    }

    private static boolean checkSameProcessRequest(Intent intent) {
        String action = intent.getAction();
        if (!ACTIONS_ALLOWED_WITHOUT_SIGNATURE_SAME_PROCESS.contains(action)) {
            return false;
        }
        return SAME_PROCESS_TOKENS.consume(
                intent.getStringExtra("same_process_token"), action, targetPackageOf(intent));
    }

    private static String targetPackageOf(Intent intent) {
        String pkg = intent.getStringExtra("package");
        if (pkg == null) pkg = intent.getStringExtra("packageName");
        if (pkg == null && intent.getComponent() != null) pkg = intent.getComponent().getPackageName();
        return pkg;
    }

    // PUBLIC_* actions are reachable from launcher shortcuts and notifications.
    // Both require the explicit user preference. Unfreezing additionally requires
    // an unlocked (or unconfigured) vault; freezing only ever reduces exposure,
    // so it stays available even while locked.
    private boolean publicActionAllowed(String action) {
        boolean prefAllowed = LocalStorageManager.getInstance()
                .getBoolean(LocalStorageManager.PREF_ALLOW_EXTERNAL_SHORTCUTS, true);
        if (PUBLIC_UNFREEZE_AND_LAUNCH.equals(action)) {
            // Public unfreeze is a personal-profile launcher-shortcut feature.
            // The work profile has no vault session: never allow it unsigned there.
            if (mIsProfileOwner) {
                return false;
            }
            if (!SecureStorageManager.isVaultConfigured()) {
                return true;
            }
            // A decoy session must never expose real work-profile apps.
            if (VaultSession.currentMode() == VaultSession.MODE_DECOY) {
                return false;
            }
            if (prefAllowed) {
                return true;
            }
            return VaultSession.currentMode() == VaultSession.MODE_REAL;
        }
        return prefAllowed;
    }

    private boolean mIsProfileOwner = false;
    private DevicePolicyManager mPolicyManager = null;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        mPolicyManager = getSystemService(DevicePolicyManager.class);
        mIsProfileOwner = mPolicyManager.isProfileOwnerApp(getPackageName());
        if (mIsProfileOwner) {
            // Policies are idempotent. Applying them off the main thread keeps
            // this activity and the binder handshake responsive: the per-app
            // permission/IME loops can exceed the ANR threshold on profiles
            // with many installed apps.
            final android.content.Context appContext = getApplicationContext();
            new Thread(() -> {
                Utility.enforceWorkProfilePolicies(appContext);
                Utility.enforceUserRestrictions(appContext);
                PolicyHardeningManager.applyAll(appContext);
                SettingsManager.getInstance().applyAll();
            }).start();

            synchronized (DummyActivity.class) {
                // Do not show permission dialog during finalization -- it will conflict with the provisioning UI
                // Never let the notification dialog block the binder handshake
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !sHasRequestedPermission
                        && !FINALIZE_PROVISION.equals(getIntent().getAction())
                        && !TRY_START_SERVICE.equals(getIntent().getAction())
                        && !START_SERVICE.equals(getIntent().getAction())) {
                    // Avoid requesting permission multiple times in one session
                    // This also prevents multiple instances of DummyActivity from being blocked on each other
                    sHasRequestedPermission = true;
                    // We pretty much only send notifications to keep the process inside work profile alive
                    // as such, only request the notification permission from inside the profile
                    // This will ideally be shown and done when the user sees the app list UI for the first time
                    if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                            != PackageManager.PERMISSION_GRANTED) {
                        requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQUEST_PERMISSION_POST_NOTIFICATIONS);
                        // Continue once the request has been completed (see onRequestPermissionResult)
                        return;
                    }
                }
            }
        }

        init();
    }

    private void init() {
        Intent intent = getIntent();

        if (PACKAGEINSTALLER_CALLBACK.equals(intent.getAction())) {
            handleInstallerCallback(intent);
            return;
        }

        // Same-process single-use token first, then canonical HMAC signature.
        // There is no trust-on-first-use path: keys never travel inside intents.
        if (!checkSameProcessRequest(intent) && !AuthenticationUtility.checkIntent(intent)) {
            String action = intent.getAction();
            if (PUBLIC_FREEZE_ALL.equals(action) || PUBLIC_UNFREEZE_AND_LAUNCH.equals(action)) {
                if (!publicActionAllowed(action)) {
                    if (PUBLIC_UNFREEZE_AND_LAUNCH.equals(action)
                            && !mIsProfileOwner
                            && VaultSession.currentMode() != VaultSession.MODE_DECOY) {
                        String targetPkg = intent.getStringExtra("packageName");
                        if (targetPkg != null && !targetPkg.isEmpty()) {
                            Intent unlock = new Intent(this, dev.phantom.app.ui.vault.VaultActivity.class);
                            unlock.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
                            unlock.putExtra("pending_shortcut_pkg", targetPkg);
                            startActivity(unlock);
                        }
                    }
                    finish();
                    return;
                }
            } else if (!ACTIONS_ALLOWED_WITHOUT_SIGNATURE.contains(action)) {
                // Unauthenticated! Just exit IMMEDIATELY
                finish();
                return;
            }
        }

        if (START_SERVICE.equals(intent.getAction())) {
            actionStartService();
        } else if (TRY_START_SERVICE.equals(intent.getAction())) {
            // Dummy activity with dummy intent won't ever fail :)
            // This is used for testing if work mode is disabled from MainActivity
            setResult(RESULT_OK);
            finish();
        } else if (INSTALL_PACKAGE.equals(intent.getAction())) {
            actionInstallPackage();
        } else if (UNINSTALL_PACKAGE.equals(intent.getAction())) {
            actionUninstallPackage();
        } else if (FINALIZE_PROVISION.equals(intent.getAction())) {
            actionFinalizeProvision();
        } else if (UNFREEZE_AND_LAUNCH.equals(intent.getAction()) || PUBLIC_UNFREEZE_AND_LAUNCH.equals(intent.getAction())) {
            actionUnfreezeAndLaunch();
        } else if (PUBLIC_FREEZE_ALL.equals(intent.getAction())) {
            actionPublicFreezeAll();
        } else if (FREEZE_ALL_IN_LIST.equals(intent.getAction())) {
            actionFreezeAllInList();
        } else if (START_FILE_SHUTTLE.equals(intent.getAction()) || START_FILE_SHUTTLE_2.equals(intent.getAction())) {
            actionStartFileShuttle();
        } else if (SYNCHRONIZE_PREFERENCE.equals(intent.getAction())) {
            actionSynchronizePreference();
        } else if (FREEZE_ALL.equals(intent.getAction())) {
            actionFreezeAll();
        } else if (WIPE_PROFILE.equals(intent.getAction())) {
            actionWipeProfile();
        } else if (OPEN_WORK_LOCK_SETTINGS.equals(intent.getAction())) {
            actionOpenWorkLockSettings();
        } else if (OPEN_WORK_STORAGE_SETTINGS.equals(intent.getAction())) {
            actionOpenWorkStorageSettings();
        } else {
            finish();
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);

        if (PACKAGEINSTALLER_CALLBACK.equals(intent.getAction())) {
            handleInstallerCallback(intent);
        } else if (SYNCHRONIZE_PREFERENCE.equals(intent.getAction())) {
            // singleTask delivers rapid preference syncs to the live instance;
            // without this they were silently dropped.
            setIntent(intent);
            actionSynchronizePreference();
        } else if (TRY_START_SERVICE.equals(intent.getAction())) {
            // singleTask also redirects the handshake here when an instance is
            // still finishing; ignoring it left the caller waiting forever.
            setIntent(intent);
            setResult(RESULT_OK);
            finish();
        } else if (START_SERVICE.equals(intent.getAction())) {
            setIntent(intent);
            actionStartService();
        }
    }

    // Only our own PackageInstaller PendingIntent (pre-registered multi-stage
    // token) may deliver results. The intermediate STATUS_PENDING_USER_ACTION
    // stage validates without consuming; the terminal stage consumes the token.
    private void handleInstallerCallback(Intent intent) {
        Bundle extras = intent.getExtras();
        if (extras == null) {
            return;
        }
        int status = extras.getInt(PackageInstaller.EXTRA_STATUS);
        Integer sessionId = extras.containsKey(PackageInstaller.EXTRA_SESSION_ID)
                ? extras.getInt(PackageInstaller.EXTRA_SESSION_ID) : null;
        String token = intent.getStringExtra("same_process_token");
        String pkg = targetPackageOf(intent);
        boolean terminal = status != PackageInstaller.STATUS_PENDING_USER_ACTION;

        boolean allowed = terminal
                ? SAME_PROCESS_TOKENS.consumeMultiStage(token, PACKAGEINSTALLER_CALLBACK, pkg, sessionId)
                : SAME_PROCESS_TOKENS.validateMultiStage(token, PACKAGEINSTALLER_CALLBACK, pkg, sessionId);
        if (!allowed) {
            return;
        }

        switch (status) {
            case PackageInstaller.STATUS_PENDING_USER_ACTION:
                Intent confirm = (Intent) extras.get(Intent.EXTRA_INTENT);
                if (confirm != null) {
                    startActivity(confirm);
                }
                break;
            case PackageInstaller.STATUS_SUCCESS:
                appInstallFinished(Activity.RESULT_OK);
                break;
            default:
                appInstallFinished(Activity.RESULT_CANCELED);
                break;
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);

        if (requestCode == REQUEST_INSTALL_PACKAGE) {
            appInstallFinished(resultCode);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        if (requestCode == REQUEST_PERMISSION_EXTERNAL_STORAGE) {
            if (grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                doStartFileShuttle();
            } else {
                finish();
            }
        } else if (requestCode == REQUEST_PERMISSION_POST_NOTIFICATIONS) {
            // Regardless of the result, continue initialization
            // This is fine because most functionalities will work anyway; it will just be a bit buggy
            // and unreliable.
            init();
        } else {
            super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        }
    }

    private void actionFinalizeProvision() {
        if (mIsProfileOwner) {
            // Only notify the main profile on pre-Oreo
            // After Oreo, since we use the activity-based finalization flow,
            // the setup wizard will wait until we finish finalization before returning
            // (Note: the actual finalization is done by common code in onCreate)
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
                // This is the action used by DeviceAdminReceiver to finalize the setup
                // The work has been finished in onCreate(), now we just have to
                // inform the main profile about this
                Intent intent = new Intent(FINALIZE_PROVISION);
                // We don't need signature for this intent
                Utility.transferIntentToProfileUnsigned(this, intent);
                startActivity(intent);
            }
            finish();
        } else {
            // Set the flag telling MainActivity that we have now finished provisioning
            LocalStorageManager.getInstance()
                    .setBoolean(LocalStorageManager.PREF_HAS_SETUP, true);
            LocalStorageManager.getInstance()
                    .setBoolean(LocalStorageManager.PREF_IS_SETTING_UP, false);
            Intent intent = new Intent(SetupWizardActivity.ACTION_PROFILE_PROVISIONED);
            intent.setComponent(new ComponentName(this, SetupWizardActivity.class));
            startActivity(intent);
            Toast.makeText(this, getString(R.string.provision_finished), Toast.LENGTH_LONG).show();
            finish();
        }
    }

    private void actionStartService() {
        // This needs to be foreground because this activity won't be able to hold
        // the ServiceConnection to it.
        ((ShelterApplication) getApplication()).bindShelterService(new ServiceConnection() {
            @Override
            public void onServiceConnected(ComponentName name, IBinder service) {
                Intent data = new Intent();
                Bundle bundle = new Bundle();
                bundle.putBinder("service", service);
                data.putExtra("extra", bundle);
                setResult(RESULT_OK, data);
                finish();
            }

            @Override
            public void onServiceDisconnected(ComponentName name) {
                // dummy
            }
        }, true);
    }

    private void actionInstallPackage() {
        if (!checkInstallAllowed()) {
            return;
        }
        Uri uri = null;
        if (getIntent().hasExtra("package")) {
            uri = Uri.fromParts("package", getIntent().getStringExtra("package"), null);
        }
        StrictMode.VmPolicy policy = StrictMode.getVmPolicy();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O || getIntent().hasExtra("direct_install_apk")) {
            if (getIntent().hasExtra("apk")) {
                // I really have no idea about why the "package:" uri do not work
                // after Android O, anyway we fall back to using the apk path...
                // Since I have plan to support pre-O in later versions, I keep this
                // branch in case that we reduce minSDK in the future.
                uri = Uri.fromFile(new File(getIntent().getStringExtra("apk")));
            } else if (getIntent().hasExtra("direct_install_apk")) {
                // Directly install an APK inside the profile
                // The APK will be an Uri from our own FileProviderProxy
                // which points to an opened Fd in another profile.
                // We must close the Fd when we finish.
                uri = getIntent().getParcelableExtra("direct_install_apk");
            }

            // A permissive VmPolicy must be set to work around
            // the limitation on cross-application Uri
            StrictMode.setVmPolicy(new StrictMode.VmPolicy.Builder().build());
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                // For Q, since we use the more "manual" method of installation,
                // we have to also pass the split APKs ("Configuration APKs" as Google calls it)
                // Although these are available since API 26, we don't need to
                // take care of them for versions before Q since we don't actually
                // install the APKs before Q.
                actionInstallPackageQ(uri, getIntent().getStringArrayExtra("split_apks"));
            } catch (IOException e) {
                throw new RuntimeException(e);
            }
        } else {
            Intent intent = new Intent(Intent.ACTION_INSTALL_PACKAGE, uri);
            intent.putExtra(Intent.EXTRA_INSTALLER_PACKAGE_NAME, getPackageName());
            intent.putExtra(Intent.EXTRA_NOT_UNKNOWN_SOURCE, true);
            intent.putExtra(Intent.EXTRA_RETURN_RESULT, true);
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivityForResult(intent, REQUEST_INSTALL_PACKAGE);
        }

        // Restore the VmPolicy anyway
        StrictMode.setVmPolicy(policy);
    }

    // Quarantine (Zero-Bridge) blocks user-app installs by policy, and without
    // the unknown-sources grant the confirmation could never succeed. Return a
    // clear result (and the per-app settings screen when grantable) instead of
    // leaving the caller hanging on "Installing...".
    private boolean checkInstallAllowed() {
        UserManager userManager = getSystemService(UserManager.class);
        if (userManager.hasUserRestriction(UserManager.DISALLOW_INSTALL_UNKNOWN_SOURCES)) {
            Toast.makeText(this, R.string.ph_clone_blocked_quarantine, Toast.LENGTH_LONG).show();
            appInstallFinished(Activity.RESULT_CANCELED);
            return false;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            if (!getPackageManager().canRequestPackageInstalls()) {
                Toast.makeText(this, R.string.ph_clone_allow_unknown, Toast.LENGTH_LONG).show();
                Intent allow = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:" + getPackageName()));
                allow.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(allow);
                appInstallFinished(Activity.RESULT_CANCELED);
                return false;
            }
        } else if (Settings.Secure.getInt(getContentResolver(),
                Settings.Secure.INSTALL_NON_MARKET_APPS, 0) == 0) {
            Toast.makeText(this, R.string.ph_clone_allow_unknown, Toast.LENGTH_LONG).show();
            appInstallFinished(Activity.RESULT_CANCELED);
            return false;
        }
        return true;
    }

    // On Android Q, ACTION_INSTALL_PACKAGE has been deprecated.
    // We have to switch to using PackageInstaller for the job, which isn't quite
    // as elegant because now we really need to read the entire apk and write to it
    // Keep this case only for Q for now.
    private void actionInstallPackageQ(Uri uri, String[] split_apks) throws IOException {
        PackageInstaller pi = getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams params = new PackageInstaller.SessionParams(
                PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        int sessionId = pi.createSession(params);

        // Show the progress dialog first
        pi.registerSessionCallback(new InstallationProgressListener(this, pi, sessionId));

        PackageInstaller.Session session = pi.openSession(sessionId);
        doInstallPackageQ(uri, split_apks, session, () -> {
            // We have finished piping the streams, show the progress as 10%
            session.setStagingProgress(0.1f);

            // Commit the session. MUTABLE is required: PackageInstaller fills in
            // the status extras. A per-session request code keeps concurrent
            // installs from sharing one PendingIntent.
            Intent intent = new Intent(this, DummyActivity.class);
            intent.setAction(PACKAGEINSTALLER_CALLBACK);
            registerInstallerCallback(intent, sessionId);
            PendingIntent pendingIntent = PendingIntent.getActivity(this, sessionId,
                    intent, PendingIntent.FLAG_MUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
            session.commit(pendingIntent.getIntentSender());
        });
    }

    // The background part of the installation process on Q (reading APKs etc)
    // that must be executed on another thread
    // Put them in background to avoid stalling the UI thread
    private void doInstallPackageQ(Uri baseUri, String[] split_apks, PackageInstaller.Session session, Runnable callback) {
        ArrayList<Uri> uris = new ArrayList<>();
        uris.add(baseUri);
        if (split_apks != null && split_apks.length > 0) {
            for (String apk : split_apks) {
                uris.add(Uri.fromFile(new File(apk)));
            }
        }

        new Thread(() -> {
            for (Uri uri : uris) {
                try (InputStream is = getContentResolver().openInputStream(uri);
                     OutputStream os = session.openWrite(UUID.randomUUID().toString(), 0, is.available())
                ) {
                    Utility.pipe(is, os);
                    session.fsync(os);
                } catch (IOException e) {

                }
            }

            runOnUiThread(callback);
        }).start();
    }

    private void actionUninstallPackage() {
        // Always use the system confirmation flow. PackageInstaller.uninstall()
        // only works for the installer of record, but users install apps from
        // F-Droid/Play inside the profile; ACTION_UNINSTALL_PACKAGE works for
        // any package with REQUEST_DELETE_PACKAGES and lets the system delete.
        Uri uri = Uri.fromParts("package", getIntent().getStringExtra("package"), null);
        Intent intent = new Intent(Intent.ACTION_UNINSTALL_PACKAGE, uri);
        intent.putExtra(Intent.EXTRA_RETURN_RESULT, true);
        startActivityForResult(intent, REQUEST_INSTALL_PACKAGE);
    }

    private void appInstallFinished(int resultCode) {
        // Clear the fd anyway since we have finished installation.
        // Because we might have been installing an APK opened from
        // the other profile. We don't know, but just clean it.
        FileProviderProxy.clearForwardProxy();

        // Send the result code back to the caller. The callback binder lives in
        // the original INSTALL/UNINSTALL intent; if the activity was recreated
        // and it is gone, still finish so nothing is left hanging.
        Bundle callbackExtra = getIntent().getBundleExtra("callback");
        if (callbackExtra != null) {
            IAppInstallCallback callback = IAppInstallCallback.Stub
                    .asInterface(callbackExtra.getBinder("callback"));
            try {
                callback.callback(resultCode);
            } catch (RemoteException e) {
                // do nothing
            }
        }

        finish();
    }

    private void actionUnfreezeAndLaunch() {
        // Unfreeze and launch an app
        // (actually this also works if the app is not frozen at all)
        // For now we only support apps in Work profile,
        // so we just check if we are profile owner here
        if (!mIsProfileOwner) {
            // Forward it to work profile
            Intent intent = new Intent(UNFREEZE_AND_LAUNCH);
            String packageName = getIntent().getStringExtra("packageName");
            intent.putExtra("packageName", packageName);
            intent.putExtra("shouldFreeze",
                    SettingsManager.getInstance().getAutoFreezeServiceEnabled() &&
                            !PolicyHardeningManager.isVpnExcluded(this, packageName) &&
                            LocalStorageManager.getInstance()
                                .stringListContains(LocalStorageManager.PREF_AUTO_FREEZE_LIST_WORK_PROFILE, packageName));
            if (getIntent().hasExtra("linkedPackages")) {
                // Multiple apps should be unfrozen here
                String[] packages = getIntent().getStringExtra("linkedPackages").split(",");
                boolean[] packagesShouldFreeze = new boolean[packages.length];

                for (int i = 0; i < packages.length; i++) {
                    // Apps in linkedPackages may also need to be auto-frozen
                    // thus, we loop through them and fetch the settings
                    packagesShouldFreeze[i] = SettingsManager.getInstance().getAutoFreezeServiceEnabled() &&
                            !PolicyHardeningManager.isVpnExcluded(this, packages[i]) &&
                            LocalStorageManager.getInstance()
                                    .stringListContains(LocalStorageManager.PREF_AUTO_FREEZE_LIST_WORK_PROFILE, packages[i]);
                }
                intent.putExtra("linkedPackages", packages);
                intent.putExtra("linkedPackagesShouldFreeze", packagesShouldFreeze);
            }
            // Sign AFTER all extras are present so the receiver's HMAC covers them.
            Utility.transferIntentToProfile(this, intent);
            startActivity(intent);
            finish();
            return;
        }

        // If we have multiple linked apps to unfreeze before launching the main one
        if (getIntent().hasExtra("linkedPackages")) {
            String[] packages = getIntent().getStringArrayExtra("linkedPackages");
            boolean[] packagesShouldFreeze = getIntent().getBooleanArrayExtra("linkedPackagesShouldFreeze");

            for (int i = 0; i < packages.length; i++) {
                // Unfreeze everything
                mPolicyManager.setApplicationHidden(
                        new ComponentName(this, ShelterDeviceAdminReceiver.class),
                        packages[i], false);
                // Register freeze service
                if (packagesShouldFreeze[i]) {
                    registerAppToFreeze(packages[i]);
                }
            }
        }

        // Here is the main package to launch
        String packageName = getIntent().getStringExtra("packageName");

        // Unfreeze the app first
        mPolicyManager.setApplicationHidden(
                new ComponentName(this, ShelterDeviceAdminReceiver.class),
                packageName, false);

        // Query the start intent
        Intent launchIntent = getPackageManager().getLaunchIntentForPackage(packageName);

        if (launchIntent != null) {
            if (getIntent().getBooleanExtra("shouldFreeze", false)) {
                registerAppToFreeze(packageName);
            }
            startActivity(launchIntent);
        } else {
            // Acknowledge the user that the application cannot be launched
            Toast.makeText(this, getString(R.string.launch_app_fail, packageName), Toast.LENGTH_SHORT).show();
        }

        finish();
    }

    private void registerAppToFreeze(String packageName) {
        FreezeService.registerAppToFreeze(this, packageName);
        startService(new Intent(this, FreezeService.class));
    }

    private void actionPublicFreezeAll() {
        // For now we only support freezing apps in work profile
        // so forward this to DummyActivity in work profile
        // after loading the full list to freeze
        if (!mIsProfileOwner) {
            Intent intent = new Intent(FREEZE_ALL_IN_LIST);
            String[] list = LocalStorageManager.getInstance()
                    .getStringList(LocalStorageManager.PREF_AUTO_FREEZE_LIST_WORK_PROFILE);
            intent.putExtra("list", list);
            // Sign AFTER extras are present so the receiver's HMAC covers them.
            Utility.transferIntentToProfile(this, intent);
            startActivity(intent);
            finish();
        } else {
            // Already inside the work profile: freeze the auto-freeze list directly
            String[] list = LocalStorageManager.getInstance()
                    .getStringList(LocalStorageManager.PREF_AUTO_FREEZE_LIST_WORK_PROFILE);
            ComponentName admin = new ComponentName(this, ShelterDeviceAdminReceiver.class);
            for (String pkg : list) {
                if (pkg != null && !pkg.isEmpty()) {
                    mPolicyManager.setApplicationHidden(admin, pkg, true);
                }
            }
            stopService(new Intent(this, FreezeService.class));
            Toast.makeText(this, R.string.freeze_all_success, Toast.LENGTH_SHORT).show();
            finish();
        }
    }

    private void actionFreezeAllInList() {
        if (mIsProfileOwner) {
            String[] list = getIntent().getStringArrayExtra("list");
            if (list != null) {
                for (String pkg : list) {
                    if (pkg == null || pkg.isEmpty()) continue;
                    mPolicyManager.setApplicationHidden(
                            new ComponentName(this, ShelterDeviceAdminReceiver.class),
                            pkg, true);
                }
            }
            stopService(new Intent(this, FreezeService.class)); // Stop the auto-freeze service
            Toast.makeText(this, R.string.freeze_all_success, Toast.LENGTH_SHORT).show();
            finish();
        } else {
            finish();
        }
    }

    private void actionFreezeAll() {
        if (!mIsProfileOwner) {
            finish();
            return;
        }
        // Duress (DECOY_AND_FREEZE) arrives with a signed duress_decoy_mode extra
        // and the authoritative whitelist from the personal profile; normal panic
        // freezes everything hideable. The synced local copy is the fallback.
        boolean duress = getIntent().getBooleanExtra("duress_decoy_mode", false);
        Set<String> whitelist = new HashSet<>();
        String[] extraList = getIntent().getStringArrayExtra("decoy_visible_list");
        if (extraList != null) {
            for (String pkg : extraList) {
                if (pkg != null && !pkg.isEmpty()) whitelist.add(pkg);
            }
        } else {
            for (String pkg : LocalStorageManager.getInstance()
                    .getStringList(LocalStorageManager.PREF_DECOY_VISIBLE_LIST)) {
                if (pkg != null && !pkg.isEmpty()) whitelist.add(pkg);
            }
        }

        ComponentName admin = new ComponentName(this, ShelterDeviceAdminReceiver.class);
        List<android.content.pm.ApplicationInfo> apps = getPackageManager()
                .getInstalledApplications(PackageManager.MATCH_DISABLED_COMPONENTS);
        List<FreezeCandidate> candidates = new ArrayList<>();
        Set<String> vpnExcluded = new HashSet<>();
        for (android.content.pm.ApplicationInfo app : apps) {
            candidates.add(new FreezeCandidate(app.packageName,
                    (app.flags & android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0));
            if (PolicyHardeningManager.isVpnExcluded(this, app.packageName)) {
                vpnExcluded.add(app.packageName);
            }
        }
        dev.phantom.app.security.FreezePlan plan = FreezeSelection.select(
                candidates, duress, whitelist, vpnExcluded, getPackageName());
        for (String pkg : plan.getToHide()) {
            try {
                mPolicyManager.setApplicationHidden(admin, pkg, true);
            } catch (SecurityException ignored) {
                // Lost profile-owner status mid-loop; nothing more we can do
            }
        }
        // Decoy apps must stay visible in the work launcher under coercion,
        // even if they were frozen before the duress unlock.
        for (String pkg : plan.getToUnhide()) {
            try {
                mPolicyManager.setApplicationHidden(admin, pkg, false);
            } catch (SecurityException ignored) {
                // Not hideable / lost profile-owner status
            }
        }
        FreezeService.clearPendingApps(this);
        stopService(new Intent(this, FreezeService.class));
        Toast.makeText(this, R.string.freeze_all_success, Toast.LENGTH_SHORT).show();
        finish();
    }

    private void actionWipeProfile() {
        if (!mIsProfileOwner) {
            finish();
            return;
        }
        try {
            // Irreversible work-profile destruction; confirmation happened at
            // duress setup time or in the panic dialog. Never logged.
            mPolicyManager.wipeData(0);
        } catch (SecurityException ignored) {
            // Not profile owner anymore
        }
        finish();
    }

    private void actionStartFileShuttle() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            // This requires the permission WRITE_EXTERNAL_STORAGE
            if (checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED) {
                doStartFileShuttle();
            } else {
                requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE}, REQUEST_PERMISSION_EXTERNAL_STORAGE);
            }
        } else {
            // The all file access permission should have been granted when enabling File Shuttle
            // since Android R.
            if (Utility.checkAllFileAccessPermission() && Utility.checkSystemAlertPermission(this)) {
                doStartFileShuttle();
            } else {
                finish();
            }
        }
    }

    private void doStartFileShuttle() {
        ((ShelterApplication) getApplication()).bindFileShuttleService(new ServiceConnection() {
            @Override
            public void onServiceConnected(ComponentName name, IBinder service) {
                IFileShuttleService shuttle = IFileShuttleService.Stub.asInterface(service);
                IFileShuttleServiceCallback callback = IFileShuttleServiceCallback.Stub.asInterface(
                        getIntent().getBundleExtra("extra").getBinder("callback"));
                try {
                    callback.callback(shuttle);
                } catch (RemoteException e) {
                    // Do Nothing
                }

                finish();
            }

            @Override
            public void onServiceDisconnected(ComponentName name) {
                // Do Nothing
            }
        });
    }

    private void actionSynchronizePreference() {
        Intent intent = getIntent();
        if (intent.getBooleanExtra("policy_batch", false)) {
            // One signed intent carries the whole posture: the forwarder
            // cancels most launches of a rapid per-pref burst.
            Bundle extras = intent.getExtras();
            LocalStorageManager storage = LocalStorageManager.getInstance();
            for (String key : extras.keySet()) {
                if (key.startsWith("pols_")) {
                    storage.setString(key.substring(5), extras.getString(key));
                } else if (key.startsWith("pol_")) {
                    storage.setBoolean(key.substring(4), extras.getBoolean(key));
                }
            }
            SettingsManager.getInstance().applyAll();
            if (mIsProfileOwner) {
                Utility.enforceWorkProfilePolicies(this);
                Utility.enforceUserRestrictions(this);
                PolicyHardeningManager.applyAll(this);
            }
            finish();
            return;
        }
        String name = intent.getStringExtra("name");
        if (getIntent().hasExtra("boolean")) {
            LocalStorageManager.getInstance()
                    .setBoolean(name, getIntent().getBooleanExtra("boolean", false));
        } else if (getIntent().hasExtra("int")) {
            LocalStorageManager.getInstance()
                    .setInt(name, getIntent().getIntExtra("int", Integer.MIN_VALUE));
        } else if (getIntent().hasExtra("string")) {
            LocalStorageManager.getInstance()
                    .setString(name, getIntent().getStringExtra("string"));
        } else if (getIntent().getBooleanExtra("remove", false)) {
            LocalStorageManager.getInstance().remove(name);
        }
        SettingsManager.getInstance().applyAll();
        if (mIsProfileOwner) {
            // Refresh profile policies because
            // settings may have been changed
            Utility.enforceWorkProfilePolicies(this);
            PolicyHardeningManager.applyAll(this);
        }
        finish();
    }

    private void actionOpenWorkLockSettings() {
        Intent setLock = new Intent(DevicePolicyManager.ACTION_SET_NEW_PASSWORD);
        setLock.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            startActivity(setLock);
        } catch (Exception ignored) {
            // Device policy lock screen unavailable on this ROM
        }
        finish();
    }

    private void actionOpenWorkStorageSettings() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Intent storageIntent = new Intent(
                    android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                    Uri.parse("package:" + getPackageName()));
            storageIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            try {
                startActivity(storageIntent);
            } catch (Exception e) {
                Intent fallback = new Intent(
                        android.provider.Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION);
                fallback.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                try {
                    startActivity(fallback);
                } catch (Exception ignored) {
                }
            }
        }
        finish();
    }
}
