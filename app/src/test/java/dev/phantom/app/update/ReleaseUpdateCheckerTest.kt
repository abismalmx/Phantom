package dev.phantom.app.update

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleaseUpdateCheckerTest {
    @Test fun comparesStableVersionsNumerically() {
        assertTrue(ReleaseUpdateChecker.isNewer("1.0.8", "1.0.7"))
        assertTrue(ReleaseUpdateChecker.isNewer("1.0.9", "1.0.7"))
        assertTrue(ReleaseUpdateChecker.isNewer("v1.0.10", "1.0.7"))
        assertTrue(ReleaseUpdateChecker.isNewer("2.0", "1.99.99"))
        assertTrue(ReleaseUpdateChecker.isNewer("1.0.7.1", "1.0.7"))
        assertFalse(ReleaseUpdateChecker.isNewer("v1.0.7", "1.0.7.0"))
        assertFalse(ReleaseUpdateChecker.isNewer("1.0.6", "1.0.7"))
        assertFalse(ReleaseUpdateChecker.isNewer("1.0.8-rc1", "1.0.7"))
        assertFalse(ReleaseUpdateChecker.isNewer("release-2", "1.0.7"))
        assertFalse(ReleaseUpdateChecker.isNewer("2.0", "unknown"))
        assertTrue(ReleaseUpdateChecker.isNewer("999999999999999999999", "2"))
    }
}
