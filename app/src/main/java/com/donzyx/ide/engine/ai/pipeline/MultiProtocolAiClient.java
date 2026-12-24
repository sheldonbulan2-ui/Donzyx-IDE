package com.donzyx.ide.engine.ai.pipeline;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.util.Locale;

import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okhttp3.ResponseBody;

/**
 * Shared multi-protocol AI HTTP client for Java pipeline runners:
 * - OPENAI_COMPAT (/chat/completions, supports vision image_url)
 * - GEMINI_REST (v1beta/models/{model}:generateContent?key=..., supports vision inlineData)
 * - ANTHROPIC (/v1/messages, supports x-api-key + vision base64 image)
 */
public final class MultiProtocolAiClient {
    private static final MediaType JSON_MEDIA = MediaType.get("application/json; charset=utf-8");

    public static final String PROTO_OPENAI = "OPENAI_COMPAT";
    public static final String PROTO_GEMINI = "GEMINI_REST";
    public static final String PROTO_ANTHROPIC = "ANTHROPIC";

    private MultiProtocolAiClient() {
    }

    public static String detectProtocol(String providerHint, String endpoint) {
        String p = providerHint != null ? providerHint.trim().toLowerCase(Locale.US) : "";
        String url = endpoint != null ? endpoint.trim().toLowerCase(Locale.US) : "";
        if (p.equals("anthropic") || url.contains("api.anthropic.com")) {
            return PROTO_ANTHROPIC;
        }
        if ((p.equals("gemini_rest") || p.equals("gemini") || url.contains("generativelanguage.googleapis.com"))
                && !url.contains("/openai/")) {
            return PROTO_GEMINI;
        }
        return PROTO_OPENAI;
    }

    public static String call(
            OkHttpClient client,
            String providerHint,
            String endpoint,
            String model,
            String apiKey,
            String systemPrompt,
            String userPrompt,
            String base64JpegImage,
            double temperature,
            int maxTokens
    ) throws IOException, JSONException {
        String proto = detectProtocol(providerHint, endpoint);
        Request req = buildRequest(proto, endpoint, model, apiKey, systemPrompt, userPrompt, base64JpegImage, temperature, maxTokens);
        try (Response resp = client.newCall(req).execute()) {
            ResponseBody body = resp.body();
            String raw = body != null ? body.string() : "";
            if (!resp.isSuccessful()) {
                throw new IOException("HTTP " + resp.code() + ": " + raw.substring(0, Math.min(raw.length(), 220)));
            }
            return parseResponse(proto, raw);
        }
    }

