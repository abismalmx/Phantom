package dev.phantom.app.security.permissions

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

// Pure JVM tests: no Android. A fake prefs backing keeps the store logic
// (permanent grants, expirations, baseline, exclusions) fully testable.
class TempPermissionStoreTest {

    private class FakePrefs : TempPermsPrefs {
        val bools = HashMap<String, Boolean>()
        val ints = HashMap<String, Int>()
        val sets = HashMap<String, Set<String>>()

        override fun getBoolean(key: String, def: Boolean): Boolean = bools[key] ?: def
        override fun putBoolean(key: String, value: Boolean) { bools[key] = value }
        override fun getInt(key: String, def: Int): Int = ints[key] ?: def
        override fun putInt(key: String, value: Int) { ints[key] = value }
        override fun getStringSet(key: String): Set<String> = sets[key] ?: emptySet()
        override fun putStringSet(key: String, value: Set<String>) { sets[key] = HashSet(value) }
    }

    private val pkg = "com.user.app"
    private val perm = "android.permission.CAMERA"

    @Test
    fun defaultsAreDisabledAndFifteenMinutes() {
        val store = TempPermissionStore(FakePrefs())
        assertFalse(store.isEnabled)
        assertEquals(15, store.durationMinutes)
        assertTrue(store.permanentGrants().isEmpty())
        assertTrue(store.pendingExpirations().isEmpty())
        assertTrue(store.knownGranted().isEmpty())
    }

    @Test
    fun configPersistsAcrossStoreInstances() {
        val prefs = FakePrefs()
        TempPermissionStore(prefs).apply {
            isEnabled = true
            durationMinutes = 30
        }
        val reopened = TempPermissionStore(prefs)
        assertTrue(reopened.isEnabled)
        assertEquals(30, reopened.durationMinutes)
    }

    @Test
    fun nonPositiveDurationIsCoercedToOne() {
        val store = TempPermissionStore(FakePrefs())
        store.durationMinutes = 0
        assertEquals(1, store.durationMinutes)
        store.durationMinutes = -5
        assertEquals(1, store.durationMinutes)
    }

    @Test
    fun markPermanentCancelsPendingExpiration() {
        val store = TempPermissionStore(FakePrefs())
        store.scheduleExpiration(pkg, perm, 1_000L)
        assertTrue(store.pendingExpirations().containsKey(TempPermissionStore.key(pkg, perm)))

        store.markPermanent(pkg, perm)

        assertTrue(store.isPermanent(pkg, perm))
        assertFalse(store.pendingExpirations().containsKey(TempPermissionStore.key(pkg, perm)))
        assertTrue(store.dueExpirations(5_000L).isEmpty())
    }

    @Test
    fun unmarkPermanentRemovesFromPermanentSet() {
        val store = TempPermissionStore(FakePrefs())
        store.markPermanent(pkg, perm)
        store.unmarkPermanent(pkg, perm)
        assertFalse(store.isPermanent(pkg, perm))
        assertTrue(store.permanentGrants().isEmpty())
    }

    @Test
    fun dueExpirationsReturnsOnlyExpiredEntries() {
        val store = TempPermissionStore(FakePrefs())
        store.scheduleExpiration(pkg, perm, 1_000L)
        store.scheduleExpiration(pkg, "android.permission.RECORD_AUDIO", 5_000L)

        val due = store.dueExpirations(3_000L)

        assertEquals(listOf(pkg to perm), due)
    }

    @Test
    fun removeExpirationDeletesOnlyThatEntry() {
        val store = TempPermissionStore(FakePrefs())
        store.scheduleExpiration(pkg, perm, 1_000L)
        store.scheduleExpiration(pkg, "android.permission.RECORD_AUDIO", 2_000L)

        store.removeExpiration(pkg, perm)

        assertFalse(store.pendingExpirations().containsKey(TempPermissionStore.key(pkg, perm)))
        assertTrue(store.pendingExpirations().containsKey(TempPermissionStore.key(pkg, "android.permission.RECORD_AUDIO")))
    }

    @Test
    fun expirationsPersistAcrossStoreInstances() {
        val prefs = FakePrefs()
        TempPermissionStore(prefs).scheduleExpiration(pkg, perm, 12_345L)
        val reopened = TempPermissionStore(prefs)
        assertEquals(12_345L, reopened.pendingExpirations()[TempPermissionStore.key(pkg, perm)])
    }

    @Test
    fun clearPendingExpirationsEmptiesMap() {
        val store = TempPermissionStore(FakePrefs())
        store.scheduleExpiration(pkg, perm, 1_000L)
        store.clearPendingExpirations()
        assertTrue(store.pendingExpirations().isEmpty())
    }

    @Test
    fun excludesSelfAndPureSystemButNotUpdatedSystemOrUserApps() {
        val store = TempPermissionStore(FakePrefs())
        assertTrue(store.isExcluded("dev.phantom.app", false))
        assertTrue(store.isExcluded("com.android.system", true))
        assertFalse(store.isExcluded("com.google.android.webview", false))
        assertFalse(store.isExcluded(pkg, false))
    }

    @Test
    fun baselineKnownGrantedIsStoredAndDeduplicated() {
        val store = TempPermissionStore(FakePrefs())
        store.setKnownGranted(setOf(TempPermissionStore.key(pkg, perm)))
        store.addKnownGranted(pkg, perm)
        store.addKnownGranted(pkg, "android.permission.RECORD_AUDIO")
        assertEquals(2, store.knownGranted().size)
        assertTrue(store.knownGranted().contains(TempPermissionStore.key(pkg, perm)))
    }

    @Test
    fun keyRoundTripAndInvalidKeyParsing() {
        val key = TempPermissionStore.key(pkg, perm)
        assertEquals(pkg to perm, TempPermissionStore.parseKey(key))
        assertEquals(null, TempPermissionStore.parseKey("no-separator"))
        assertEquals(null, TempPermissionStore.parseKey("|perm"))
        assertEquals(null, TempPermissionStore.parseKey("pkg|"))
    }

    @Test
    fun monitoredPermissionsCoverTheBlueprintSet() {
        val ops = TempPermissionStore.MONITORED_PERMISSIONS
        assertEquals(12, ops.size)
        assertTrue(ops.contains("android.permission.CAMERA"))
        assertTrue(ops.contains("android.permission.RECORD_AUDIO"))
        assertTrue(ops.contains("android.permission.ACCESS_FINE_LOCATION"))
        assertTrue(ops.contains("android.permission.READ_MEDIA_IMAGES"))
        assertTrue(ops.contains("android.permission.READ_EXTERNAL_STORAGE"))
        assertEquals(ops.size, ops.toSet().size)
    }
}
