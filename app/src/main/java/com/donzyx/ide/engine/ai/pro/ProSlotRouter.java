package com.donzyx.ide.engine.ai.pro;

import android.content.Context;
import android.content.SharedPreferences;

import com.donzyx.ide.BuildConfig;
import com.donzyx.ide.core.security.KeystoreManager;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okhttp3.ResponseBody;

/**
 * 5-slot role-based router for Pro Mode (architect, coder, reviewer, debugger, failover).
 * Tracks in-memory health/latency per slot and automatically skips unhealthy slots.
 */
public class ProSlotRouter {
    public static final String ROLE_ARCHITECT = "architect";
    public static final String ROLE_CODER = "coder";
    public static final String ROLE_REVIEWER = "reviewer";
    public static final String ROLE_DEBUGGER = "debugger";
    public static final String ROLE_FAILOVER = "failover";

    private static final String PREF_NAME = "donzyx_pro_slots_prefs";
    private static final String KEY_SLOTS = "pro_slots_json";
    private static final int UNHEALTHY_THRESHOLD = 2;
    private static final MediaType JSON_MEDIA = MediaType.get("application/json; charset=utf-8");

    public static class ProSlot {
        public final String role;
        public final String label;
        public final String provider; // openai_compatible | gemini_rest | anthropic
        public final String baseUrl;
        public final String model;
        public final String apiKey;
        public final double temperature;
        public final int maxTokens;
        public final int contextLimitTokens;
        public final boolean enabled;

        public ProSlot(
                String role,
                String label,
                String provider,
                String baseUrl,
                String model,
                String apiKey,
                double temperature,
                int maxTokens,
                int contextLimitTokens,
                boolean enabled
        ) {
            this.role = role != null ? role.toLowerCase(Locale.US) : ROLE_CODER;
            this.label = label != null ? label : this.role;
            this.provider = provider != null ? provider : "openai_compatible";
            this.baseUrl = baseUrl != null ? baseUrl.trim() : "";
            this.model = model != null ? model.trim() : "gemini-3.5-flash-lite";
            this.apiKey = apiKey != null ? apiKey.trim() : "";
            this.temperature = enforceRoleTemperature(this.role, temperature);
            this.maxTokens = maxTokens > 0 ? maxTokens : 4096;
            this.contextLimitTokens = contextLimitTokens > 0 ? contextLimitTokens : 12000;
            this.enabled = enabled;
        }

        public static double enforceRoleTemperature(String role, double requested) {
            if (ROLE_REVIEWER.equalsIgnoreCase(role) || ROLE_DEBUGGER.equalsIgnoreCase(role)) {
                return 0.0;
            }
            if (ROLE_ARCHITECT.equalsIgnoreCase(role)) {
                return 0.2;
            }
            if (ROLE_CODER.equalsIgnoreCase(role)) {
                return 0.1;
            }
            return Math.max(0.0, Math.min(1.0, requested));
        }

        public boolean isUsable() {
            return enabled && !baseUrl.isEmpty() && !model.isEmpty();
        }

        public JSONObject toJsonWithoutSecret() throws JSONException {
            return new JSONObject()
                    .put("role", role)
                    .put("label", label)
                    .put("provider", provider)
                    .put("base_url", baseUrl)
                    .put("model", model)
                    .put("temperature", temperature)
                    .put("max_tokens", maxTokens)
                    .put("context_limit_tokens", contextLimitTokens)
                    .put("enabled", enabled);
        }
    }

    public static class SlotHealth {
        public long lastLatencyMs;
        public long avgLatencyMs;
        public int totalCalls;
        public int consecutiveFailures;
        public String lastError = "";

        public boolean isUnhealthy() {
            return consecutiveFailures >= UNHEALTHY_THRESHOLD;
        }
    }

    public static class SlotCallResult {
        public final String content;
        public final String slotUsedLabel;
        public final String roleUsed;
        public final long latencyMs;

        public SlotCallResult(String content, String slotUsedLabel, String roleUsed, long latencyMs) {
            this.content = content;
            this.slotUsedLabel = slotUsedLabel;
            this.roleUsed = roleUsed;
            this.latencyMs = latencyMs;
        }
    }

    private final SharedPreferences prefs;
    private final KeystoreManager keystore;
    private final OkHttpClient client;
    private final Map<String, SlotHealth> healthMap = new ConcurrentHashMap<>();

    public ProSlotRouter(Context context, KeystoreManager keystore, OkHttpClient client) {
        this.prefs = context.getApplicationContext().getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        this.keystore = keystore;
        this.client = client;
        ensureDefaults();
    }

