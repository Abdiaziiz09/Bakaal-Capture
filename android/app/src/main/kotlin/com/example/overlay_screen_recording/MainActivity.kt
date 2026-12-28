package com.example.overlay_screen_recording

import android.Manifest
import android.app.Activity
import android.content.ContentUris
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.PowerManager
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.provider.Settings
import java.io.File
import java.io.FileOutputStream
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
        private const val REQ_AUDIO_PERM = 2003
        private const val REQ_PICK_MODEL_FILE = 2004
        private const val PREFS_NAME = "bakaal_capture_prefs"
        private const val KEY_AI_PROVIDER = "ai_provider"
        private const val KEY_LOCAL_MODEL_PATH = "local_model_path"
        private const val KEY_LOCAL_MODEL_NAME = "local_model_name"
        private const val KEY_API_KEY = "gemini_api_key"
        private const val KEY_ANSWER_MODE = "answer_mode"
    }

    private var pendingStartResult: MethodChannel.Result? = null
    private var pendingPermissionResult: MethodChannel.Result? = null
    private var pendingModelPickResult: MethodChannel.Result? = null

    override fun configureFlutterEngine(flutterEngine: FlutterEngine) {
        super.configureFlutterEngine(flutterEngine)
        val prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
        OverlayStateBus.aiProvider = prefs.getString(KEY_AI_PROVIDER, "local") ?: "local"
        OverlayStateBus.localModelPath = prefs.getString(KEY_LOCAL_MODEL_PATH, "") ?: ""
        OverlayStateBus.localModelName = prefs.getString(KEY_LOCAL_MODEL_NAME, "") ?: ""
        OverlayStateBus.geminiApiKey = prefs.getString(KEY_API_KEY, "") ?: ""
        OverlayStateBus.answerMode = prefs.getString(KEY_ANSWER_MODE, "concise") ?: "concise"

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

                    "requestAudioPermission" -> {
                        if (hasPermission(Manifest.permission.RECORD_AUDIO)) {
                            result.success(true)
                        } else {
                            pendingPermissionResult = result
                            ActivityCompat.requestPermissions(
                                this,
                                arrayOf(Manifest.permission.RECORD_AUDIO),
                                REQ_AUDIO_PERM
                            )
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

                    "openAppSettings" -> {
                        val intent = Intent(
                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.parse("package:$packageName")
                        )
                        try {
                            startActivity(intent)
                            result.success(true)
                        } catch (_: Exception) {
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

                    "updateSettings" -> {
                        call.argument<String>("audioMode")?.let { OverlayStateBus.audioMode = it }
                        call.argument<Int>("iconSizeDp")?.let { OverlayStateBus.iconSizeDp = it }
                        call.argument<Double>("iconAlpha")?.let { OverlayStateBus.iconAlpha = it.toFloat() }
                        call.argument<String>("videoQuality")?.let { OverlayStateBus.videoQuality = it }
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
                                "provider" to (prefs.getString(KEY_AI_PROVIDER, "local") ?: "local"),
                                "localModelPath" to (prefs.getString(KEY_LOCAL_MODEL_PATH, "") ?: ""),
                                "localModelName" to (prefs.getString(KEY_LOCAL_MODEL_NAME, "") ?: ""),
                                "apiKey" to (prefs.getString(KEY_API_KEY, "") ?: ""),
                                "answerMode" to (prefs.getString(KEY_ANSWER_MODE, "concise") ?: "concise")
                            )
                        )
                    }

                    "updateAiSettings" -> {
                        val provider = call.argument<String>("provider") ?: "local"
                        val apiKey = call.argument<String>("apiKey") ?: ""
                        val answerMode = call.argument<String>("answerMode") ?: "concise"
                        OverlayStateBus.aiProvider = provider
                        OverlayStateBus.geminiApiKey = apiKey
                        OverlayStateBus.answerMode = answerMode
                        getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit()
                            .putString(KEY_AI_PROVIDER, provider)
                            .putString(KEY_API_KEY, apiKey)
                            .putString(KEY_ANSWER_MODE, answerMode)
                            .apply()
                        result.success(true)
                    }

                    "pickLocalModel" -> {
                        pendingModelPickResult = result
                        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                            addCategory(Intent.CATEGORY_OPENABLE)
                            type = "*/*"
                        }
                        @Suppress("DEPRECATION")
                        startActivityForResult(intent, REQ_PICK_MODEL_FILE)
                    }

                    "startOverlay" -> {
                        if (!Settings.canDrawOverlays(this)) {
                            result.error("NO_OVERLAY_PERMISSION", "Display over other apps permission not granted", null)
                            return@setMethodCallHandler
                        }

                        OverlayStateBus.audioMode = call.argument<String>("audioMode") ?: "media"
                        OverlayStateBus.iconSizeDp = call.argument<Int>("iconSizeDp") ?: 56
                        OverlayStateBus.iconAlpha = (call.argument<Double>("iconAlpha") ?: 0.9).toFloat()
                        OverlayStateBus.videoQuality = call.argument<String>("videoQuality") ?: "1080p"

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

                    "listCaptures" -> {
                        result.success(querySavedCaptures())
                    }

                    "deleteCapture" -> {
                        val uriStr = call.argument<String>("uri")
                        if (uriStr.isNullOrBlank()) {
                            result.success(false)
                        } else {
                            val deleted = try {
                                contentResolver.delete(Uri.parse(uriStr), null, null) > 0
                            } catch (_: Exception) {
                                false
                            }
                            result.success(deleted)
                        }
                    }

                    "openCapture" -> {
                        val uriStr = call.argument<String>("uri")
                        val mimeType = call.argument<String>("mimeType") ?: "*/*"
                        if (!uriStr.isNullOrBlank()) {
                            val intent = Intent(Intent.ACTION_VIEW).apply {
                                setDataAndType(Uri.parse(uriStr), mimeType)
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            try {
                                startActivity(intent)
                                result.success(true)
                            } catch (_: Exception) {
                                result.success(false)
                            }
                        } else {
                            result.success(false)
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
        } else if (requestCode == REQ_PICK_MODEL_FILE) {
            val res = pendingModelPickResult
            pendingModelPickResult = null
            val uri = data?.data
            if (resultCode == Activity.RESULT_OK && uri != null) {
                importLocalModelUri(uri, res)
            } else {
                res?.success(null)
            }
        }
    }

    private fun importLocalModelUri(uri: Uri, res: MethodChannel.Result?) {
        Thread({
            try {
                val displayName = queryDisplayName(uri) ?: "gemma-model.litertlm"
                // Try direct filesystem path first to avoid duplicating 2.6GB if readable
                val directPath = tryResolveDirectFilePath(uri)
                val finalPath = if (directPath != null && File(directPath).canRead()) {
                    directPath
                } else {
                    val modelsDir = File(filesDir, "models").apply {
                        if (!exists()) mkdirs()
                    }
                    // Clean old imported models to save storage
                    modelsDir.listFiles()?.forEach { old ->
                        if (old.name != displayName) old.delete()
                    }
                    val destFile = File(modelsDir, displayName)
                    contentResolver.openInputStream(uri)?.use { input ->
                        FileOutputStream(destFile).use { output ->
                            input.copyTo(output, bufferSize = 64 * 1024)
                        }
                    } ?: throw IllegalStateException("Could not open selected model file")
                    destFile.absolutePath
                }

                OverlayStateBus.aiProvider = "local"
                OverlayStateBus.localModelPath = finalPath
                OverlayStateBus.localModelName = displayName
                getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit()
                    .putString(KEY_AI_PROVIDER, "local")
                    .putString(KEY_LOCAL_MODEL_PATH, finalPath)
                    .putString(KEY_LOCAL_MODEL_NAME, displayName)
                    .apply()

                runOnUiThread {
                    res?.success(
                        mapOf(
                            "localModelPath" to finalPath,
                            "localModelName" to displayName
                        )
                    )
                }
            } catch (e: Exception) {
                runOnUiThread {
                    res?.error("MODEL_IMPORT_FAILED", e.message, null)
                }
            }
        }, "ModelImportThread").start()
    }

    private fun queryDisplayName(uri: Uri): String? {
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) return c.getString(idx)
            }
        }
        return uri.lastPathSegment
    }

    private fun tryResolveDirectFilePath(uri: Uri): String? {
        if ("file".equals(uri.scheme, ignoreCase = true)) {
            return uri.path
        }
        if (DocumentsContract.isDocumentUri(this, uri) &&
            "com.android.externalstorage.documents" == uri.authority
        ) {
            val docId = DocumentsContract.getDocumentId(uri)
            val split = docId.split(":")
            if (split.size == 2 && "primary".equals(split[0], ignoreCase = true)) {
                @Suppress("DEPRECATION")
                return "${Environment.getExternalStorageDirectory()}/${split[1]}"
            }
        }
        return null
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_NOTIFICATION_PERM || requestCode == REQ_AUDIO_PERM) {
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
            "audio" to hasPermission(Manifest.permission.RECORD_AUDIO),
            "batteryExempt" to pm.isIgnoringBatteryOptimizations(packageName)
        )
    }

    private fun hasPermission(permission: String): Boolean {
        return ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED
    }

    private fun querySavedCaptures(): List<Map<String, Any>> {
        val items = mutableListOf<Map<String, Any>>()

        // Query Screenshots
        val imgProjection = arrayOf(
            MediaStore.Images.Media._ID,
            MediaStore.Images.Media.DISPLAY_NAME,
            MediaStore.Images.Media.DATE_ADDED,
            MediaStore.Images.Media.SIZE
        )
        contentResolver.query(
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            imgProjection,
            "${MediaStore.Images.Media.DISPLAY_NAME} LIKE ?",
            arrayOf("Screenshot_%"),
            "${MediaStore.Images.Media.DATE_ADDED} DESC"
        )?.use { cursor ->
            val idCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
            val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME)
            val dateCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_ADDED)
            val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.SIZE)
            while (cursor.moveToNext()) {
                val id = cursor.getLong(idCol)
                val uri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id)
                items.add(
                    mapOf(
                        "uri" to uri.toString(),
                        "name" to cursor.getString(nameCol),
                        "dateAdded" to cursor.getLong(dateCol),
                        "size" to cursor.getLong(sizeCol),
                        "type" to "image",
                        "mimeType" to "image/png"
                    )
                )
            }
        }

        // Query Screen Recordings
        val vidProjection = arrayOf(
            MediaStore.Video.Media._ID,
            MediaStore.Video.Media.DISPLAY_NAME,
            MediaStore.Video.Media.DATE_ADDED,
            MediaStore.Video.Media.SIZE
        )
        contentResolver.query(
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
            vidProjection,
            "${MediaStore.Video.Media.DISPLAY_NAME} LIKE ?",
            arrayOf("ScreenRec_%"),
            "${MediaStore.Video.Media.DATE_ADDED} DESC"
        )?.use { cursor ->
            val idCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
            val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME)
            val dateCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DATE_ADDED)
            val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.SIZE)
            while (cursor.moveToNext()) {
                val id = cursor.getLong(idCol)
                val uri = ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id)
                items.add(
                    mapOf(
                        "uri" to uri.toString(),
                        "name" to cursor.getString(nameCol),
                        "dateAdded" to cursor.getLong(dateCol),
                        "size" to cursor.getLong(sizeCol),
                        "type" to "video",
                        "mimeType" to "video/mp4"
                    )
                )
            }
        }

        return items.sortedByDescending { it["dateAdded"] as Long }
    }
}
