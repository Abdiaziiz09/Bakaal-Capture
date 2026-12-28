package com.example.overlay_screen_recording

import android.os.Handler
import android.os.Looper
import io.flutter.plugin.common.EventChannel

/**
 * Shared state bus between OverlayService, ScreenCaptureManager, and Flutter MainActivity.
 */
object OverlayStateBus {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var eventSink: EventChannel.EventSink? = null

    @Volatile
    var isOverlayRunning: Boolean = false
        private set

    @Volatile
    var isRecording: Boolean = false
        private set

    @Volatile
    var recordingSeconds: Int = 0
        private set

    // User-configurable settings passed from Flutter
    // audioMode: "none" | "mic" | "media" | "media_mic"
    @Volatile
    var audioMode: String = "media"

    @Volatile
    var iconSizeDp: Int = 56

    @Volatile
    var iconAlpha: Float = 0.9f

    @Volatile
    var videoQuality: String = "1080p"

    @Volatile
    var aiProvider: String = "local" // "local" | "gemini"

    @Volatile
    var localModelPath: String = ""

    @Volatile
    var localModelName: String = ""

    @Volatile
    var geminiApiKey: String = ""

    @Volatile
    var answerMode: String = "concise"

    fun attachEventSink(sink: EventChannel.EventSink?) {
        eventSink = sink
        emitState()
    }

    fun updateOverlayRunning(running: Boolean) {
        isOverlayRunning = running
        if (!running) {
            isRecording = false
            recordingSeconds = 0
        }
        emitState()
    }

    fun updateRecording(recording: Boolean, seconds: Int = 0) {
        isRecording = recording
        recordingSeconds = seconds
        emitState()
    }

    fun notifyCaptureSaved(type: String, uri: String, displayName: String) {
        mainHandler.post {
            eventSink?.success(
                mapOf(
                    "event" to "capture_saved",
                    "type" to type,
                    "uri" to uri,
                    "name" to displayName,
                    "isOverlayRunning" to isOverlayRunning,
                    "isRecording" to isRecording,
                    "recordingSeconds" to recordingSeconds
                )
            )
        }
    }

    fun notifyError(message: String) {
        mainHandler.post {
            eventSink?.success(
                mapOf(
                    "event" to "error",
                    "message" to message,
                    "isOverlayRunning" to isOverlayRunning,
                    "isRecording" to isRecording,
                    "recordingSeconds" to recordingSeconds
                )
            )
        }
    }

    fun currentStateMap(): Map<String, Any> = mapOf(
        "event" to "state",
        "isOverlayRunning" to isOverlayRunning,
        "isRecording" to isRecording,
        "recordingSeconds" to recordingSeconds
    )

    private fun emitState() {
        val payload = currentStateMap()
        mainHandler.post {
            eventSink?.success(payload)
        }
    }
}
