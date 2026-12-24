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
    val protocol: String = "OPENAI_COMPAT", // OPENAI_COMPAT | GEMINI_REST | ANTHROPIC
    val systemPrompt: String = "You are Donzyx AI, a senior mobile software engineering assistant for Full Web, Android APK, Python, and C++.",
    val temperature: Double = 0.1
)

data class ImageAttachment(
    val mimeType: String,
    val base64Data: String,
    val label: String = "image"
)

data class AiReply(
    val content: String,
    val thinking: String = "",
    val modelUsed: String = "",
    val httpStatus: Int = 200,
    val latencyMs: Long = 0L
)

/**
 * Multi-protocol real HTTP/SSE AI client supporting:
 * 1. OpenAI-compatible (/v1/chat/completions — OpenRouter, Groq, Cerebras, DeepSeek, OpenAI, LAN Ollama, llama-server)
 * 2. Google Gemini REST API (streamGenerateContent?alt=sse)
 * 3. Anthropic Messages API (/v1/messages)
 * Supports Base64 image attachments for vision-capable models.
 */
class AiRouter(private val client: OkHttpClient) {
    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    suspend fun sendChat(
        config: AiRequestConfig,
        history: List<Pair<String, String>>,
        images: List<ImageAttachment> = emptyList(),
        onStreamToken: ((String) -> Unit)? = null
    ): Result<AiReply> = withContext(Dispatchers.IO) {
        val started = System.currentTimeMillis()
        runCatching {
            val protocol = detectProtocol(config)
            val isLocal = config.endpoint.contains("127.0.0.1") ||
                config.endpoint.contains("localhost") ||
                config.endpoint.contains("192.168.") ||
                config.endpoint.contains("10.")
            val isRelay = config.endpoint.contains("donzyx-free-relay") || config.endpoint.contains("workers.dev")
            if (config.apiKey.isNullOrBlank() && !isLocal && !isRelay) {
                error("API key not configured for ${config.modelId}. Open Settings > API Keys to add your key or configure a Donzyx Free Relay URL.")
            }

            when (protocol) {
                "GEMINI_REST" -> sendGeminiRest(config, history, images, started, onStreamToken)
                "ANTHROPIC" -> sendAnthropic(config, history, images, started, onStreamToken)
                else -> sendOpenAiCompat(config, history, images, started, onStreamToken)
            }
        }
    }

    private fun detectProtocol(config: AiRequestConfig): String = when {
        config.protocol.equals("GEMINI_REST", true) -> "GEMINI_REST"
        config.protocol.equals("ANTHROPIC", true) -> "ANTHROPIC"
        config.endpoint.contains("api.anthropic.com", true) -> "ANTHROPIC"
        config.endpoint.contains("generativelanguage.googleapis.com", true) &&
            !config.endpoint.contains("/openai/", true) -> "GEMINI_REST"
        else -> "OPENAI_COMPAT"
    }