    public static Request buildRequest(
            String protocol,
            String endpoint,
            String model,
            String apiKey,
            String systemPrompt,
            String userPrompt,
            String base64JpegImage,
            double temperature,
            int maxTokens
    ) throws JSONException {
        String safeKey = apiKey != null ? apiKey.trim() : "";
        String safeModel = (model != null && !model.trim().isEmpty()) ? model.trim() : "gemini-3.5-flash-lite";
        boolean hasImage = base64JpegImage != null && !base64JpegImage.isEmpty();

        if (PROTO_GEMINI.equals(protocol)) {
            String cleanModel = safeModel.startsWith("models/") ? safeModel.substring(7) : safeModel;
            String base = (endpoint != null && endpoint.contains("generativelanguage.googleapis.com"))
                    ? endpoint.replaceAll("/+$", "")
                    : "https://generativelanguage.googleapis.com";
            String url = base.contains(":generateContent")
                    ? base
                    : base + "/v1beta/models/" + cleanModel + ":generateContent";
            if (!safeKey.isEmpty() && !url.contains("key=")) {
                url += (url.contains("?") ? "&" : "?") + "key=" + safeKey;
            }
            JSONArray parts = new JSONArray();
            parts.put(new JSONObject().put("text", userPrompt != null ? userPrompt : ""));
            if (hasImage) {
                parts.put(new JSONObject().put("inlineData",
                        new JSONObject().put("mimeType", "image/jpeg").put("data", base64JpegImage)));
            }
            JSONObject payload = new JSONObject()
                    .put("system_instruction", new JSONObject().put("parts", new JSONArray().put(new JSONObject().put("text", systemPrompt != null ? systemPrompt : ""))))
                    .put("contents", new JSONArray().put(new JSONObject().put("role", "user").put("parts", parts)))
                    .put("generationConfig", new JSONObject()
                            .put("temperature", temperature)
                            .put("maxOutputTokens", maxTokens > 0 ? maxTokens : 4096));
            return new Request.Builder()
                    .url(url)
                    .header("Content-Type", "application/json")
                    .post(RequestBody.create(payload.toString(), JSON_MEDIA))
                    .build();
        }

        if (PROTO_ANTHROPIC.equals(protocol)) {
            String base = (endpoint != null && !endpoint.trim().isEmpty())
                    ? endpoint.trim().replaceAll("/+$", "")
                    : "https://api.anthropic.com";
            String url = base.endsWith("/messages") ? base : base + "/v1/messages";
            JSONArray content = new JSONArray();
            if (hasImage) {
                content.put(new JSONObject()
                        .put("type", "image")
                        .put("source", new JSONObject()
                                .put("type", "base64")
                                .put("media_type", "image/jpeg")
                                .put("data", base64JpegImage)));
            }
            content.put(new JSONObject().put("type", "text").put("text", userPrompt != null ? userPrompt : ""));
            JSONObject payload = new JSONObject()
                    .put("model", safeModel)
                    .put("max_tokens", maxTokens > 0 ? maxTokens : 4096)
                    .put("temperature", temperature)
                    .put("system", systemPrompt != null ? systemPrompt : "")
                    .put("messages", new JSONArray().put(new JSONObject().put("role", "user").put("content", content)));
            Request.Builder rb = new Request.Builder()
                    .url(url)
                    .header("Content-Type", "application/json")
                    .header("anthropic-version", "2023-06-01")
                    .post(RequestBody.create(payload.toString(), JSON_MEDIA));
            if (!safeKey.isEmpty()) {
                rb.header("x-api-key", safeKey);
            }
            return rb.build();
        }

        // OpenAI-compatible default
        String cleanEp = endpoint != null ? endpoint.trim() : "";
        String url = cleanEp.contains("/chat/completions")
                ? cleanEp
                : cleanEp.replaceAll("/+$", "") + "/chat/completions";
        JSONArray messages = new JSONArray();
        messages.put(new JSONObject().put("role", "system").put("content", systemPrompt != null ? systemPrompt : ""));
        if (hasImage) {
            JSONArray parts = new JSONArray();
            parts.put(new JSONObject().put("type", "text").put("text", userPrompt != null ? userPrompt : ""));
            parts.put(new JSONObject().put("type", "image_url")
                    .put("image_url", new JSONObject().put("url", "data:image/jpeg;base64," + base64JpegImage)));
            messages.put(new JSONObject().put("role", "user").put("content", parts));
        } else {
            messages.put(new JSONObject().put("role", "user").put("content", userPrompt != null ? userPrompt : ""));
        }
        JSONObject payload = new JSONObject()
                .put("model", safeModel)
                .put("temperature", temperature)
                .put("max_tokens", maxTokens > 0 ? maxTokens : 4096)
                .put("stream", false)
                .put("messages", messages);
        Request.Builder rb = new Request.Builder()
                .url(url)
                .header("Content-Type", "application/json")
                .post(RequestBody.create(payload.toString(), JSON_MEDIA));
        if (!safeKey.isEmpty()) {
            rb.header("Authorization", "Bearer " + safeKey);
        }
        return rb.build();
    }

    public static String parseResponse(String protocol, String rawJson) throws IOException, JSONException {
        JSONObject obj = new JSONObject(rawJson != null ? rawJson : "{}");
        if (PROTO_GEMINI.equals(protocol)) {
            JSONArray candidates = obj.optJSONArray("candidates");
            if (candidates == null || candidates.length() == 0) {
                throw new IOException("No candidates returned by Gemini REST API.");
            }
            JSONObject content = candidates.getJSONObject(0).optJSONObject("content");
            JSONArray parts = content != null ? content.optJSONArray("parts") : null;
            if (parts == null || parts.length() == 0) return "";
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < parts.length(); i++) {
                JSONObject p = parts.optJSONObject(i);
                if (p != null && p.has("text")) sb.append(p.optString("text", ""));
            }
            return sb.toString();
        }
        if (PROTO_ANTHROPIC.equals(protocol)) {
            JSONArray content = obj.optJSONArray("content");
            if (content == null || content.length() == 0) {
                throw new IOException("No content blocks returned by Anthropic API.");
            }
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < content.length(); i++) {
                JSONObject b = content.optJSONObject(i);
                if (b != null && "text".equals(b.optString("type"))) {
                    sb.append(b.optString("text", ""));
                }
            }
            return sb.toString();
        }
        JSONArray choices = obj.optJSONArray("choices");
        if (choices == null || choices.length() == 0) {
            throw new IOException("No choices returned by AI provider.");
        }
        JSONObject msg = choices.getJSONObject(0).optJSONObject("message");
        return msg != null ? msg.optString("content", "") : "";
    }
}
