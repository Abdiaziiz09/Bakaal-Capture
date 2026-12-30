package com.example.overlay_screen_recording

import android.content.ComponentName
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

/**
 * Android Quick Settings Tile to start/stop the Bakaal Capture floating overlay from anywhere.
 */
class BakaalTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        syncTileState()
    }

    override fun onClick() {
        super.onClick()
        if (OverlayStateBus.isOverlayRunning) {
            val stopIntent = Intent(this, OverlayService::class.java).apply {
                action = OverlayService.ACTION_STOP
            }
            startService(stopIntent)
            updateTile(Tile.STATE_INACTIVE)
            return
        }

        if (!Settings.canDrawOverlays(this)) {
            val appIntent = Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            @Suppress("DEPRECATION")
            startActivityAndCollapse(appIntent)
            return
        }

        val permIntent = Intent(this, CapturePermissionActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            putExtra(CapturePermissionActivity.EXTRA_PENDING_ACTION, "start_only")
        }
        @Suppress("DEPRECATION")
        startActivityAndCollapse(permIntent)
    }

    private fun syncTileState() {
        val state = if (OverlayStateBus.isOverlayRunning) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        updateTile(state)
    }

    private fun updateTile(state: Int) {
        val tile = qsTile ?: return
        tile.state = state
        tile.label = "Bakaal Capture"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = if (state == Tile.STATE_ACTIVE) "Active" else "Tap to start"
        }
        tile.updateTile()
    }

    companion object {
        fun requestTileUpdate(context: android.content.Context) {
            try {
                requestListeningState(
                    context,
                    ComponentName(context, BakaalTileService::class.java)
                )
            } catch (_: Exception) {
            }
        }
    }
}
