package com.example.overlay_screen_recording

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * Answers Multiple Choice, True/False, or Written questions from screen Bitmaps
 * using Google AI Studio (Gemini 3.5 Flash-Lite).
 */
object AnswerEngine {

    private const val GEMINI_ENDPOINT =
        "https://generativelanguage.googleapis.com/v1beta/models/gemini-3.5-flash-lite:generateContent"

    private val mainHandler = Handler(Looper.getMainLooper())

    fun analyzeScreen(
        bitmap: Bitmap,
        apiKey: String,
        answerMode: String,
        onResult: (Boolean, String) -> Unit
    ) {
        if (apiKey.isBlank()) {
            bitmap.recycle()
            onResult(
                false,
                "Gemini API key is not set. Please add it in Settings > AI Answers."
            )
            return
        }

        Thread({
            try {
                val jpegBytes = compressBitmapForUpload(bitmap, maxEdge = 1280, quality = 80)
                bitmap.recycle()
                val base64Image = Base64.encodeToString(jpegBytes, Base64.NO_WRAP)

                val prompt = buildPrompt(answerMode)
                val responseText = callGeminiApi(apiKey.trim(), base64Image, prompt)
                mainHandler.post { onResult(true, responseText) }
            } catch (t: Throwable) {
                try {
                    if (!bitmap.isRecycled) bitmap.recycle()
                } catch (_: Throwable) {
                }
                mainHandler.post {
                    onResult(false, t.message ?: "Failed to analyze screen")
                }
            }
        }, "AnswerEngineThread").start()
    }

    private fun compressBitmapForUpload(
        source: Bitmap,
        maxEdge: Int,
        quality: Int
    ): ByteArray {
        val w = source.width
        val h = source.height
        val longest = maxOf(w, h)
        val scaled = if (longest > maxEdge) {
            val scale = maxEdge.toFloat() / longest
            Bitmap.createScaledBitmap(
                source,
                (w * scale).toInt().coerceAtLeast(1),
                (h * scale).toInt().coerceAtLeast(1),
                true
            )
        } else {
            source
        }

        val out = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, quality, out)
        if (scaled != source) {
            scaled.recycle()
        }
        return out.toByteArray()
    }

    private fun buildPrompt(answerMode: String): String {
        val detailInstruction = if (answerMode == "detailed") {
            "Include a brief 1-2 sentence explanation after the answer."
        } else {
            "Be concise. Give only the direct answer without extra fluff."
        }

        return """
            Look at this mobile screen screenshot and answer EVERY question visible on the screen.
            - If there are multiple numbered questions, list each number with its answer clearly (e.g., "1. True", "2. False", "3. B) Paris").
            - If it is Multiple Choice, state the exact correct option letter and text.
            - If it is True/False, state True or False.
            - If it is a written or open-ended question, provide a clear, accurate written answer.
            - If there is no clear question on the screen, reply: "No clear question detected on screen."
            $detailInstruction
        """.trimIndent()
    }

    private fun callGeminiApi(apiKey: String, base64Jpeg: String, prompt: String): String {
        val url = URL("$GEMINI_ENDPOINT?key=$apiKey")
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15_000
            readTimeout = 30_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
        }

        val inlineData = JSONObject().apply {
            put("mime_type", "image/jpeg")
            put("data", base64Jpeg)
        }
        val parts = JSONArray().apply {
            put(JSONObject().put("text", prompt))
            put(JSONObject().put("inline_data", inlineData))
        }
        val contents = JSONArray().apply {
            put(JSONObject().put("parts", parts))
        }
        val payload = JSONObject().apply {
            put("contents", contents)
        }

        conn.outputStream.use { os ->
            os.write(payload.toString().toByteArray(Charsets.UTF_8))
        }

        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
        conn.disconnect()

        if (code !in 200..299) {
            val errMsg = try {
                JSONObject(body).optJSONObject("error")?.optString("message")
            } catch (_: Exception) {
                null
            }
            throw IllegalStateException(errMsg ?: "API error ($code)")
        }

        val root = JSONObject(body)
        val candidates = root.optJSONArray("candidates")
        if (candidates == null || candidates.length() == 0) {
            throw IllegalStateException("No answer returned by AI")
        }
        val content = candidates.getJSONObject(0).optJSONObject("content")
        val respParts = content?.optJSONArray("parts")
        if (respParts == null || respParts.length() == 0) {
            throw IllegalStateException("Empty AI response")
        }
        return respParts.getJSONObject(0).optString("text", "").trim()
    }
}
