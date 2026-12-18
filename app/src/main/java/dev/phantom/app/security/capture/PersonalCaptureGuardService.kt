package dev.phantom.app.security.capture

import android.accessibilityservice.AccessibilityService
import android.content.SharedPreferences
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import dev.phantom.app.util.LocalStorageManager

// Personal-profile capture guard. While the guard preference is on, it keeps
// an invisible, non-interactive accessibility overlay flagged FLAG_SECURE so
// screen captures of the display are suppressed without root or device-owner
// provisioning. The accessibility service itself stays enabled; the QS tile
// and the Features tab only toggle this preference.
class PersonalCaptureGuardService : AccessibilityService() {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == LocalStorageManager.PREF_PERSONAL_CAPTURE_GUARD) {
            mainHandler.post { syncOverlay() }
        }
    }
    private var overlay: View? = null
    private var listening = false

    override fun onServiceConnected() {
        super.onServiceConnected()
        if (!listening) {
            LocalStorageManager.getInstance()
                .registerOnSharedPreferenceChangeListener(prefListener)
            listening = true
        }
        syncOverlay()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        unregisterPrefListener()
        hideOverlay()
        super.onDestroy()
    }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        unregisterPrefListener()
        hideOverlay()
        return super.onUnbind(intent)
    }

    private fun unregisterPrefListener() {
        if (!listening) return
        LocalStorageManager.getInstance()
            .unregisterOnSharedPreferenceChangeListener(prefListener)
        listening = false
    }

    private fun isGuardEnabled(): Boolean =
        LocalStorageManager.getInstance()
            .getBoolean(LocalStorageManager.PREF_PERSONAL_CAPTURE_GUARD, true)

    private fun syncOverlay() {
        if (isGuardEnabled()) showOverlay() else hideOverlay()
    }

    private fun showOverlay() {
        if (overlay != null) return
        val windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        val view = View(this).apply {
            setBackgroundColor(Color.argb(1, 0, 0, 0))
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_SECURE or
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        )
        try {
            windowManager.addView(view, params)
            overlay = view
        } catch (e: RuntimeException) {
            overlay = null
        }
    }

    private fun hideOverlay() {
        val view = overlay ?: return
        try {
            (getSystemService(WINDOW_SERVICE) as WindowManager).removeView(view)
        } catch (e: RuntimeException) {
            // The window may already be detached.
        }
        overlay = null
    }
}