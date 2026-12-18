package dev.phantom.app.clone

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

// Pure JVM tests for the cloned-app update detector: version comparison
// (greater/equal/less), pair detection by package and state serialization.
class CloneUpdateCheckerTest {

    @Test
    fun newerOriginIsUpdateAvailable() {
        val info = CloneUpdateChecker.evaluate("com.app", 200L, 100L)
        assertEquals(CloneUpdateState.UPDATE_AVAILABLE, info.state)
        assertEquals(200L, info.originVersion)
        assertEquals(100L, info.workVersion)
    }

    @Test
    fun equalVersionsAreUpToDate() {
        assertEquals(CloneUpdateState.UP_TO_DATE, CloneUpdateChecker.evaluate("com.app", 100L, 100L).state)
    }

    @Test
    fun olderOriginIsUpToDate() {
        assertEquals(CloneUpdateState.UP_TO_DATE, CloneUpdateChecker.evaluate("com.app", 90L, 100L).state)
    }

    @Test
    fun missingOriginIsNoOrigin() {
        val info = CloneUpdateChecker.evaluate("com.app", null, 100L)
        assertEquals(CloneUpdateState.NO_ORIGIN, info.state)
        assertNull(info.originVersion)
    }

    @Test
    fun missingWorkCopyIsNoOrigin() {
        assertEquals(CloneUpdateState.NO_ORIGIN, CloneUpdateChecker.evaluate("com.app", 100L, null).state)
    }

    @Test
    fun evaluateAllDetectsPairsByPackage() {
        val origin = mapOf("a" to 2L, "b" to 1L, "c" to 5L)
        val work = mapOf("a" to 1L, "b" to 1L, "d" to 3L)

        val infos = CloneUpdateChecker.evaluateAll(origin, work)

        assertEquals(listOf("a", "b", "d"), infos.map { it.packageName })
        assertEquals(CloneUpdateState.UPDATE_AVAILABLE, infos[0].state)
        assertEquals(CloneUpdateState.UP_TO_DATE, infos[1].state)
        assertEquals(CloneUpdateState.NO_ORIGIN, infos[2].state)
    }

    @Test
    fun personalOnlyPackageIsNotAClonePair() {
        val infos = CloneUpdateChecker.evaluateAll(mapOf("solo" to 9L), emptyMap())
        assertEquals(emptyList<CloneUpdateInfo>(), infos)
    }

    @Test
    fun updatableFiltersOnlyUpdateAvailable() {
        val infos = listOf(
            CloneUpdateInfo("a", CloneUpdateState.UPDATE_AVAILABLE, 2L, 1L),
            CloneUpdateInfo("b", CloneUpdateState.UP_TO_DATE, 1L, 1L),
            CloneUpdateInfo("c", CloneUpdateState.NO_ORIGIN, null, 1L),
            CloneUpdateInfo("d", CloneUpdateState.FAILED, 2L, 1L, "err")
        )
        assertEquals(listOf("a"), CloneUpdateChecker.updatable(infos).map { it.packageName })
    }

    @Test
    fun failedStateCarriesErrorAndCopyPreservesVersions() {
        val base = CloneUpdateInfo("a", CloneUpdateState.UPDATE_AVAILABLE, 200L, 100L)
        val failed = base.copy(state = CloneUpdateState.FAILED, error = "boom")
        assertEquals(CloneUpdateState.FAILED, failed.state)
        assertEquals("boom", failed.error)
        assertEquals(200L, failed.originVersion)
        assertEquals(100L, failed.workVersion)
        assertEquals("a", failed.packageName)
    }

    @Test
    fun largeVersionCodesCompareAsLong() {
        val big = 5_000_000_000L
        assertEquals(CloneUpdateState.UPDATE_AVAILABLE, CloneUpdateChecker.evaluate("a", big, big - 1).state)
        assertEquals(CloneUpdateState.UP_TO_DATE, CloneUpdateChecker.evaluate("a", big - 1, big).state)
    }
}
