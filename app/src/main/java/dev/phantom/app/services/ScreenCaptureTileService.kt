package dev.phantom.app.services

import android.app.PendingIntent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.widget.Toast
import dev.phantom.app.R
import dev.phantom.app.security.policy.PolicyFlags
import dev.phantom.app.security.policy.PolicyHardeningManager
import dev.phantom.app.util.LocalStorageManager
import dev.phantom.app.util.Utility

// Quick Settings toggle for the work-profile screen-capture block.
// In the personal profile this reuses the same preference sync intent as the
// vault toggle; the profile owner applies it through DevicePolicyManager.
class ScreenCaptureTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        refreshTile()
    }

    override fun onClick() {
        super.onClick()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            // Never let a locked device downgrade the posture.
            unlockAndRun { toggle() }
        } else {
            toggle()
        }
    }

    private fun isBlocked(): Boolean =
        PolicyHardeningManager.currentFlags(this).screenCaptureDisabled

    private fun toggle() {
        val previous = isBlocked()
        val target = !previous
        if (Utility.isProfileOwner(this)) {
            if (!PolicyHardeningManager.setBooleanPref(
                    this, PolicyFlags.PREF_BLOCK_SCREEN_CAPTURE, target
                )
            ) {
                restore(previous)
            }
            refreshTile()
            return
        }

        val storage = LocalStorageManager.getInstance()
        // Save the requested state even while the profile is paused: nothing can
        // be applied then, so it is queued and pushed when the profile resumes.
        storage.setBoolean(PolicyFlags.PREF_BLOCK_SCREEN_CAPTURE, target)
        if (Utility.isWorkProfileQuiesced(this)) {
            storage.updateCapturePending(previous, target)
            Toast.makeText(this, R.string.ph_tile_capture_paused, Toast.LENGTH_SHORT).show()
            refreshTile()
            return
        }

        if (!pushSyncIntent(target)) {
            restore(previous)
        } else {
            storage.clearCapturePending()
        }
        refreshTile()
    }

    private fun pushSyncIntent(value: Boolean): Boolean {
        val intent = PolicyHardeningManager.createPreferenceSyncIntent(
            this, PolicyFlags.PREF_BLOCK_SCREEN_CAPTURE, value
        ) ?: return false
        return try {
            // A plain startActivity() from a tile is a background launch and is
            // silently blocked; SystemUI must launch the cross-profile intent.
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
            true
        } catch (e: RuntimeException) {
            false
        }
    }

    private fun restore(previous: Boolean) {
        val storage = LocalStorageManager.getInstance()
        storage.setBoolean(PolicyFlags.PREF_BLOCK_SCREEN_CAPTURE, previous)
        storage.clearCapturePending()
        Toast.makeText(this, R.string.ph_tile_capture_unavailable, Toast.LENGTH_SHORT).show()
    }

    private fun refreshTile() {
        val tile = qsTile ?: return
        val blocked = isBlocked()
        tile.state = if (blocked) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = getString(R.string.ph_tile_capture_label)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val pending = LocalStorageManager.getInstance()
                .getBoolean(LocalStorageManager.PREF_CAPTURE_SYNC_PENDING, false)
            tile.subtitle = getString(
                if (pending) R.string.ph_tile_capture_pending else R.string.ph_tile_capture_subtitle
            )
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            tile.stateDescription = getString(
                if (blocked) R.string.ph_state_blocked else R.string.ph_state_leaking
            )
        }
        tile.updateTile()
    }
}