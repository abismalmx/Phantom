package dev.phantom.app.security.auth

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.phantom.app.security.SecureStorageManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

// Regression PoC for F07: failed master-PIN attempts must trigger an exponential
// cooldown so a 4-digit PIN cannot be brute-forced unlimitedly. The duress PIN
// must remain usable during cooldown (panic under coercion).
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class PinAttemptThrottlePoCTest {
    private lateinit var ctx: Context

    @Before
    fun setup() {
        ctx = ApplicationProvider.getApplicationContext()
        val prefs = ctx.getSharedPreferences("poc", Context.MODE_PRIVATE)
        prefs.edit().clear().apply()
        val f = SecureStorageManager::class.java.getDeclaredField("prefs")
        f.isAccessible = true
        f.set(null, prefs)
        PhantomVaultAuth.lock()
        assertTrue(PhantomVaultAuth.setupMasterPin("1234"))
    }

    @Test
    fun cooldownPolicyIsExponential() {
        assertEquals(0L, PinAttemptThrottle.cooldownMs(4))
        assertEquals(30_000L, PinAttemptThrottle.cooldownMs(5))
        assertEquals(60_000L, PinAttemptThrottle.cooldownMs(6))
        assertTrue(PinAttemptThrottle.cooldownMs(20) >= PinAttemptThrottle.cooldownMs(15))
    }

    @Test
    fun masterUnlockBlockedDuringCooldown() {
        repeat(5) { PhantomVaultAuth.unlockWithPin(ctx, "0000") }
        // 5 failures -> 30s cooldown; the correct PIN must NOT unlock now.
        val state = PhantomVaultAuth.unlockWithPin(ctx, "1234")
        assertNotEquals(VaultLockState.UNLOCKED_REAL, state)
    }

    @Test
    fun successfulUnlockResetsAttempts() {
        repeat(3) { PhantomVaultAuth.unlockWithPin(ctx, "0000") }
        assertEquals(VaultLockState.UNLOCKED_REAL, PhantomVaultAuth.unlockWithPin(ctx, "1234"))
        PhantomVaultAuth.lock()
        repeat(3) { PhantomVaultAuth.unlockWithPin(ctx, "0000") }
        // counter reset: still below the 5-attempt threshold, correct PIN works
        assertEquals(VaultLockState.UNLOCKED_REAL, PhantomVaultAuth.unlockWithPin(ctx, "1234"))
    }
}
