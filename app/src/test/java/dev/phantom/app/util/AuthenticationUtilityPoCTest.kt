package dev.phantom.app.util

import android.app.Application
import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import dev.phantom.app.security.SecureStorageManager
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

// PoC + effectiveness battery for the cross-profile intent authentication.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class AuthenticationUtilityPoCTest {
    private val action = "dev.phantom.app.action.UNFREEZE_AND_LAUNCH"

    @Before
    fun setup() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val prefs = ctx.getSharedPreferences("poc", Context.MODE_PRIVATE)
        prefs.edit().putString(SecureStorageManager.KEY_AUTH, "a".repeat(64)).apply()
        val f = SecureStorageManager::class.java.getDeclaredField("prefs")
        f.isAccessible = true
        f.set(null, prefs)
    }

    // F15: primitive-array extras are NOT covered by the HMAC. Mutating a
    // security-relevant boolean[] after signing must invalidate the signature.
    @Test
    fun booleanArrayExtraIsAuthenticated() {
        val intent = Intent(action)
        intent.putExtra("packageName", "com.example")
        intent.putExtra("linkedPackagesShouldFreeze", booleanArrayOf(true))
        AuthenticationUtility.signIntent(intent)
        intent.putExtra("linkedPackagesShouldFreeze", booleanArrayOf(false))
        assertFalse("mutated boolean[] must break the signature", AuthenticationUtility.checkIntent(intent))
    }

    // F14 principle: signing BEFORE adding extras yields a mismatch (fail-closed).
    @Test
    fun extrasAddedAfterSigningAreRejected() {
        val intent = Intent(action)
        AuthenticationUtility.signIntent(intent)
        intent.putExtra("packageName", "com.example")
        assertFalse(AuthenticationUtility.checkIntent(intent))
    }

    // Effectiveness: correctly signed intent (extras present before signing) verifies.
    @Test
    fun properlySignedIntentVerifies() {
        val intent = Intent(action)
        intent.putExtra("packageName", "com.example")
        AuthenticationUtility.signIntent(intent)
        assertTrue(AuthenticationUtility.checkIntent(intent))
    }

    // Effectiveness: tampering a signed string extra is rejected.
    @Test
    fun tamperedStringExtraRejected() {
        val intent = Intent(action)
        intent.putExtra("packageName", "com.example")
        AuthenticationUtility.signIntent(intent)
        intent.putExtra("packageName", "com.evil")
        assertFalse(AuthenticationUtility.checkIntent(intent))
    }

    // Effectiveness: replay of the same signed intent is rejected (nonce).
    @Test
    fun replayRejected() {
        val intent = Intent(action)
        intent.putExtra("packageName", "com.example")
        AuthenticationUtility.signIntent(intent)
        assertTrue(AuthenticationUtility.checkIntent(intent))
        assertFalse("replay must be rejected", AuthenticationUtility.checkIntent(intent))
    }
}