    private fun sendOpenAiCompat(
        config: AiRequestConfig,
        history: List<Pair<String, String>>,
        images: List<ImageAttachment>,
        started: Long,
        onStreamToken: ((String) -> Unit)?
    ): AiReply {
        val messages = JSONArray().apply {
            put(JSONObject().put("role", "system").put("content", config.systemPrompt))
            history.forEachIndexed { idx, (role, text) ->
                val isLastUser = idx == history.lastIndex && role == "user" && images.isNotEmpty()
                if (isLastUser) {
                    val parts = JSONArray().apply {
                        put(JSONObject().put("type", "text").put("text", text))
                        images.forEach { img ->
                            put(
                                JSONObject()
                                    .put("type", "image_url")
                                    .put("image_url", JSONObject().put("url", "data:${img.mimeType};base64,${img.base64Data}"))
                            )
                        }
                    }
                    put(JSONObject().put("role", role).put("content", parts))
                } else {
                    put(JSONObject().put("role", role).put("content", text))
                }
            }
        }

        val url = if (config.endpoint.contains("/chat/completions")) config.endpoint
        else "${config.endpoint.trimEnd('/')}/chat/completions"

        val bodyJson = JSONObject()
            .put("model", config.modelId)
            .put("temperature", config.temperature)
            .put("messages", messages)
            .put("stream", onStreamToken != null)

        val reqBuilder = Request.Builder()
            .url(url)
            .header("Content-Type", "application/json")
            .post(bodyJson.toString().toRequestBody(jsonMedia))
        if (!config.apiKey.isNullOrBlank()) {
            reqBuilder.header("Authorization", "Bearer ${config.apiKey.trim()}")
        }

        client.newCall(reqBuilder.build()).execute().use { response ->
            val rawBody = response.body ?: error("Empty response body (HTTP ${response.code})")
            if (!response.isSuccessful) {
                val errText = rawBody.string().take(400)
                DonzyxLogger.warn("AI", "OpenAI-compat HTTP ${response.code}: $errText")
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
                                val delta = obj.optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("delta")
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
                return AiReply(full.toString(), thinkBuf.toString(), config.modelId, response.code, System.currentTimeMillis() - started)
            } else {
                val obj = JSONObject(rawBody.string())
                val msg = obj.optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("message")
                return AiReply(
                    content = msg?.optString("content").orEmpty(),
                    thinking = msg?.optString("reasoning_content").orEmpty(),
                    modelUsed = config.modelId,
                    httpStatus = response.code,
                    latencyMs = System.currentTimeMillis() - started
                )
            }
        }
    }

    private fun sendGeminiRest(
        config: AiRequestConfig,
        history: List<Pair<String, String>>,
        images: List<ImageAttachment>,
        started: Long,
        onStreamToken: ((String) -> Unit)?
    ): AiReply {
        val model = config.modelId.removePrefix("models/")
        val action = if (onStreamToken != null) "streamGenerateContent?alt=sse&key=${config.apiKey.orEmpty()}"
        else "generateContent?key=${config.apiKey.orEmpty()}"
        val url = "https://generativelanguage.googleapis.com/v1beta/models/$model:$action"

        val contents = JSONArray().apply {
            history.forEachIndexed { idx, (role, text) ->
                val parts = JSONArray().apply {
                    put(JSONObject().put("text", text))
                    if (idx == history.lastIndex && role == "user") {
                        images.forEach { img ->
                            put(
                                JSONObject().put(
                                    "inlineData",
                                    JSONObject().put("mimeType", img.mimeType).put("data", img.base64Data)
                                )
                            )
                        }
                    }
                }
                put(JSONObject().put("role", if (role == "assistant") "model" else "user").put("parts", parts))
            }
        }

        val bodyJson = JSONObject()
            .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", config.systemPrompt))))
            .put("contents", contents)

        val req = Request.Builder()
            .url(url)
            .header("Content-Type", "application/json")
            .post(bodyJson.toString().toRequestBody(jsonMedia))
            .build()

        client.newCall(req).execute().use { response ->
            val rawBody = response.body ?: error("Empty Gemini response (HTTP ${response.code})")
            if (!response.isSuccessful) {
                val errText = rawBody.string().take(400)
                error("Gemini HTTP ${response.code}: $errText")
            }
            if (onStreamToken != null) {
                val full = StringBuilder()
                rawBody.charStream().buffered().useLines { lines ->
                    lines.forEach { line ->
                        val t = line.trim()
                        if (t.startsWith("data:")) {
                            val data = t.removePrefix("data:").trim()
                            runCatching {
                                val parts = JSONObject(data).optJSONArray("candidates")
                                    ?.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts")
                                for (i in 0 until (parts?.length() ?: 0)) {
                                    val txt = parts?.optJSONObject(i)?.optString("text").orEmpty()
                                    if (txt.isNotEmpty()) {
                                        full.append(txt)
                                        onStreamToken(txt)
                                    }
                                }
                            }
                        }
                    }
                }
                return AiReply(full.toString(), "", model, response.code, System.currentTimeMillis() - started)
            } else {
                val obj = JSONObject(rawBody.string())
                val parts = obj.optJSONArray("candidates")?.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts")
                val out = buildString {
                    for (i in 0 until (parts?.length() ?: 0)) {
                        append(parts?.optJSONObject(i)?.optString("text").orEmpty())
                    }
                }
                return AiReply(out, "", model, response.code, System.currentTimeMillis() - started)
            }
        }
    }

