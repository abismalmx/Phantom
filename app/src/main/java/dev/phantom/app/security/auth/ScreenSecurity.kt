package dev.phantom.app.security.auth

import android.app.Activity
import android.view.WindowManager
import dev.phantom.app.security.SecureStorageManager

// Anti-screenshot / anti-recents-preview for every sensitive screen.
object ScreenSecurity {
    @JvmStatic
    fun apply(activity: Activity) {
        if (SecureStorageManager.getBoolean(SecureStorageManager.KEY_FLAG_SECURE, true)) {
            activity.window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }
}
