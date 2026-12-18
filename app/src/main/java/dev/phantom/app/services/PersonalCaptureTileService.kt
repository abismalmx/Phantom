package dev.phantom.app.services

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.view.accessibility.AccessibilityManager
import android.widget.Toast
import dev.phantom.app.R
import dev.phantom.app.security.capture.PersonalCaptureGuardService
import dev.phantom.app.util.LocalStorageManager

// Quick Settings toggle for the personal-profile capture guard. It only flips
// the guard preference; the already-enabled accessibility service adds or
// removes the secure overlay without touching the work profile.
class PersonalCaptureTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        refreshTile()
    }

    override fun onClick() {
        super.onClick()
        if (!isAccessibilityServiceEnabled(this)) {
            openAccessibilitySettings()
            return
        }
        val storage = LocalStorageManager.getInstance()
        val current = storage.getBoolean(LocalStorageManager.PREF_PERSONAL_CAPTURE_GUARD, true)
        storage.setBoolean(LocalStorageManager.PREF_PERSONAL_CAPTURE_GUARD, !current)
        refreshTile()
    }

    private fun openAccessibilitySettings() {
        val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startActivityAndCollapse(
                    PendingIntent.getActivity(
                        this, 0, intent,
                        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                    )
                )
            } else {
                @Suppress("DEPRECATION")
                startActivityAndCollapse(intent)
            }
        } catch (e: RuntimeException) {
            Toast.makeText(this, R.string.ph_tile_personal_unavailable, Toast.LENGTH_SHORT).show()
        }
    }

    private fun refreshTile() {
        val tile = qsTile ?: return
        val serviceEnabled = isAccessibilityServiceEnabled(this)
        val guardOn = LocalStorageManager.getInstance()
            .getBoolean(LocalStorageManager.PREF_PERSONAL_CAPTURE_GUARD, true)
        tile.label = getString(R.string.ph_tile_personal_label)
        tile.state = when {
            !serviceEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> Tile.STATE_UNAVAILABLE
            serviceEnabled && guardOn -> Tile.STATE_ACTIVE
            else -> Tile.STATE_INACTIVE
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = getString(
                if (serviceEnabled) R.string.ph_tile_personal_subtitle
                else R.string.ph_tile_personal_unavailable
            )
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            tile.stateDescription = getString(
                if (guardOn) R.string.ph_personal_capture_on else R.string.ph_personal_capture_off
            )
        }
        tile.updateTile()
    }

    companion object {
        fun isAccessibilityServiceEnabled(context: Context): Boolean {
            val manager = context.getSystemService(AccessibilityManager::class.java) ?: return false
            val target = PersonalCaptureGuardService::class.java.name
            return manager.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
                .any { it.resolveInfo?.serviceInfo?.name == target }
        }
    }
}