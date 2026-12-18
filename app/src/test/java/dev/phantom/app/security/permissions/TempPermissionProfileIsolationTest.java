package dev.phantom.app.security.permissions;

import android.Manifest;
import android.app.Application;
import android.app.admin.DevicePolicyManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.os.UserManager;
import androidx.test.core.app.ApplicationProvider;
import dev.phantom.app.receivers.ShelterDeviceAdminReceiver;
import dev.phantom.app.security.policy.PolicyFlags;
import dev.phantom.app.util.LocalStorageManager;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, application = Application.class)
public class TempPermissionProfileIsolationTest {
    private Context context;
    private DevicePolicyManager dpm;
    private ComponentName admin;
    private static final String PKG = "example.recorder";
    private static final String MIC = Manifest.permission.RECORD_AUDIO;

    @Before public void setup() {
        context = ApplicationProvider.getApplicationContext();
        LocalStorageManager.initialize(context);
        dpm = context.getSystemService(DevicePolicyManager.class);
        admin = new ComponentName(context, ShelterDeviceAdminReceiver.class);
        shadowOf(dpm).setProfileOwner(admin);
        shadowOf(context.getSystemService(UserManager.class)).setManagedProfile(false);
        PackageInfo info = new PackageInfo();
        info.packageName = PKG;
        info.applicationInfo = new ApplicationInfo();
        info.applicationInfo.packageName = PKG;
        info.applicationInfo.targetSdkVersion = 34;
        info.applicationInfo.nonLocalizedLabel = "Recorder";
        info.requestedPermissions = new String[]{MIC};
        shadowOf(context.getPackageManager()).installPackage(info);
        assertTrue(dpm.setPermissionGrantState(admin, PKG, MIC,
                DevicePolicyManager.PERMISSION_GRANT_STATE_GRANTED));
    }

    private void assertPersonalGrantUnchanged() {
        assertEquals("Personal microphone permission must stay untouched",
                DevicePolicyManager.PERMISSION_GRANT_STATE_GRANTED,
                dpm.getPermissionGrantState(admin, PKG, MIC));
    }

    private TempPermissionStore due() {
        TempPermissionStore store = TempPermissionManager.INSTANCE.store(context);
        store.setEnabled(true);
        store.scheduleExpiration(PKG, MIC, System.currentTimeMillis() - 1000);
        return store;
    }

    @Test public void personalOwnerCannotRevokeMicrophoneNow() {
        TempPermissionManager.revokeNow(context, PKG, MIC);
        assertPersonalGrantUnchanged();
    }
    @Test public void personalOwnerCannotExpireMicrophone() {
        due();
        TempPermissionManager.revokeExpired(context);
        assertPersonalGrantUnchanged();
    }
    @Test public void personalOwnerCannotScanAndRevokeMicrophone() {
        due();
        TempPermissionManager.scanAndEnforce(context);
        assertPersonalGrantUnchanged();
    }
    @Test public void personalOwnerCannotEnableWorkPermissionMonitoring() {
        TempPermissionManager.configure(context, true, 15);
        assertFalse(TempPermissionManager.INSTANCE.store(context).isEnabled());
        assertPersonalGrantUnchanged();
    }
    @Test public void personalOwnerCannotChangeTemporaryGrantState() {
        TempPermissionManager.grantTemporarily(context, PKG, MIC, 15);
        assertPersonalGrantUnchanged();
        assertTrue(TempPermissionManager.INSTANCE.store(context).pendingExpirations().isEmpty());
    }
    @Test public void personalOwnerCannotChangePermanentGrantState() {
        TempPermissionManager.setPermanent(context, PKG, MIC, true);
        assertFalse(TempPermissionManager.INSTANCE.store(context).isPermanent(PKG, MIC));
        assertPersonalGrantUnchanged();
    }
    @Test public void managedProfileCanStillRevokeMicrophone() {
        shadowOf(context.getSystemService(UserManager.class)).setManagedProfile(true);
        TempPermissionManager.revokeNow(context, PKG, MIC);
        assertEquals(DevicePolicyManager.PERMISSION_GRANT_STATE_DEFAULT,
                dpm.getPermissionGrantState(admin, PKG, MIC));
    }
    @Test public void temporaryGrantCannotBypassWorkMicrophoneBlock() {
        shadowOf(context.getSystemService(UserManager.class)).setManagedProfile(true);
        LocalStorageManager.getInstance().setBoolean(PolicyFlags.PREF_BLOCK_MICROPHONE, true);
        dpm.setPermissionGrantState(admin, PKG, MIC, DevicePolicyManager.PERMISSION_GRANT_STATE_DENIED);
        TempPermissionManager.grantTemporarily(context, PKG, MIC, 15);
        assertEquals(DevicePolicyManager.PERMISSION_GRANT_STATE_DENIED,
                dpm.getPermissionGrantState(admin, PKG, MIC));
    }
    @Test public void expirationCannotRemoveWorkMicrophoneBlock() {
        shadowOf(context.getSystemService(UserManager.class)).setManagedProfile(true);
        LocalStorageManager.getInstance().setBoolean(PolicyFlags.PREF_BLOCK_MICROPHONE, true);
        dpm.setPermissionGrantState(admin, PKG, MIC, DevicePolicyManager.PERMISSION_GRANT_STATE_DENIED);
        due();
        TempPermissionManager.revokeExpired(context);
        assertEquals(DevicePolicyManager.PERMISSION_GRANT_STATE_DENIED,
                dpm.getPermissionGrantState(admin, PKG, MIC));
    }
}