    private fun sendAnthropic(
        config: AiRequestConfig,
        history: List<Pair<String, String>>,
        images: List<ImageAttachment>,
        started: Long,
        onStreamToken: ((String) -> Unit)?
    ): AiReply {
        val url = if (config.endpoint.contains("/v1/messages")) config.endpoint
        else "${config.endpoint.trimEnd('/')}/v1/messages"

        val messages = JSONArray().apply {
            history.forEachIndexed { idx, (role, text) ->
                if (idx == history.lastIndex && role == "user" && images.isNotEmpty()) {
                    val contentArr = JSONArray().apply {
                        images.forEach { img ->
                            put(
                                JSONObject().put("type", "image").put(
                                    "source",
                                    JSONObject()
                                        .put("type", "base64")
                                        .put("media_type", img.mimeType)
                                        .put("data", img.base64Data)
                                )
                            )
                        }
                        put(JSONObject().put("type", "text").put("text", text))
                    }
                    put(JSONObject().put("role", "user").put("content", contentArr))
                } else {
                    put(JSONObject().put("role", if (role == "assistant") "assistant" else "user").put("content", text))
                }
            }
        }

        val bodyJson = JSONObject()
            .put("model", config.modelId)
            .put("max_tokens", 4096)
            .put("system", config.systemPrompt)
            .put("messages", messages)
            .put("stream", onStreamToken != null)

        val req = Request.Builder()
            .url(url)
            .header("Content-Type", "application/json")
            .header("x-api-key", config.apiKey.orEmpty())
            .header("anthropic-version", "2023-06-01")
            .post(bodyJson.toString().toRequestBody(jsonMedia))
            .build()

        client.newCall(req).execute().use { response ->
            val rawBody = response.body ?: error("Empty Anthropic response (HTTP ${response.code})")
            if (!response.isSuccessful) {
                val errText = rawBody.string().take(400)
                error("Anthropic HTTP ${response.code}: $errText")
            }
            if (onStreamToken != null) {
                val full = StringBuilder()
                rawBody.charStream().buffered().useLines { lines ->
                    lines.forEach { line ->
                        val t = line.trim()
                        if (t.startsWith("data:")) {
                            val data = t.removePrefix("data:").trim()
                            runCatching {
                                val obj = JSONObject(data)
                                if (obj.optString("type") == "content_block_delta") {
                                    val txt = obj.optJSONObject("delta")?.optString("text").orEmpty()
                                    if (txt.isNotEmpty()) {
                                        full.append(txt)
                                        onStreamToken(txt)
                                    }
                                }
                            }
                        }
                    }
                }
                return AiReply(full.toString(), "", config.modelId, response.code, System.currentTimeMillis() - started)
            } else {
                val obj = JSONObject(rawBody.string())
                val arr = obj.optJSONArray("content")
                val out = buildString {
                    for (i in 0 until (arr?.length() ?: 0)) {
                        append(arr?.optJSONObject(i)?.optString("text").orEmpty())
                    }
                }
                return AiReply(out, "", config.modelId, response.code, System.currentTimeMillis() - started)
            }
        }
    }

    suspend fun testConnection(config: AiRequestConfig): Result<String> =
        sendChat(config, listOf("user" to "Reply with strictly: OK")).map { reply ->
            "HTTP ${reply.httpStatus} • ${reply.latencyMs}ms • ${reply.content.take(40).trim()}"
        }
}
