package dev.phantom.app.util

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

// Regression: toggling the work-profile capture block off and back on while
// the profile is paused must not leave a false "pending" marker.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class CapturePendingStateTest {
    private lateinit var ctx: Context

    @Before
    fun setup() {
        ctx = ApplicationProvider.getApplicationContext()
        ctx.getSharedPreferences("prefs", Context.MODE_PRIVATE).edit().clear().commit()
        LocalStorageManager.initialize(ctx)
    }

    @Test
    fun roundTripToBaseClearsCapturePending() {
        val storage = LocalStorageManager.getInstance()
        storage.updateCapturePending(true, false)
        assertTrue(storage.getBoolean(LocalStorageManager.PREF_CAPTURE_SYNC_PENDING, false))
        assertTrue(storage.getBoolean(LocalStorageManager.PREF_CAPTURE_PENDING_BASE, false))

        storage.updateCapturePending(false, true)
        assertFalse(storage.getBoolean(LocalStorageManager.PREF_CAPTURE_SYNC_PENDING, true))
        assertFalse(storage.contains(LocalStorageManager.PREF_CAPTURE_PENDING_BASE))
    }

    @Test
    fun changeAwayFromBaseStaysPending() {
        val storage = LocalStorageManager.getInstance()
        storage.updateCapturePending(true, false)
        storage.updateCapturePending(false, false)
        assertTrue(storage.getBoolean(LocalStorageManager.PREF_CAPTURE_SYNC_PENDING, false))

        storage.updateCapturePending(false, true)
        assertFalse(storage.getBoolean(LocalStorageManager.PREF_CAPTURE_SYNC_PENDING, true))
    }

    @Test
    fun stalePendingWithoutBaseAdoptsPreviousAsBase() {
        val storage = LocalStorageManager.getInstance()
        storage.setBoolean(LocalStorageManager.PREF_CAPTURE_SYNC_PENDING, true)

        storage.updateCapturePending(true, false)
        assertTrue(storage.getBoolean(LocalStorageManager.PREF_CAPTURE_PENDING_BASE, false))

        storage.updateCapturePending(false, true)
        assertFalse(storage.getBoolean(LocalStorageManager.PREF_CAPTURE_SYNC_PENDING, true))
        assertFalse(storage.contains(LocalStorageManager.PREF_CAPTURE_PENDING_BASE))
    }
}