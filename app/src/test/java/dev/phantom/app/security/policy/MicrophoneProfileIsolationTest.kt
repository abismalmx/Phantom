package dev.phantom.app.security.policy

import android.Manifest
import android.app.Application
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.os.UserManager
import androidx.test.core.app.ApplicationProvider
import dev.phantom.app.receivers.ShelterDeviceAdminReceiver
import dev.phantom.app.util.LocalStorageManager
import dev.phantom.app.util.Utility
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class MicrophoneProfileIsolationTest {
    private lateinit var context: Context
    private lateinit var dpm: DevicePolicyManager
    private lateinit var admin: ComponentName
    private val pkg = "example.recorder"
    private val blocked = PolicyFlags.computeFlags(
        PolicyFlags.defaults() + (PolicyFlags.PREF_BLOCK_MICROPHONE to true), false, 34
    )

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        LocalStorageManager.initialize(context)
        dpm = context.getSystemService(DevicePolicyManager::class.java)
        admin = ComponentName(context, ShelterDeviceAdminReceiver::class.java)
        shadowOf(dpm).setProfileOwner(admin)
        shadowOf(context.packageManager).installPackage(PackageInfo().apply {
            packageName = pkg
            applicationInfo = ApplicationInfo().apply { packageName = pkg; targetSdkVersion = 34 }
            requestedPermissions = arrayOf(Manifest.permission.RECORD_AUDIO)
        })
    }

    @Test
    fun personalProfileCannotReceiveMicrophonePolicyEvenIfProfileOwner() {
        shadowOf(context.getSystemService(UserManager::class.java)).setManagedProfile(false)
        PolicyHardeningManager.applyMicrophonePolicy(context, dpm, admin, blocked)
        Utility.enforceUserRestrictions(context)
        assertEquals(DevicePolicyManager.PERMISSION_GRANT_STATE_DEFAULT,
            dpm.getPermissionGrantState(admin, pkg, Manifest.permission.RECORD_AUDIO))
        assertFalse(context.getSystemService(UserManager::class.java)
            .hasUserRestriction(UserManager.DISALLOW_UNMUTE_MICROPHONE))
    }

    @Test
    fun managedProfileDeniesAndRestoresAppPermissionWithoutMutingMicrophone() {
        shadowOf(context.getSystemService(UserManager::class.java)).setManagedProfile(true)
        // Simulate an upgrade from a version which applied the mute restriction.
        dpm.addUserRestriction(admin, UserManager.DISALLOW_UNMUTE_MICROPHONE)
        LocalStorageManager.getInstance().setBoolean(PolicyFlags.PREF_BLOCK_MICROPHONE, true)
        Utility.enforceUserRestrictions(context)
        PolicyHardeningManager.applyMicrophonePolicy(context, dpm, admin, blocked)
        assertFalse(context.getSystemService(UserManager::class.java)
            .hasUserRestriction(UserManager.DISALLOW_UNMUTE_MICROPHONE))
        assertEquals(DevicePolicyManager.PERMISSION_GRANT_STATE_DENIED,
            dpm.getPermissionGrantState(admin, pkg, Manifest.permission.RECORD_AUDIO))
        PolicyHardeningManager.applyMicrophonePolicy(context, dpm, admin,
            blocked.copy(microphoneDisabled = false))
        assertEquals(DevicePolicyManager.PERMISSION_GRANT_STATE_DEFAULT,
            dpm.getPermissionGrantState(admin, pkg, Manifest.permission.RECORD_AUDIO))
    }
}
