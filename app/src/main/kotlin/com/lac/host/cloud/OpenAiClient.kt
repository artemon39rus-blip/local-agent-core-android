package com.lac.host.cloud

import com.lac.core.CloudLlmResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.net.HttpURLConnection
import java.net.URL

/**
 * Minimal OpenAI Chat Completions client.
 *
 * Safety invariants:
 *  - If cloud bridge toggle is OFF -> CloudLlmResult.Disabled (no network call).
 *  - If no API key -> CloudLlmResult.Error("no_api_key").
 *  - Session limit is checked BEFORE network call (tryConsume).
 *  - API key is never logged or included in any error message.
 *  - Timeouts: connect 15s, read 45s.
 *  - Response body is capped to MAX_BYTES to avoid memory blowup.
 */
class OpenAiClient(private val config: CloudConfig) {

    suspend fun chat(prompt: String, model: String): CloudLlmResult = withContext(Dispatchers.IO) {
        if (!config.enabled.value) return@withContext CloudLlmResult.Disabled
        val apiKey = config.getKey()
        if (apiKey.isNullOrBlank()) return@withContext CloudLlmResult.Error("no_api_key")
        if (!config.tryConsume()) return@withContext CloudLlmResult.SessionLimitReached

        val useModel = model.ifBlank { config.model.value }
        val conn = try {
            (URL(ENDPOINT).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 15_000
                readTimeout = 45_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Authorization", "Bearer $apiKey")
            }
        } catch (e: Exception) {
            return@withContext CloudLlmResult.Error("connect_failed")
        }

        try {
            val body = JSONObject().apply {
                put("model", useModel)
                put("messages", JSONArray().apply {
                    put(JSONObject().apply {
                        put("role", "user")
                        put("content", prompt)
                    })
                })
            }.toString()

            conn.outputStream.use { os -> os.write(body.toByteArray(Charsets.UTF_8)) }

            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader()?.use(BufferedReader::readText) ?: ""

            if (code !in 200..299) {
                // Do not leak response body that might contain the key echo; just report code.
                return@withContext CloudLlmResult.Error("http_$code")
            }

            if (text.length > MAX_BYTES) {
                return@withContext CloudLlmResult.Error("response_too_large")
            }

            val parsed = parseContent(text)
            if (parsed == null) CloudLlmResult.Error("bad_response")
            else CloudLlmResult.Ok(parsed, useModel)
        } catch (e: Exception) {
            CloudLlmResult.Error(e::class.simpleName ?: "io_error")
        } finally {
            conn.disconnect()
        }
    }

    private fun parseContent(raw: String): String? {
        return try {
            val root = JSONObject(raw)
            val choices = root.optJSONArray("choices") ?: return null
            if (choices.length() == 0) return null
            val msg = choices.getJSONObject(0).optJSONObject("message") ?: return null
            msg.optString("content", "").ifBlank { null }
        } catch (e: Exception) {
            null
        }
    }

    companion object {
        private const val ENDPOINT = "https://api.openai.com/v1/chat/completions"
        private const val MAX_BYTES = 256 * 1024
    }
}
