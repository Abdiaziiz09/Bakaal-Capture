package com.example.overlay_screen_recording

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Handler
import android.os.Looper
import android.util.DisplayMetrics
import android.view.WindowManager
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Manages MediaProjection-based live screen frame capture for AI Answers.
 */
class ScreenCaptureManager(
    private val context: Context,
    private val onProjectionStopped: () -> Unit
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var isLiveSessionActive: Boolean = false

    private val screenWidth: Int
    private val screenHeight: Int
    private val screenDensity: Int

    init {
        val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val metrics = DisplayMetrics()
        @Suppress("DEPRECATION")
        windowManager.defaultDisplay.getRealMetrics(metrics)
        screenWidth = metrics.widthPixels
        screenHeight = metrics.heightPixels
        screenDensity = metrics.densityDpi
    }

    fun initProjection(resultCode: Int, data: Intent): Boolean {
        val manager = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        val projection = manager.getMediaProjection(resultCode, data) ?: return false
        projection.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() {
                mainHandler.post {
                    mediaProjection = null
                    cleanupCaptureResources()
                    onProjectionStopped()
                }
            }
        }, mainHandler)
        mediaProjection = projection
        return true
    }

    fun hasProjection(): Boolean = mediaProjection != null

    fun startLiveCaptureSession(): Boolean {
        val projection = mediaProjection ?: return false
        if (isLiveSessionActive && virtualDisplay != null && imageReader != null) {
            return true
        }
        cleanupCaptureResources()
        return try {
            val reader = ImageReader.newInstance(
                screenWidth,
                screenHeight,
                PixelFormat.RGBA_8888,
                2
            )
            imageReader = reader
            virtualDisplay = projection.createVirtualDisplay(
                "OverlayLiveCapture",
                screenWidth,
                screenHeight,
                screenDensity,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                reader.surface,
                null,
                mainHandler
            )
            isLiveSessionActive = true
            true
        } catch (_: Exception) {
            cleanupCaptureResources()
            false
        }
    }

    fun stopLiveCaptureSession() {
        isLiveSessionActive = false
        cleanupCaptureResources()
    }

    fun flushLiveFrames() {
        try {
            imageReader?.acquireLatestImage()?.close()
        } catch (_: Exception) {
        }
    }

    fun grabLiveFrame(onComplete: (Bitmap?, String?) -> Unit) {
        if (!isLiveSessionActive && !startLiveCaptureSession()) {
            onComplete(null, "MediaProjection is not active")
            return
        }
        val reader = imageReader
        if (reader == null) {
            onComplete(null, "ImageReader is not active")
            return
        }

        val immediate = try {
            reader.acquireLatestImage()
        } catch (_: Exception) {
            null
        }

        if (immediate != null) {
            decodeImageToBitmap(immediate, onComplete)
            return
        }

        val captured = AtomicBoolean(false)
        reader.setOnImageAvailableListener({ r ->
            if (!captured.compareAndSet(false, true)) return@setOnImageAvailableListener
            r.setOnImageAvailableListener(null, null)
            val img = try {
                r.acquireLatestImage()
            } catch (_: Exception) {
                null
            }
            if (img != null) {
                decodeImageToBitmap(img, onComplete)
            } else {
                mainHandler.post { onComplete(null, "No image frame captured") }
            }
        }, mainHandler)
    }

    private fun decodeImageToBitmap(
        image: Image,
        onComplete: (Bitmap?, String?) -> Unit
    ) {
        try {
            val plane = image.planes[0]
            val buffer = plane.buffer
            val pixelStride = plane.pixelStride
            val rowStride = plane.rowStride
            val rowPadding = rowStride - pixelStride * screenWidth

            val rawBitmap = Bitmap.createBitmap(
                screenWidth + rowPadding / pixelStride,
                screenHeight,
                Bitmap.Config.ARGB_8888
            )
            rawBitmap.copyPixelsFromBuffer(buffer)
            val cropped = Bitmap.createBitmap(rawBitmap, 0, 0, screenWidth, screenHeight)
            if (rawBitmap != cropped) rawBitmap.recycle()

            mainHandler.post { onComplete(cropped, null) }
        } catch (e: Exception) {
            mainHandler.post { onComplete(null, e.message) }
        } finally {
            image.close()
        }
    }

    fun releaseProjection() {
        cleanupCaptureResources()
        try {
            mediaProjection?.stop()
        } catch (_: Exception) {
        }
        mediaProjection = null
    }

    private fun cleanupCaptureResources() {
        isLiveSessionActive = false
        virtualDisplay?.release()
        virtualDisplay = null
        imageReader?.close()
        imageReader = null
    }
}
