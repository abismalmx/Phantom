package dev.phantom.app.security.privacy

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

// Pure JVM tests: no Android, no Shizuku. The gateway and store are fakes, so the
// snapshot/rollback, package exclusion and pendingResync state machine are
// exercised exactly as the blueprint requires.
class AppOpsPrivacyShieldTest {

    private class FakeGateway : AppOpsGateway {
        data class SetCall(val pkg: String, val userId: Int, val op: String, val mode: Int)

        val prevModes = HashMap<String, Int>()
        val sets = mutableListOf<SetCall>()
        var defaultMode = 0

        override suspend fun getOp(packageName: String, userId: Int, op: String): Int =
            prevModes["$packageName|$op"] ?: defaultMode

        override suspend fun setOp(packageName: String, userId: Int, op: String, mode: Int): Boolean {
            sets.add(SetCall(packageName, userId, op, mode))
            return true
        }
    }

    private class FakeStore : ShieldStore {
        var snapshot = HashMap<String, Int>()
        var enabled = false
        var pending = false

        override fun readSnapshot(): Map<String, Int> = HashMap(snapshot)
        override fun writeSnapshot(snapshot: Map<String, Int>) { this.snapshot = HashMap(snapshot) }
        override fun clearSnapshot() { snapshot.clear() }
        override fun isShieldEnabled(): Boolean = enabled
        override fun setShieldEnabled(enabled: Boolean) { this.enabled = enabled }
        override fun isPendingResync(): Boolean = pending
        override fun setPendingResync(pending: Boolean) { this.pending = pending }
    }

    private val userApp = ShieldTarget("com.user.app", false)

    @Test
    fun enableReturnsShizukuRequiredWhenUnbound() = runBlocking {
        val gateway = FakeGateway()
        val store = FakeStore()
        val shield = AppOpsPrivacyShield(gateway, store) { false }

        val result = shield.enable(10, listOf(userApp))

        assertEquals(AppOpsPrivacyShield.Result.ShizukuRequired, result)
        assertFalse(store.enabled)
        assertTrue(gateway.sets.isEmpty())
        assertTrue(store.snapshot.isEmpty())
    }

    @Test
    fun enableSnapshotsPreviousModesAndAlwaysUsesIgnored() = runBlocking {
        val gateway = FakeGateway()
        val store = FakeStore()
        gateway.prevModes["com.user.app|android:fine_location"] = 0
        gateway.prevModes["com.user.app|android:coarse_location"] = 3
        val shield = AppOpsPrivacyShield(gateway, store) { true }

        val result = shield.enable(10, listOf(userApp))

        assertEquals(AppOpsPrivacyShield.Result.Success, result)
        assertTrue(store.enabled)
        assertFalse(store.pending)
        assertEquals(AppOpsPrivacyShield.SHIELD_OPS.size, gateway.sets.size)
        assertTrue(gateway.sets.all { it.mode == AppOpsPrivacyShield.MODE_IGNORED })
        assertTrue(gateway.sets.all { it.pkg == "com.user.app" && it.userId == 10 })
        assertEquals(AppOpsPrivacyShield.SHIELD_OPS.size, store.snapshot.size)
        assertEquals(0, store.snapshot["com.user.app|android:fine_location"])
        assertEquals(3, store.snapshot["com.user.app|android:coarse_location"])
    }

    @Test
    fun disableRestoresExactPreviousModesAndClearsSnapshot() = runBlocking {
        val gateway = FakeGateway()
        val store = FakeStore()
        gateway.prevModes["com.user.app|android:fine_location"] = 2
        gateway.prevModes["com.user.app|android:read_clipboard"] = 3
        val shield = AppOpsPrivacyShield(gateway, store) { true }
        shield.enable(10, listOf(userApp))
        gateway.sets.clear()

        val result = shield.disable(10)

        assertEquals(AppOpsPrivacyShield.Result.Success, result)
        assertFalse(store.enabled)
        assertFalse(store.pending)
        assertTrue(store.snapshot.isEmpty())
        assertEquals(AppOpsPrivacyShield.SHIELD_OPS.size, gateway.sets.size)
        val byOp = gateway.sets.associateBy { it.op }
        assertEquals(2, byOp["android:fine_location"]!!.mode)
        assertEquals(3, byOp["android:read_clipboard"]!!.mode)
        assertEquals(0, byOp["android:coarse_location"]!!.mode)
        assertTrue(gateway.sets.all { it.pkg == "com.user.app" && it.userId == 10 })
    }

    @Test
    fun disableBlockedWhenUnboundKeepsSnapshotIntact() = runBlocking {
        val gateway = FakeGateway()
        val store = FakeStore()
        var bound = true
        val shield = AppOpsPrivacyShield(gateway, store) { bound }
        shield.enable(10, listOf(userApp))
        bound = false
        gateway.sets.clear()

        val result = shield.disable(10)

        assertEquals(AppOpsPrivacyShield.Result.ShizukuRequired, result)
        assertTrue(store.enabled)
        assertEquals(AppOpsPrivacyShield.SHIELD_OPS.size, store.snapshot.size)
        assertTrue(gateway.sets.isEmpty())
    }