    private synchronized void ensureDefaults() {
        if (prefs.contains(KEY_SLOTS)) return;
        JSONArray defaults = new JSONArray();
        try {
            defaults.put(defaultSlotJson(ROLE_ARCHITECT, "Architect (Planner)", "https://generativelanguage.googleapis.com/v1beta/openai/chat/completions", "gemini-3.5-flash-lite", 0.2, 4096, 14000, true));
            defaults.put(defaultSlotJson(ROLE_CODER, "Senior Coder", "https://generativelanguage.googleapis.com/v1beta/openai/chat/completions", "gemini-3.5-flash-lite", 0.1, 4096, 14000, true));
            defaults.put(defaultSlotJson(ROLE_REVIEWER, "Pre-Apply Reviewer", "https://generativelanguage.googleapis.com/v1beta/openai/chat/completions", "gemini-3.5-flash-lite", 0.0, 2048, 12000, true));
            defaults.put(defaultSlotJson(ROLE_DEBUGGER, "Deep Debugger (Auto-Fix)", "https://generativelanguage.googleapis.com/v1beta/openai/chat/completions", "gemini-3.5-flash-lite", 0.0, 4096, 14000, true));
            defaults.put(defaultSlotJson(ROLE_FAILOVER, "Failover Backup", "https://api.groq.com/openai/v1/chat/completions", "llama-3.3-70b-versatile", 0.1, 4096, 12000, false));
        } catch (JSONException ignored) {
        }
        prefs.edit().putString(KEY_SLOTS, defaults.toString()).apply();
    }

    private JSONObject defaultSlotJson(String role, String label, String url, String model, double temp, int maxTok, int ctxTok, boolean enabled) throws JSONException {
        return new JSONObject()
                .put("role", role)
                .put("label", label)
                .put("provider", "openai_compatible")
                .put("base_url", url)
                .put("model", model)
                .put("temperature", temp)
                .put("max_tokens", maxTok)
                .put("context_limit_tokens", ctxTok)
                .put("enabled", enabled);
    }

