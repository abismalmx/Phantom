package dev.phantom.app.security.auth

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InactivityLockCoreTest {
    @Test
    fun immediateTimeoutIsNotAnElapsedTimeout() {
        assertFalse(InactivityLockCore.shouldLock(0, 0L))
        assertFalse(InactivityLockCore.shouldLock(0, 999_999L))
    }

    @Test
    fun locksOnceTheTimeoutElapsed() {
        assertFalse(InactivityLockCore.shouldLock(30, 29_999L))
        assertTrue(InactivityLockCore.shouldLock(30, 30_000L))
        assertTrue(InactivityLockCore.shouldLock(30, 600_000L))
    }

    @Test
    fun unknownHistoryLocksFailClosed() {
        assertTrue(InactivityLockCore.shouldLock(30, -1L))
    }

    @Test
    fun elapsedClockKeepsCountingThroughSleep() {
        assertTrue(
            InactivityLockCore.inactiveForMs(900_000L, 100_000L, 5_000L, 4_000L) == 800_000L
        )
    }

    @Test
    fun rebootFallsBackToWallClock() {
        // elapsedRealtime went backwards: the device rebooted
        assertTrue(
            InactivityLockCore.inactiveForMs(1_000L, 900_000L, 50_000L, 10_000L) == 40_000L
        )
    }

    @Test
    fun missingHistoryIsUnknown() {
        assertTrue(InactivityLockCore.inactiveForMs(10_000L, 0L, 10_000L, 10_000L) == -1L)
        assertTrue(InactivityLockCore.inactiveForMs(1_000L, 900_000L, 5_000L, 0L) == -1L)
    }

    @Test
    fun deadlineIsLastActivityPlusTimeout() {
        assertTrue(InactivityLockCore.deadlineWallMs(30, 1_000L) == 31_000L)
    }
}
