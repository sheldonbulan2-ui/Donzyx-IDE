package com.donzyx.ide.engine.ai

import com.donzyx.ide.core.logging.DonzyxLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

data class AiRequestConfig(
    val endpoint: String,
    val modelId: String,
    val apiKey: String?,
    val protocol: String = "OPENAI_COMPAT",
    val systemPrompt: String = "You are Donzyx AI, an expert mobile software engineering assistant for Full Web, Android APK, Python, and C++."
)

data class AiReply(
    val content: String,
    val thinking: String = "",
    val modelUsed: String = ""
)

/**
 * Real HTTP/SSE client for OpenAI-compatible AI endpoints (Gemini OpenAI-compat,
 * OpenRouter, Groq, Cerebras, OpenAI, LAN Ollama) with honest error reporting
 * when keys/endpoints are not configured.
 */
class AiRouter(private val client: OkHttpClient) {
    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    suspend fun sendChat(
        config: AiRequestConfig,
        history: List<Pair<String, String>>,
        onStreamToken: ((String) -> Unit)? = null
    ): Result<AiReply> = withContext(Dispatchers.IO) {
        runCatching {
            val isLocal = config.endpoint.contains("127.0.0.1") ||
                config.endpoint.contains("localhost") ||
                config.endpoint.contains("192.168.") ||
                config.endpoint.contains("10.")
            if (config.apiKey.isNullOrBlank() && !isLocal) {
                error("API key not configured for ${config.modelId}. Open Model Picker > Configure API Keys.")
            }

            val messages = JSONArray().apply {
                put(JSONObject().put("role", "system").put("content", config.systemPrompt))
                history.forEach { (role, text) ->
                    put(JSONObject().put("role", role).put("content", text))
                }
            }

            val bodyJson = JSONObject()
                .put("model", config.modelId)
                .put("messages", messages)
                .put("stream", onStreamToken != null)

            val reqBuilder = Request.Builder()
                .url(config.endpoint)
                .header("Content-Type", "application/json")
                .post(bodyJson.toString().toRequestBody(jsonMedia))
            if (!config.apiKey.isNullOrBlank()) {
                reqBuilder.header("Authorization", "Bearer ${config.apiKey.trim()}")
            }

            client.newCall(reqBuilder.build()).execute().use { response ->
                val rawBody = response.body ?: error("Empty response body")
                if (!response.isSuccessful) {
                    val errText = rawBody.string().take(400)
                    DonzyxLogger.warn("AI", "Provider returned HTTP ${response.code}: $errText")
                    error("HTTP ${response.code}: $errText")
                }

                if (onStreamToken != null) {
                    val full = StringBuilder()
                    val thinkBuf = StringBuilder()
                    rawBody.charStream().buffered().useLines { lines ->
                        lines.forEach { line ->
                            val trimmed = line.trim()
                            if (trimmed.startsWith("data:")) {
                                val data = trimmed.removePrefix("data:").trim()
                                if (data == "[DONE]" || data.isEmpty()) return@forEach
                                runCatching {
                                    val obj = JSONObject(data)
                                    val choice = obj.optJSONArray("choices")?.optJSONObject(0)
                                    val delta = choice?.optJSONObject("delta")
                                    val reasoning = delta?.optString("reasoning_content").orEmpty()
                                    if (reasoning.isNotEmpty()) thinkBuf.append(reasoning)
                                    val token = delta?.optString("content").orEmpty()
                                    if (token.isNotEmpty()) {
                                        full.append(token)
                                        onStreamToken(token)
                                    }
                                }
                            }
                        }
                    }
                    AiReply(full.toString(), thinkBuf.toString(), config.modelId)
                } else {
                    val text = rawBody.string()
                    val obj = JSONObject(text)
                    val msg = obj.optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("message")
                    val content = msg?.optString("content").orEmpty()
                    val thinking = msg?.optString("reasoning_content").orEmpty()
                    AiReply(content, thinking, config.modelId)
                }
            }
        }
    }

    suspend fun testConnection(config: AiRequestConfig): Result<String> {
        val start = System.currentTimeMillis()
        return sendChat(config, listOf("user" to "Reply with strictly: OK")).map { reply ->
            val ms = System.currentTimeMillis() - start
            "Connected (${ms}ms): ${reply.content.take(40).trim()}"
        }
    }
}