    public List<ProSlot> getAllSlots() {
        String raw = prefs.getString(KEY_SLOTS, "[]");
        List<ProSlot> out = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(raw != null ? raw : "[]");
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                String role = o.optString("role", ROLE_CODER);
                String key = keystore.getString(secretKey(role), "");
                out.add(new ProSlot(
                        role,
                        o.optString("label", role),
                        o.optString("provider", "openai_compatible"),
                        o.optString("base_url", ""),
                        o.optString("model", "gemini-3.5-flash-lite"),
                        key != null ? key : "",
                        o.optDouble("temperature", 0.1),
                        o.optInt("max_tokens", 4096),
                        o.optInt("context_limit_tokens", 12000),
                        o.optBoolean("enabled", false)
                ));
            }
        } catch (JSONException ignored) {
            return Collections.emptyList();
        }
        return out;
    }

    public synchronized void saveSlot(ProSlot updated) {
        List<ProSlot> slots = new ArrayList<>(getAllSlots());
        boolean replaced = false;
        ProSlot clean = new ProSlot(
                updated.role, updated.label, updated.provider, updated.baseUrl, updated.model,
                updated.apiKey, updated.temperature, updated.maxTokens, updated.contextLimitTokens, updated.enabled
        );
        for (int i = 0; i < slots.size(); i++) {
            if (slots.get(i).role.equalsIgnoreCase(clean.role)) {
                slots.set(i, clean);
                replaced = true;
                break;
            }
        }
        if (!replaced) slots.add(clean);
        JSONArray arr = new JSONArray();
        for (ProSlot s : slots) {
            try {
                arr.put(s.toJsonWithoutSecret());
            } catch (JSONException ignored) {
            }
        }
        prefs.edit().putString(KEY_SLOTS, arr.toString()).apply();
        if (clean.apiKey.isEmpty()) {
            keystore.remove(secretKey(clean.role));
        } else {
            keystore.putString(secretKey(clean.role), clean.apiKey);
        }
        // Reset health on manual reconfiguration
        healthMap.remove(clean.role);
    }

    public SlotHealth getHealth(String role) {
        SlotHealth h = healthMap.get(role.toLowerCase(Locale.US));
        return h != null ? h : new SlotHealth();
    }

    public ProSlot resolveSlot(String preferredRole, boolean forceFailover) {
        List<ProSlot> slots = getAllSlots();
        ProSlot failover = findByRole(slots, ROLE_FAILOVER);
        if (forceFailover && failover != null && failover.isUsable()) {
            return failover;
        }
        ProSlot primary = findByRole(slots, preferredRole);
        if (primary != null && primary.isUsable() && !getHealth(primary.role).isUnhealthy()) {
            return primary;
        }
        if (failover != null && failover.isUsable() && !getHealth(failover.role).isUnhealthy()) {
            return failover;
        }
        for (ProSlot s : slots) {
            if (s.isUsable() && !getHealth(s.role).isUnhealthy()) {
                return s;
            }
        }
        return primary != null ? primary : new ProSlot(
                preferredRole, "Pro Relay Fallback", "openai_compatible",
                BuildConfig.FREE_RELAY_URL, "gemini-3.5-flash-lite", "",
                0.1, 4096, 12000, true
        );
    }

    public SlotCallResult executeRoleCall(
            String role,
            String systemPrompt,
            String userPrompt,
            boolean forceFailover
    ) throws IOException, JSONException {
        ProSlot chosen = resolveSlot(role, forceFailover);
        try {
            return invokeSlot(chosen, systemPrompt, userPrompt);
        } catch (IOException | JSONException firstErr) {
            recordFailure(chosen.role, firstErr.getMessage());
            ProSlot backup = findByRole(getAllSlots(), ROLE_FAILOVER);
            if (backup != null && backup.isUsable() && !backup.role.equals(chosen.role)) {
                try {
                    return invokeSlot(backup, systemPrompt, userPrompt);
                } catch (IOException | JSONException backupErr) {
                    recordFailure(backup.role, backupErr.getMessage());
                    throw backupErr;
                }
            }
            throw firstErr;
        }
    }

    private SlotCallResult invokeSlot(ProSlot slot, String systemPrompt, String userPrompt) throws IOException, JSONException {
        String endpoint = slot.baseUrl;
        String apiKey = slot.apiKey;
        String model = slot.model;
        if (apiKey == null || apiKey.isEmpty()) {
            String relayOverride = keystore.getString(KeystoreManager.KEY_FREE_RELAY_URL, "");
            endpoint = (relayOverride != null && !relayOverride.trim().isEmpty())
                    ? relayOverride.trim()
                    : BuildConfig.FREE_RELAY_URL;
            apiKey = keystore.getString(KeystoreManager.KEY_SESSION_TOKEN, "");
            if (model == null || model.isEmpty()) {
                model = "gemini-3.5-flash-lite";
            }
        }

        String url = endpoint.contains("/chat/completions")
                ? endpoint
                : endpoint.replaceAll("/+$", "") + "/chat/completions";

        JSONArray messages = new JSONArray();
        messages.put(new JSONObject().put("role", "system").put("content", systemPrompt));
        messages.put(new JSONObject().put("role", "user").put("content", userPrompt));

        JSONObject body = new JSONObject()
                .put("model", model)
                .put("temperature", slot.temperature)
                .put("max_tokens", slot.maxTokens)
                .put("stream", false)
                .put("messages", messages);

        Request.Builder rb = new Request.Builder()
                .url(url)
                .header("Content-Type", "application/json")
                .post(RequestBody.create(body.toString(), JSON_MEDIA));
        if (apiKey != null && !apiKey.trim().isEmpty()) {
            rb.header("Authorization", "Bearer " + apiKey.trim());
        }

        long start = System.currentTimeMillis();
        try (Response resp = client.newCall(rb.build()).execute()) {
            long latency = System.currentTimeMillis() - start;
            ResponseBody respBody = resp.body();
            String raw = respBody != null ? respBody.string() : "";
            if (!resp.isSuccessful()) {
                String msg = "HTTP " + resp.code() + ": " + raw.substring(0, Math.min(raw.length(), 220));
                if (resp.code() == 429 || resp.code() >= 500) {
                    recordFailure(slot.role, msg);
                }
                throw new IOException(msg);
            }
            JSONObject obj = new JSONObject(raw);
            JSONArray choices = obj.optJSONArray("choices");
            if (choices == null || choices.length() == 0) {
                throw new IOException("No choices returned by " + slot.label);
            }
            JSONObject message = choices.getJSONObject(0).optJSONObject("message");
            String text = message != null ? message.optString("content", "") : "";
            recordSuccess(slot.role, latency);
            return new SlotCallResult(text, slot.label, slot.role, latency);
        }
    }

    private void recordSuccess(String role, long latencyMs) {
        SlotHealth h = healthMap.computeIfAbsent(role.toLowerCase(Locale.US), k -> new SlotHealth());
        h.lastLatencyMs = latencyMs;
        h.totalCalls++;
        h.avgLatencyMs = h.totalCalls == 1 ? latencyMs : ((h.avgLatencyMs * (h.totalCalls - 1)) + latencyMs) / h.totalCalls;
        h.consecutiveFailures = 0;
        h.lastError = "";
    }

    private void recordFailure(String role, String err) {
        SlotHealth h = healthMap.computeIfAbsent(role.toLowerCase(Locale.US), k -> new SlotHealth());
        h.consecutiveFailures++;
        h.lastError = err != null ? err : "Unknown failure";
    }

    private ProSlot findByRole(List<ProSlot> list, String role) {
        for (ProSlot s : list) {
            if (s.role.equalsIgnoreCase(role)) return s;
        }
        return null;
    }

    private String secretKey(String role) {
        return "pro_slot_api_key_" + role.toLowerCase(Locale.US);
    }
}
