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
import java.net.URI

data class AiRequestConfig(
    val endpoint: String,
    val modelId: String,
    val apiKey: String?,
    val protocol: String = "OPENAI_COMPAT", // OPENAI_COMPAT | GEMINI_REST | ANTHROPIC
    val systemPrompt: String = "You are Donzyx AI, a senior software engineering assistant.",
    val temperature: Double = 0.45,
    val maxTokens: Int = 8192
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
 * 1. OpenAI-compatible (/v1/chat/completions — OpenRouter, Groq, DeepSeek, OpenAI, Together, Mistral, Ollama)
 * 2. Google Gemini REST API (streamGenerateContent?alt=sse)
 * 3. Anthropic Messages API (/v1/messages)
 * Includes URL auto-normalization, legacy model ID healing, Deep Thinking extraction, and vision support.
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
            val cleanKey = config.apiKey?.trim().orEmpty()
            if (cleanKey.isEmpty() && !isLocal) {
                error("API key is empty for ${config.modelId}. Open API Keys and paste a valid key.")
            }
            val normalizedConfig = config.copy(apiKey = cleanKey)

            when (protocol) {
                "GEMINI_REST" -> sendGeminiRest(normalizedConfig, history, images, started, onStreamToken)
                "ANTHROPIC" -> sendAnthropic(normalizedConfig, history, images, started, onStreamToken)
                else -> sendOpenAiCompat(normalizedConfig, history, images, started, onStreamToken)
            }
        }
    }

    fun detectProtocol(config: AiRequestConfig): String {
        val ep = config.endpoint.trim().lowercase()
        val key = config.apiKey?.trim().orEmpty()
        if (ep.contains("generativelanguage.googleapis.com") && ep.contains("/openai")) {
            return "OPENAI_COMPAT"
        }
        if (ep.contains("api.anthropic.com") || key.startsWith("sk-ant-")) {
            return "ANTHROPIC"
        }
        if (ep.contains("generativelanguage.googleapis.com") || (key.startsWith("AIza") && ep.isEmpty())) {
            return "GEMINI_REST"
        }
        return when {
            config.protocol.equals("GEMINI_REST", true) && !ep.contains("openrouter.ai") && !ep.contains("api.openai.com") && !ep.contains("api.groq.com") -> "GEMINI_REST"
            config.protocol.equals("ANTHROPIC", true) -> "ANTHROPIC"
            else -> "OPENAI_COMPAT"
        }
    }

    private fun sendOpenAiCompat(
        config: AiRequestConfig,
        history: List<Pair<String, String>>,
        images: List<ImageAttachment>,
        started: Long,
        onStreamToken: ((String) -> Unit)?
    ): AiReply {
        val url = normalizeOpenAiUrl(config.endpoint)
        val model = normalizeModelId(config.modelId, "OPENAI_COMPAT", url)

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

        val bodyJson = JSONObject()
            .put("model", model)
            .put("temperature", config.temperature)
            .put("max_tokens", config.maxTokens)
            .put("messages", messages)
            .put("stream", onStreamToken != null)

        val reqBuilder = Request.Builder()
            .url(url)
            .header("Content-Type", "application/json")
            .post(bodyJson.toString().toRequestBody(jsonMedia))
        if (!config.apiKey.isNullOrBlank()) {
            reqBuilder.header("Authorization", "Bearer ${config.apiKey.trim()}")
        }
        if (url.contains("openrouter.ai", true)) {
            reqBuilder.header("HTTP-Referer", "https://donzyx-ide-panel.vercel.app")
            reqBuilder.header("X-Title", "Donzyx IDE")
        }

        client.newCall(reqBuilder.build()).execute().use { response ->
            val rawBody = response.body ?: error("Empty response body (HTTP ${response.code})")
            if (!response.isSuccessful) {
                val errText = rawBody.string().take(500)
                DonzyxLogger.warn("AI", "OpenAI-compat HTTP ${response.code} ($url): $errText")
                error("HTTP ${response.code}: ${extractReadableApiError(errText)}")
            }

            if (onStreamToken != null) {
                val full = StringBuilder()
                val nativeThink = StringBuilder()
                var sentThinkOpen = false
                var sentThinkClose = false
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
                                    .ifEmpty { delta?.optString("reasoning").orEmpty() }
                                if (reasoning.isNotEmpty()) {
                                    nativeThink.append(reasoning)
                                    if (!sentThinkOpen) {
                                        sentThinkOpen = true
                                        onStreamToken("<thinking>\n")
                                    }
                                    onStreamToken(reasoning)
                                }
                                val token = delta?.optString("content").orEmpty()
                                if (token.isNotEmpty()) {
                                    if (sentThinkOpen && !sentThinkClose) {
                                        sentThinkClose = true
                                        onStreamToken("\n</thinking>\n\n")
                                    }
                                    full.append(token)
                                    onStreamToken(token)
                                }
                            }
                        }
                    }
                }
                val combined = if (nativeThink.isNotEmpty() && !full.contains("<thinking>") && !full.contains("<think>")) {
                    "<thinking>\n${nativeThink}\n</thinking>\n\n$full"
                } else {
                    full.toString()
                }
                val extracted = splitThinking(combined, nativeThink.toString())
                return AiReply(combined, extracted.first, model, response.code, System.currentTimeMillis() - started)
            } else {
                val obj = JSONObject(rawBody.string())
                val msg = obj.optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("message")
                val content = msg?.optString("content").orEmpty()
                val reasoning = msg?.optString("reasoning_content").orEmpty()
                    .ifEmpty { msg?.optString("reasoning").orEmpty() }
                val combined = if (reasoning.isNotEmpty() && !content.contains("<thinking>") && !content.contains("<think>")) {
                    "<thinking>\n$reasoning\n</thinking>\n\n$content"
                } else {
                    content
                }
                val extracted = splitThinking(combined, reasoning)
                return AiReply(
                    content = combined,
                    thinking = extracted.first,
                    modelUsed = model,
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
        val initialModel = normalizeModelId(config.modelId, "GEMINI_REST", config.endpoint)
        return executeGeminiRestCall(config, initialModel, history, images, started, onStreamToken, allowFallback = true)
    }

    private fun executeGeminiRestCall(
        config: AiRequestConfig,
        model: String,
        history: List<Pair<String, String>>,
        images: List<ImageAttachment>,
        started: Long,
        onStreamToken: ((String) -> Unit)?,
        allowFallback: Boolean
    ): AiReply {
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

        val genConfig = JSONObject()
            .put("temperature", config.temperature)
            .put("maxOutputTokens", config.maxTokens)

        val bodyJson = JSONObject()
            .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", config.systemPrompt))))
            .put("generationConfig", genConfig)
            .put("contents", contents)

        val req = Request.Builder()
            .url(url)
            .header("Content-Type", "application/json")
            .post(bodyJson.toString().toRequestBody(jsonMedia))
            .build()

        client.newCall(req).execute().use { response ->
            val rawBody = response.body ?: error("Empty Gemini response (HTTP ${response.code})")
            if (!response.isSuccessful) {
                val errText = rawBody.string().take(600)
                val readable = extractReadableApiError(errText)
                // Auto-heal HTTP 404 model deprecations using Google's recommended replacement model
                if (response.code == 404 && allowFallback) {
                    val suggested = extractSuggestedGeminiModel(readable)
                        ?: if (model != DEFAULT_GEMINI_MODEL) DEFAULT_GEMINI_MODEL else null
                    if (suggested != null && suggested != model) {
                        DonzyxLogger.warn("AI", "Gemini model $model returned 404 — retrying automatically with $suggested")
                        return executeGeminiRestCall(config, suggested, history, images, started, onStreamToken, allowFallback = false)
                    }
                }
                error("Gemini HTTP ${response.code}: $readable")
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
                val outStr = full.toString()
                return AiReply(outStr, splitThinking(outStr, "").first, model, response.code, System.currentTimeMillis() - started)
            } else {
                val obj = JSONObject(rawBody.string())
                val parts = obj.optJSONArray("candidates")?.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts")
                val out = buildString {
                    for (i in 0 until (parts?.length() ?: 0)) {
                        append(parts?.optJSONObject(i)?.optString("text").orEmpty())
                    }
                }
                return AiReply(out, splitThinking(out, "").first, model, response.code, System.currentTimeMillis() - started)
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
        val url = normalizeAnthropicUrl(config.endpoint)
        val model = normalizeModelId(config.modelId, "ANTHROPIC", url)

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
            .put("model", model)
            .put("max_tokens", config.maxTokens)
            .put("temperature", config.temperature)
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
                val errText = rawBody.string().take(500)
                error("Anthropic HTTP ${response.code}: ${extractReadableApiError(errText)}")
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
                val outStr = full.toString()
                return AiReply(outStr, splitThinking(outStr, "").first, model, response.code, System.currentTimeMillis() - started)
            } else {
                val obj = JSONObject(rawBody.string())
                val arr = obj.optJSONArray("content")
                val out = buildString {
                    for (i in 0 until (arr?.length() ?: 0)) {
                        append(arr?.optJSONObject(i)?.optString("text").orEmpty())
                    }
                }
                return AiReply(out, splitThinking(out, "").first, model, response.code, System.currentTimeMillis() - started)
            }
        }
    }

    suspend fun testConnection(config: AiRequestConfig): Result<String> =
        sendChat(config.copy(maxTokens = 64, temperature = 0.2), listOf("user" to "Reply with strictly: OK")).map { reply ->
            "HTTP ${reply.httpStatus} • ${reply.latencyMs}ms • ${reply.modelUsed}"
        }

    companion object {
        const val DEFAULT_GEMINI_MODEL = "gemini-3.5-flash-lite"

        private val thinkingTagRegex = Regex("""<(?:thinking|think)>([\s\S]*?)</(?:thinking|think)>""", RegexOption.IGNORE_CASE)
        private val suggestedModelRegex = Regex("""use\s+models/([a-zA-Z0-9._-]+)""", RegexOption.IGNORE_CASE)

        fun extractSuggestedGeminiModel(errorMessage: String): String? =
            suggestedModelRegex.find(errorMessage)?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }

        fun normalizeOpenAiUrl(rawEndpoint: String): String {
            val trimmed = rawEndpoint.trim().trimEnd('/')
            if (trimmed.isEmpty()) return "https://openrouter.ai/api/v1/chat/completions"
            if (trimmed.endsWith("/chat/completions", true)) return trimmed

            val host = runCatching { URI(trimmed).host?.lowercase().orEmpty() }.getOrDefault("")
            val path = runCatching { URI(trimmed).path?.lowercase().orEmpty() }.getOrDefault("")

            return when {
                host.contains("openrouter.ai") -> {
                    if (path.contains("/api/v1")) "$trimmed/chat/completions"
                    else "https://openrouter.ai/api/v1/chat/completions"
                }
                host.contains("api.groq.com") -> {
                    if (path.contains("/openai/v1")) "$trimmed/chat/completions"
                    else "https://api.groq.com/openai/v1/chat/completions"
                }
                host.contains("generativelanguage.googleapis.com") -> {
                    "https://generativelanguage.googleapis.com/v1beta/openai/chat/completions"
                }
                host in setOf("api.openai.com", "api.deepseek.com", "api.mistral.ai", "api.together.xyz", "api.cerebras.ai") -> {
                    if (path.contains("/v1")) "$trimmed/chat/completions"
                    else "$trimmed/v1/chat/completions"
                }
                else -> "$trimmed/chat/completions"
            }
        }

        fun normalizeAnthropicUrl(rawEndpoint: String): String {
            val trimmed = rawEndpoint.trim().trimEnd('/')
            if (trimmed.isEmpty()) return "https://api.anthropic.com/v1/messages"
            return if (trimmed.endsWith("/v1/messages", true)) trimmed
            else if (trimmed.endsWith("/v1", true)) "$trimmed/messages"
            else "$trimmed/v1/messages"
        }

        /**
         * Transparently upgrades deprecated/legacy Gemini model IDs (e.g. gemini-2.5-flash -> gemini-3.5-flash-lite)
         * while preserving modern model IDs like gemini-3.5-flash-lite intact.
         */
        fun normalizeModelId(rawModelId: String, protocol: String, endpoint: String = ""): String {
            val cleaned = rawModelId.trim().removePrefix("models/")
            if (protocol == "GEMINI_REST" || endpoint.contains("generativelanguage.googleapis.com", true)) {
                if (cleaned.isEmpty() ||
                    cleaned.equals("gemini-2.5-flash", true) ||
                    cleaned.equals("gemini-2.0-flash", true) ||
                    cleaned.equals("gemini-1.5-flash", true) ||
                    cleaned.equals("gemini-pro", true)
                ) {
                    return DEFAULT_GEMINI_MODEL
                }
                return cleaned
            }
            if (protocol == "ANTHROPIC") {
                return cleaned.ifEmpty { "claude-3-7-sonnet-latest" }
            }
            if (cleaned.equals("gemini-2.5-flash", true) || cleaned.equals("gemini-2.0-flash", true)) {
                return DEFAULT_GEMINI_MODEL
            }
            return cleaned.ifEmpty { "gpt-4o-mini" }
        }

        fun splitThinking(rawText: String, fallbackThinking: String = ""): Pair<String, String> {
            val matches = thinkingTagRegex.findAll(rawText).toList()
            if (matches.isEmpty()) return fallbackThinking.trim() to rawText.trim()
            val combinedThinking = matches.joinToString("\n\n") { it.groupValues[1].trim() }.trim()
            val strippedContent = rawText.replace(thinkingTagRegex, "").trim()
            return (combinedThinking.ifEmpty { fallbackThinking.trim() }) to strippedContent
        }

        private fun extractReadableApiError(raw: String): String {
            return runCatching {
                val obj = JSONObject(raw)
                val err = obj.optJSONObject("error")
                err?.optString("message")?.takeIf { it.isNotBlank() }
                    ?: obj.optString("message").takeIf { it.isNotBlank() }
                    ?: raw.take(240)
            }.getOrDefault(raw.take(240))
        }
    }
}
