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

    // User-configurable settings passed from Flutter
    @Volatile
    var iconSizeDp: Int = 56

    @Volatile
    var iconAlpha: Float = 0.9f

    @Volatile
    var geminiApiKey: String = ""

    @Volatile
    var answerMode: String = "concise"

    @Volatile
    var answerLanguage: String = "English"

    @Volatile
    var answerFontSizeSp: Float = 14f

    @Volatile
    var answerCardAlpha: Float = 0.94f

    fun attachEventSink(sink: EventChannel.EventSink?) {
        eventSink = sink
        emitState()
    }

    fun updateOverlayRunning(running: Boolean) {
        isOverlayRunning = running
        emitState()
    }

    fun notifyError(message: String) {
        mainHandler.post {
            eventSink?.success(
                mapOf(
                    "event" to "error",
                    "message" to message,
                    "isOverlayRunning" to isOverlayRunning
                )
            )
        }
    }

    fun currentStateMap(): Map<String, Any> = mapOf(
        "event" to "state",
        "isOverlayRunning" to isOverlayRunning
    )

    private fun emitState() {
        val payload = currentStateMap()
        mainHandler.post {
            eventSink?.success(payload)
        }
    }
}