    @Test
    fun excludesSelfPackageAndPureSystemApps() = runBlocking {
        val gateway = FakeGateway()
        val store = FakeStore()
        val shield = AppOpsPrivacyShield(gateway, store) { true }

        shield.enable(
            10,
            listOf(
                ShieldTarget("dev.phantom.app", false),
                ShieldTarget("com.android.system", true),
                userApp
            )
        )

        assertEquals(AppOpsPrivacyShield.SHIELD_OPS.size, gateway.sets.size)
        assertTrue(gateway.sets.all { it.pkg == "com.user.app" })
        assertEquals(1, shield.protectedPackageCount())
    }

    @Test
    fun updatedSystemAppIsTreatedAsUserApp() = runBlocking {
        val gateway = FakeGateway()
        val store = FakeStore()
        val shield = AppOpsPrivacyShield(gateway, store) { true }

        // isSystem=false models FLAG_SYSTEM | FLAG_UPDATED_SYSTEM_APP (e.g. an
        // updated webview): the caller already resolved it as a user app.
        shield.enable(10, listOf(ShieldTarget("com.google.android.webview", false)))

        assertEquals(AppOpsPrivacyShield.SHIELD_OPS.size, gateway.sets.size)
        assertTrue(gateway.sets.all { it.pkg == "com.google.android.webview" })
    }

    @Test
    fun applyMarksPendingWhenUnboundThenResyncsOnReconnect() = runBlocking {
        val gateway = FakeGateway()
        val store = FakeStore()
        var bound = true
        val shield = AppOpsPrivacyShield(gateway, store) { bound }
        shield.enable(10, listOf(userApp))

        bound = false
        gateway.sets.clear()
        val applyResult = shield.applyToPackageIfEnabled(10, ShieldTarget("com.new.app", false))
        assertEquals(AppOpsPrivacyShield.Result.ShizukuRequired, applyResult)
        assertTrue(store.pending)
        assertTrue(gateway.sets.isEmpty())

        bound = true
        val resyncResult = shield.resyncIfPending(
            10,
            listOf(userApp, ShieldTarget("com.new.app", false))
        )
        assertEquals(AppOpsPrivacyShield.Result.Success, resyncResult)
        assertFalse(store.pending)
        assertTrue(gateway.sets.any { it.pkg == "com.new.app" })
        assertEquals(2, shield.protectedPackageCount())
    }

    @Test
    fun unsupportedOpIsNotSnapshottedButStillAttemptedAndNotRestored() = runBlocking {
        val gateway = FakeGateway()
        val store = FakeStore()
        gateway.prevModes["com.user.app|android:read_device_identifiers"] = -1
        val shield = AppOpsPrivacyShield(gateway, store) { true }

        shield.enable(10, listOf(userApp))

        assertFalse(store.snapshot.containsKey("com.user.app|android:read_device_identifiers"))
        assertEquals(AppOpsPrivacyShield.SHIELD_OPS.size - 1, store.snapshot.size)
        assertTrue(gateway.sets.any { it.op == "android:read_device_identifiers" && it.mode == 1 })

        gateway.sets.clear()
        shield.disable(10)
        assertEquals(AppOpsPrivacyShield.SHIELD_OPS.size - 1, gateway.sets.size)
        assertFalse(gateway.sets.any { it.op == "android:read_device_identifiers" })
    }

    @Test
    fun applySkipsAlreadyFullyCoveredPackage() = runBlocking {
        val gateway = FakeGateway()
        val store = FakeStore()
        val shield = AppOpsPrivacyShield(gateway, store) { true }
        shield.enable(10, listOf(userApp))
        gateway.sets.clear()

        val result = shield.applyToPackageIfEnabled(10, userApp)

        assertEquals(AppOpsPrivacyShield.Result.Success, result)
        assertTrue(gateway.sets.isEmpty())
    }

    @Test
    fun applyIsNoopWhenShieldDisabled() = runBlocking {
        val gateway = FakeGateway()
        val store = FakeStore()
        val shield = AppOpsPrivacyShield(gateway, store) { true }

        val result = shield.applyToPackageIfEnabled(10, userApp)

        assertEquals(AppOpsPrivacyShield.Result.Success, result)
        assertTrue(gateway.sets.isEmpty())
        assertFalse(store.pending)
    }

    @Test
    fun resyncIsNoopWhenNotPending() = runBlocking {
        val gateway = FakeGateway()
        val store = FakeStore()
        val shield = AppOpsPrivacyShield(gateway, store) { true }
        shield.enable(10, listOf(userApp))
        gateway.sets.clear()

        val result = shield.resyncIfPending(10, listOf(userApp))

        assertEquals(AppOpsPrivacyShield.Result.Success, result)
        assertTrue(gateway.sets.isEmpty())
    }

    @Test
    fun enableIsIdempotentAndPreservesOriginalSnapshot() = runBlocking {
        val gateway = FakeGateway()
        val store = FakeStore()
        gateway.prevModes["com.user.app|android:fine_location"] = 0
        val shield = AppOpsPrivacyShield(gateway, store) { true }
        shield.enable(10, listOf(userApp))
        // Simulate the system reporting IGNORED on a second pass; the original
        // snapshot must not be overwritten with the shield's own value.
        gateway.prevModes["com.user.app|android:fine_location"] = 1

        shield.enable(10, listOf(userApp))

        assertEquals(0, store.snapshot["com.user.app|android:fine_location"])
    }
}
