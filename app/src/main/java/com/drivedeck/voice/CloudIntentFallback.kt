package com.drivedeck.voice

import java.net.HttpURLConnection
import java.net.URL

/**
 * Optional cloud fallback for a command the offline parser did not understand.
 *
 * Off unless the driver turns it on in settings and enters their own API key.
 * Blocking: call it from a background thread. Any failure returns null and does nothing.
 */
class CloudIntentFallback(
    private val apiKey: String,
    private val model: String = DEFAULT_MODEL,
    private val timeoutMs: Int = 4000,
) {

    fun recognize(recognizedText: String): Command? {
        if (apiKey.isBlank() || recognizedText.isBlank()) return null
        return try {
            val raw = post(CloudCommandMapper.buildRequest(recognizedText))
            CloudCommandMapper.parseEnvelope(raw)?.let { CloudCommandMapper.parseReply(it) }
        } catch (e: Exception) {
            null
        }
    }

    private fun post(body: String): String {
        val url = URL("$ENDPOINT/$model:generateContent")
        val conn = url.openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "POST"
            conn.connectTimeout = timeoutMs
            conn.readTimeout = timeoutMs
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json")
            // In a header, not the URL, so the key does not end up in logs or history.
            conn.setRequestProperty("x-goog-api-key", apiKey)
            conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            if (conn.responseCode !in 200..299) throw IllegalStateException("HTTP ${conn.responseCode}")
            return conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    companion object {
        const val ENDPOINT = "https://generativelanguage.googleapis.com/v1beta/models"
        // Not verified against the current model list. Check before release.
        const val DEFAULT_MODEL = "gemini-2.5-flash"
    }
}
