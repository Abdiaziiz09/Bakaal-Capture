package com.example.overlay_screen_recording

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import io.flutter.embedding.android.FlutterActivity
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.plugin.common.EventChannel
import io.flutter.plugin.common.MethodChannel

class MainActivity : FlutterActivity() {

    companion object {
        private const val CONTROL_CHANNEL = "com.example.overlay_screen_recording/control"
        private const val EVENTS_CHANNEL = "com.example.overlay_screen_recording/events"

        private const val REQ_MEDIA_PROJECTION = 2001
        private const val REQ_NOTIFICATION_PERM = 2002
        private const val PREFS_NAME = "bakaal_capture_prefs"
        private const val KEY_API_KEY = "gemini_api_key"
        private const val KEY_ANSWER_MODE = "answer_mode"
        private const val KEY_ANSWER_LANGUAGE = "answer_language"
        private const val KEY_ANSWER_FONT_SIZE = "answer_font_size"
        private const val KEY_ANSWER_CARD_ALPHA = "answer_card_alpha"
    }

    private var pendingStartResult: MethodChannel.Result? = null
    private var pendingPermissionResult: MethodChannel.Result? = null

    override fun configureFlutterEngine(flutterEngine: FlutterEngine) {
        super.configureFlutterEngine(flutterEngine)
        val prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
        OverlayStateBus.geminiApiKey = prefs.getString(KEY_API_KEY, "") ?: ""
        OverlayStateBus.answerMode = prefs.getString(KEY_ANSWER_MODE, "concise") ?: "concise"
        OverlayStateBus.answerLanguage = prefs.getString(KEY_ANSWER_LANGUAGE, "English") ?: "English"
        OverlayStateBus.answerFontSizeSp = prefs.getFloat(KEY_ANSWER_FONT_SIZE, 14f)
        OverlayStateBus.answerCardAlpha = prefs.getFloat(KEY_ANSWER_CARD_ALPHA, 0.94f)

        EventChannel(flutterEngine.dartExecutor.binaryMessenger, EVENTS_CHANNEL)
            .setStreamHandler(object : EventChannel.StreamHandler {
                override fun onListen(arguments: Any?, events: EventChannel.EventSink?) {
                    OverlayStateBus.attachEventSink(events)
                }

                override fun onCancel(arguments: Any?) {
                    OverlayStateBus.attachEventSink(null)
                }
            })

        MethodChannel(flutterEngine.dartExecutor.binaryMessenger, CONTROL_CHANNEL)
            .setMethodCallHandler { call, result ->
                when (call.method) {
                    "checkPermissions" -> {
                        result.success(getPermissionStatusMap())
                    }

                    "requestOverlayPermission" -> {
                        if (Settings.canDrawOverlays(this)) {
                            result.success(true)
                        } else {
                            val intent = Intent(
                                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                Uri.parse("package:$packageName")
                            )
                            startActivity(intent)
                            result.success(false)
                        }
                    }

                    "requestNotificationPermission" -> {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            if (hasPermission(Manifest.permission.POST_NOTIFICATIONS)) {
                                result.success(true)
                            } else {
                                pendingPermissionResult = result
                                ActivityCompat.requestPermissions(
                                    this,
                                    arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                                    REQ_NOTIFICATION_PERM
                                )
                            }
                        } else {
                            result.success(true)
                        }
                    }

                    "requestBatteryExemption" -> {
                        val pm = getSystemService(POWER_SERVICE) as PowerManager
                        if (pm.isIgnoringBatteryOptimizations(packageName)) {
                            result.success(true)
                        } else {
                            val intent = Intent(
                                Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                                Uri.parse("package:$packageName")
                            )
                            try {
                                startActivity(intent)
                            } catch (_: Exception) {
                            }
                            result.success(false)
                        }
                    }

                    "openUrl" -> {
                        val url = call.argument<String>("url")
                        if (!url.isNullOrBlank()) {
                            try {
                                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                                result.success(true)
                            } catch (_: Exception) {
                                result.success(false)
                            }
                        } else {
                            result.success(false)
                        }
                    }

                    "startOverlay" -> {
                        if (!Settings.canDrawOverlays(this)) {
                            result.error("NO_OVERLAY_PERMISSION", "Display over other apps permission not granted", null)
                            return@setMethodCallHandler
                        }

                        OverlayStateBus.iconSizeDp = call.argument<Int>("iconSizeDp") ?: 56
                        OverlayStateBus.iconAlpha = (call.argument<Double>("iconAlpha") ?: 0.9).toFloat()

                        if (OverlayStateBus.isOverlayRunning) {
                            result.success(true)
                            return@setMethodCallHandler
                        }

                        pendingStartResult = result
                        val projectionManager =
                            getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                        @Suppress("DEPRECATION")
                        startActivityForResult(
                            projectionManager.createScreenCaptureIntent(),
                            REQ_MEDIA_PROJECTION
                        )
                    }

                    "stopOverlay" -> {
                        val stopIntent = Intent(this, OverlayService::class.java).apply {
                            action = OverlayService.ACTION_STOP
                        }
                        startService(stopIntent)
                        result.success(true)
                    }

                    "getState" -> {
                        result.success(OverlayStateBus.currentStateMap())
                    }

                    "updateSettings" -> {
                        call.argument<Int>("iconSizeDp")?.let { OverlayStateBus.iconSizeDp = it }
                        call.argument<Double>("iconAlpha")?.let { OverlayStateBus.iconAlpha = it.toFloat() }
                        val prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit()
                        call.argument<Double>("answerFontSize")?.let {
                            OverlayStateBus.answerFontSizeSp = it.toFloat()
                            prefs.putFloat(KEY_ANSWER_FONT_SIZE, it.toFloat())
                        }
                        call.argument<Double>("answerCardAlpha")?.let {
                            OverlayStateBus.answerCardAlpha = it.toFloat()
                            prefs.putFloat(KEY_ANSWER_CARD_ALPHA, it.toFloat())
                        }
                        prefs.apply()
                        if (OverlayStateBus.isOverlayRunning) {
                            val updateIntent = Intent(this, OverlayService::class.java).apply {
                                action = OverlayService.ACTION_UPDATE_APPEARANCE
                            }
                            startService(updateIntent)
                        }
                        result.success(true)
                    }

                    "getAiSettings" -> {
                        val prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
                        result.success(
                            mapOf(
                                "apiKey" to (prefs.getString(KEY_API_KEY, "") ?: ""),
                                "answerMode" to (prefs.getString(KEY_ANSWER_MODE, "concise") ?: "concise"),
                                "answerLanguage" to (prefs.getString(KEY_ANSWER_LANGUAGE, "English") ?: "English"),
                                "answerFontSize" to prefs.getFloat(KEY_ANSWER_FONT_SIZE, 14f).toDouble(),
                                "answerCardAlpha" to prefs.getFloat(KEY_ANSWER_CARD_ALPHA, 0.94f).toDouble()
                            )
                        )
                    }

                    "updateAiSettings" -> {
                        val apiKey = call.argument<String>("apiKey") ?: ""
                        val answerMode = call.argument<String>("answerMode") ?: "concise"
                        val answerLanguage = call.argument<String>("answerLanguage") ?: "English"
                        OverlayStateBus.geminiApiKey = apiKey
                        OverlayStateBus.answerMode = answerMode
                        OverlayStateBus.answerLanguage = answerLanguage
                        getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit()
                            .putString(KEY_API_KEY, apiKey)
                            .putString(KEY_ANSWER_MODE, answerMode)
                            .putString(KEY_ANSWER_LANGUAGE, answerLanguage)
                            .apply()
                        result.success(true)
                    }

                    "testApiKey" -> {
                        val apiKey = call.argument<String>("apiKey") ?: ""
                        AnswerEngine.testApiKey(apiKey) { ok, msg ->
                            result.success(mapOf("ok" to ok, "message" to msg))
                        }
                    }

                    else -> result.notImplemented()
                }
            }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_MEDIA_PROJECTION) {
            val res = pendingStartResult
            pendingStartResult = null
            if (resultCode == Activity.RESULT_OK && data != null) {
                val serviceIntent = Intent(this, OverlayService::class.java).apply {
                    action = OverlayService.ACTION_START
                    putExtra(OverlayService.EXTRA_RESULT_CODE, resultCode)
                    putExtra(OverlayService.EXTRA_RESULT_DATA, data)
                }
                ContextCompat.startForegroundService(this, serviceIntent)
                res?.success(true)
            } else {
                res?.success(false)
            }
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_NOTIFICATION_PERM) {
            val granted = grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED
            pendingPermissionResult?.success(granted)
            pendingPermissionResult = null
        }
    }

    private fun getPermissionStatusMap(): Map<String, Boolean> {
        val notificationGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            hasPermission(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            true
        }
        val pm = getSystemService(POWER_SERVICE) as PowerManager
        return mapOf(
            "overlay" to Settings.canDrawOverlays(this),
            "notification" to notificationGranted,
            "batteryExempt" to pm.isIgnoringBatteryOptimizations(packageName)
        )
    }

    private fun hasPermission(permission: String): Boolean {
        return ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED
    }
}
