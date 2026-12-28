package com.example.overlay_screen_recording

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.MediaScannerConnection
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.util.DisplayMetrics
import android.view.WindowManager
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Manages MediaProjection-based screenshot capture and MP4 screen recording
 * (with none, mic, media, or media+mic audio).
 */
class ScreenCaptureManager(
    private val context: Context,
    private val onRecordingInterrupted: () -> Unit
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var isLiveSessionActive: Boolean = false
    private var recorderEngine: MediaMuxerRecorder? = null
    private var recordingPfd: ParcelFileDescriptor? = null
    private var recordingUri: Uri? = null
    private var recordingFile: File? = null
    private var recordingName: String = ""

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
                    val wasRecording = recorderEngine != null
                    stopRecordingIfActive()
                    mediaProjection = null
                    cleanupScreenshotResources()
                    if (wasRecording) {
                        onRecordingInterrupted()
                    }
                }
            }
        }, mainHandler)
        mediaProjection = projection
        return true
    }

    fun hasProjection(): Boolean = mediaProjection != null

    fun takeScreenshot(onComplete: (Boolean, String?) -> Unit) {
        captureBitmap { bitmap, error ->
            if (bitmap == null) {
                onComplete(false, error ?: "No image frame captured")
                return@captureBitmap
            }
            try {
                val savedName = saveScreenshotBitmap(bitmap)
                bitmap.recycle()
                onComplete(savedName != null, savedName)
            } catch (e: Exception) {
                bitmap.recycle()
                onComplete(false, e.message)
            }
        }
    }

    fun startLiveCaptureSession(): Boolean {
        val projection = mediaProjection ?: return false
        if (isLiveSessionActive && virtualDisplay != null && imageReader != null) {
            return true
        }
        cleanupScreenshotResources()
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
            cleanupScreenshotResources()
            false
        }
    }

    fun stopLiveCaptureSession() {
        isLiveSessionActive = false
        cleanupScreenshotResources()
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

        // Try acquiring the latest frame immediately; if none queued yet, wait briefly for next frame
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
        image: android.media.Image,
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

    fun captureBitmap(onComplete: (Bitmap?, String?) -> Unit) {
        val projection = mediaProjection
        if (projection == null) {
            onComplete(null, "MediaProjection is not active")
            return
        }

        try {
            val reader = ImageReader.newInstance(
                screenWidth,
                screenHeight,
                PixelFormat.RGBA_8888,
                2
            )
            imageReader = reader

            val captured = AtomicBoolean(false)
            virtualDisplay = projection.createVirtualDisplay(
                "OverlayScreenshot",
                screenWidth,
                screenHeight,
                screenDensity,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                reader.surface,
                null,
                mainHandler
            )

            reader.setOnImageAvailableListener({ r ->
                if (!captured.compareAndSet(false, true)) return@setOnImageAvailableListener
                val image = r.acquireLatestImage()
                if (image != null) {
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

                        mainHandler.post {
                            cleanupScreenshotResources()
                            onComplete(cropped, null)
                        }
                    } catch (e: Exception) {
                        mainHandler.post {
                            cleanupScreenshotResources()
                            onComplete(null, e.message)
                        }
                    } finally {
                        image.close()
                    }
                } else {
                    mainHandler.post {
                        cleanupScreenshotResources()
                        onComplete(null, "No image frame captured")
                    }
                }
            }, mainHandler)
        } catch (e: Exception) {
            cleanupScreenshotResources()
            onComplete(null, e.message)
        }
    }

    fun startRecording(audioMode: String, quality: String): Boolean {
        val projection = mediaProjection ?: return false
        if (recorderEngine != null) return false

        val (recWidth, recHeight, bitrate) = computeVideoProfile(quality)
        val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        recordingName = "ScreenRec_$timestamp.mp4"

        return try {
            var outPath: String? = null
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Video.Media.DISPLAY_NAME, recordingName)
                    put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                    put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/OverlayCapture")
                    put(MediaStore.Video.Media.IS_PENDING, 1)
                }
                val uri = context.contentResolver.insert(
                    MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                    values
                ) ?: throw IllegalStateException("Could not create MediaStore URI")
                recordingUri = uri
                recordingPfd = context.contentResolver.openFileDescriptor(uri, "w")
                    ?: throw IllegalStateException("Could not open file descriptor")
            } else {
                @Suppress("DEPRECATION")
                val dir = File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES),
                    "OverlayCapture"
                )
                if (!dir.exists()) dir.mkdirs()
                val outFile = File(dir, recordingName)
                recordingFile = outFile
                outPath = outFile.absolutePath
            }

            val engine = MediaMuxerRecorder(
                width = recWidth,
                height = recHeight,
                densityDpi = screenDensity,
                bitrate = bitrate,
                audioMode = audioMode,
                projection = projection,
                outputFd = recordingPfd?.fileDescriptor,
                outputPath = outPath
            )
            if (!engine.start()) {
                cleanupRecordingOutput(deletePending = true)
                return false
            }
            recorderEngine = engine
            true
        } catch (e: Exception) {
            OverlayStateBus.notifyError("Recording failed: ${e.message}")
            cleanupRecordingOutput(deletePending = true)
            false
        }
    }

    fun stopRecordingIfActive(): String? {
        val engine = recorderEngine ?: return null
        val savedName = recordingName
        return try {
            engine.stop()
            finalizeRecordingOutput()
            OverlayStateBus.notifyCaptureSaved(
                type = "video",
                uri = recordingUri?.toString() ?: recordingFile?.absolutePath.orEmpty(),
                displayName = savedName
            )
            savedName
        } catch (e: Exception) {
            OverlayStateBus.notifyError("Failed to stop recording: ${e.message}")
            cleanupRecordingOutput(deletePending = true)
            null
        } finally {
            recorderEngine = null
        }
    }

    fun releaseProjection() {
        stopRecordingIfActive()
        cleanupScreenshotResources()
        try {
            mediaProjection?.stop()
        } catch (_: Exception) {
        }
        mediaProjection = null
    }

    private fun computeVideoProfile(quality: String): Triple<Int, Int, Int> {
        val targetShortEdge = if (quality == "720p") 720 else 1080
        val bitrate = if (quality == "720p") 4_000_000 else 8_000_000
        val shortEdge = minOf(screenWidth, screenHeight)
        val scale = if (shortEdge > targetShortEdge) targetShortEdge.toFloat() / shortEdge else 1f
        val w = ((screenWidth * scale).toInt() / 2) * 2
        val h = ((screenHeight * scale).toInt() / 2) * 2
        return Triple(maxOf(w, 2), maxOf(h, 2), bitrate)
    }

    private fun saveScreenshotBitmap(bitmap: Bitmap): String? {
        val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val fileName = "Screenshot_$timestamp.png"

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/OverlayCapture")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val uri = context.contentResolver.insert(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                values
            ) ?: return null

            context.contentResolver.openOutputStream(uri)?.use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            context.contentResolver.update(uri, values, null, null)
            OverlayStateBus.notifyCaptureSaved("image", uri.toString(), fileName)
            fileName
        } else {
            @Suppress("DEPRECATION")
            val dir = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),
                "OverlayCapture"
            )
            if (!dir.exists()) dir.mkdirs()
            val outFile = File(dir, fileName)
            FileOutputStream(outFile).use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            MediaScannerConnection.scanFile(context, arrayOf(outFile.absolutePath), arrayOf("image/png"), null)
            OverlayStateBus.notifyCaptureSaved("image", Uri.fromFile(outFile).toString(), fileName)
            fileName
        }
    }

    private fun finalizeRecordingOutput() {
        recordingPfd?.close()
        recordingPfd = null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            recordingUri?.let { uri ->
                val values = ContentValues().apply {
                    put(MediaStore.Video.Media.IS_PENDING, 0)
                }
                context.contentResolver.update(uri, values, null, null)
            }
        } else {
            recordingFile?.let { file ->
                MediaScannerConnection.scanFile(context, arrayOf(file.absolutePath), arrayOf("video/mp4"), null)
                recordingUri = Uri.fromFile(file)
            }
        }
        recordingUri = null
        recordingFile = null
    }

    private fun cleanupScreenshotResources() {
        isLiveSessionActive = false
        virtualDisplay?.release()
        virtualDisplay = null
        imageReader?.close()
        imageReader = null
    }

    private fun cleanupRecordingOutput(deletePending: Boolean) {
        try {
            recordingPfd?.close()
        } catch (_: Exception) {
        }
        recordingPfd = null
        if (deletePending && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            recordingUri?.let { uri ->
                try {
                    context.contentResolver.delete(uri, null, null)
                } catch (_: Exception) {
                }
            }
        }
        recordingUri = null
        recordingFile = null
    }
}
