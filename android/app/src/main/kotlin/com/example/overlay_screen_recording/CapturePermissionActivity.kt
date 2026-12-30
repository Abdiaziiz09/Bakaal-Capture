package com.example.overlay_screen_recording

import android.app.Activity
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.os.Bundle
import androidx.core.content.ContextCompat

/**
 * Transparent activity used by OverlayService to re-request MediaProjection
 * when Android 14+ invalidates a single-use projection token.
 */
class CapturePermissionActivity : Activity() {

    companion object {
        const val EXTRA_PENDING_ACTION = "pending_action"
        private const val REQ_PROJECTION = 3001
    }

    private var pendingAction: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pendingAction = intent.getStringExtra(EXTRA_PENDING_ACTION)
        val manager = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        @Suppress("DEPRECATION")
        startActivityForResult(manager.createScreenCaptureIntent(), REQ_PROJECTION)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_PROJECTION) {
            if (resultCode == RESULT_OK && data != null) {
                val actionName = if (pendingAction == "start_only") {
                    OverlayService.ACTION_START
                } else {
                    OverlayService.ACTION_PROJECTION_REFRESHED
                }
                val serviceIntent = Intent(this, OverlayService::class.java).apply {
                    action = actionName
                    putExtra(OverlayService.EXTRA_RESULT_CODE, resultCode)
                    putExtra(OverlayService.EXTRA_RESULT_DATA, data)
                    putExtra(EXTRA_PENDING_ACTION, pendingAction)
                }
                ContextCompat.startForegroundService(this, serviceIntent)
            } else {
                OverlayStateBus.notifyError("Screen capture permission was cancelled")
            }
        }
        finish()
    }
}
