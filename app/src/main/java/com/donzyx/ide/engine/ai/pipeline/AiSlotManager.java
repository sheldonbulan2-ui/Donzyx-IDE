package com.donzyx.ide.engine.ai.pipeline;

import android.content.Context;
import android.content.SharedPreferences;

import com.donzyx.ide.core.security.KeystoreManager;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Manages multi-slot AI provider configs (slot_1 Primary Coding, slot_2 Fallback / Auto-Fix).
 * Seeds defaults from assets/ai_slots.json on first launch and persists user edits safely.
 * Enforces deterministic temperatures: 0.1 for code_gen, 0.0 for auto_fix.
 */
public class AiSlotManager {
    private static final String PREF_NAME = "donzyx_ai_slots_prefs";
    private static final String KEY_SLOTS_JSON = "slots_config_json";
    private static final String KEY_ACTIVE_SLOT = "active_slot_id";
    private static final String KEY_AUTO_FALLBACK = "auto_fallback";
    private static final String ASSET_FILE = "ai_slots.json";

    public static class AiSlot {
        public final String id;
        public final String name;
        public final String role; // "code_gen" | "auto_fix"
        public final String provider;
        public final String baseUrl;
        public final String model;
        public final String apiKey;
        public final double temperature;
        public final int maxTokens;
        public final boolean enabled;

        public AiSlot(
                String id,
                String name,
                String role,
                String provider,
                String baseUrl,
                String model,
                String apiKey,
                double temperature,
                int maxTokens,
                boolean enabled
        ) {
            this.id = id != null ? id : "slot_1";
            this.name = name != null ? name : this.id;
            this.role = role != null ? role : "code_gen";
            this.provider = provider != null ? provider : "openai_compatible";
            this.baseUrl = baseUrl != null ? baseUrl.trim() : "";
            this.model = model != null ? model.trim() : "";
            this.apiKey = apiKey != null ? apiKey.trim() : "";
            this.temperature = enforceTemperature(this.role, temperature);
            this.maxTokens = maxTokens > 0 ? maxTokens : 4096;
            this.enabled = enabled;
        }

        public static double enforceTemperature(String role, double requested) {
            if ("auto_fix".equalsIgnoreCase(role)) {
                return 0.0;
            }
            if ("code_gen".equalsIgnoreCase(role)) {
                return 0.1;
            }
            return Math.max(0.0, Math.min(1.0, requested));
        }

        public boolean isConfigured() {
            return enabled && !baseUrl.isEmpty() && !model.isEmpty();
        }

        public JSONObject toJsonWithoutSecret() throws JSONException {
            JSONObject obj = new JSONObject();
            obj.put("id", id);
            obj.put("name", name);
            obj.put("role", role);
            obj.put("provider", provider);
            obj.put("base_url", baseUrl);
            obj.put("model", model);
            obj.put("temperature", temperature);
            obj.put("max_tokens", maxTokens);
            obj.put("enabled", enabled);
            return obj;
        }
    }

    private final Context context;
    private final SharedPreferences prefs;
    private final KeystoreManager keystore;

    public AiSlotManager(Context context, KeystoreManager keystore) {
        this.context = context.getApplicationContext();
        this.prefs = this.context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        this.keystore = keystore;
        ensureSeeded();
    }

    private synchronized void ensureSeeded() {
        if (prefs.contains(KEY_SLOTS_JSON)) {
            return;
        }
        String raw = readAssetString(ASSET_FILE);
        if (raw.isEmpty()) {
            raw = defaultFallbackJson();
        }
        try {
            JSONObject root = new JSONObject(raw);
            String activeId = root.optString("active_slot_id", "slot_1");
            boolean autoFb = root.optBoolean("auto_fallback", true);
            JSONArray arr = root.optJSONArray("slots");
            prefs.edit()
                    .putString(KEY_ACTIVE_SLOT, activeId)
                    .putBoolean(KEY_AUTO_FALLBACK, autoFb)
                    .putString(KEY_SLOTS_JSON, arr != null ? arr.toString() : "[]")
                    .apply();
        } catch (JSONException e) {
            prefs.edit()
                    .putString(KEY_ACTIVE_SLOT, "slot_1")
                    .putBoolean(KEY_AUTO_FALLBACK, true)
                    .putString(KEY_SLOTS_JSON, "[]")
                    .apply();
        }
    }

    public List<AiSlot> getAllSlots() {
        String raw = prefs.getString(KEY_SLOTS_JSON, "[]");
        List<AiSlot> out = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(raw != null ? raw : "[]");
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                String id = o.optString("id", "slot_" + (i + 1));
                String role = o.optString("role", i == 1 ? "auto_fix" : "code_gen");
                String key = keystore.getString(secretKeyName(id), "");
                double temp = AiSlot.enforceTemperature(role, o.optDouble("temperature", "auto_fix".equals(role) ? 0.0 : 0.1));
                out.add(new AiSlot(
                        id,
                        o.optString("name", id),
                        role,
                        o.optString("provider", "openai_compatible"),
                        o.optString("base_url", ""),
                        o.optString("model", ""),
                        key != null ? key : "",
                        temp,
                        o.optInt("max_tokens", 4096),
                        o.optBoolean("enabled", i == 0)
                ));
            }
        } catch (JSONException ignored) {
            return Collections.emptyList();
        }
        return out;
    }

    public String getActiveSlotId() {
        return prefs.getString(KEY_ACTIVE_SLOT, "slot_1");
    }

    public void setActiveSlot(String id) {
        if (id == null || id.trim().isEmpty()) return;
        prefs.edit().putString(KEY_ACTIVE_SLOT, id.trim()).apply();
    }

    public boolean isAutoFallbackEnabled() {
        return prefs.getBoolean(KEY_AUTO_FALLBACK, true);
    }

    public void setAutoFallbackEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_AUTO_FALLBACK, enabled).apply();
    }

    public AiSlot getActiveSlot() {
        List<AiSlot> slots = getAllSlots();
        String activeId = getActiveSlotId();
        for (AiSlot s : slots) {
            if (s.id.equals(activeId)) {
                return s;
            }
        }
        if (!slots.isEmpty()) {
            return slots.get(0);
        }
        return new AiSlot(
                "slot_1",
                "Slot 1 (Primary Coding)",
                "code_gen",
                "openai_compatible",
                "https://generativelanguage.googleapis.com/v1beta/openai/chat/completions",
                "gemini-3.5-flash-lite",
                "",
                0.1,
                4096,
                true
        );
    }

    public AiSlot getFallbackSlot() {
        if (!isAutoFallbackEnabled()) return null;
        String activeId = getActiveSlotId();
        List<AiSlot> slots = getAllSlots();
        for (AiSlot s : slots) {
            if (!s.id.equals(activeId) && s.isConfigured()) {
                return s;
            }
        }
        return null;
    }

    public AiSlot getSlotForRole(String role) {
        List<AiSlot> slots = getAllSlots();
        for (AiSlot s : slots) {
            if (s.role.equalsIgnoreCase(role) && s.isConfigured()) {
                return s;
            }
        }
        return getActiveSlot();
    }

    public synchronized void saveSlot(AiSlot updated) {
        List<AiSlot> slots = new ArrayList<>(getAllSlots());
        boolean replaced = false;
        AiSlot normalized = new AiSlot(
                updated.id,
                updated.name,
                updated.role,
                updated.provider,
                updated.baseUrl,
                updated.model,
                updated.apiKey,
                AiSlot.enforceTemperature(updated.role, updated.temperature),
                updated.maxTokens,
                updated.enabled
        );
        for (int i = 0; i < slots.size(); i++) {
            if (slots.get(i).id.equals(normalized.id)) {
                slots.set(i, normalized);
                replaced = true;
                break;
            }
        }
        if (!replaced) {
            slots.add(normalized);
        }
        JSONArray arr = new JSONArray();
        for (AiSlot s : slots) {
            try {
                arr.put(s.toJsonWithoutSecret());
            } catch (JSONException ignored) {
            }
        }
        prefs.edit().putString(KEY_SLOTS_JSON, arr.toString()).apply();
        if (normalized.apiKey.isEmpty()) {
            keystore.remove(secretKeyName(normalized.id));
        } else {
            keystore.putString(secretKeyName(normalized.id), normalized.apiKey);
        }
    }

    public String loadSystemPrompt() {
        return readAssetString("system_prompt.txt");
    }

    public String readAssetString(String assetPath) {
        try (InputStream is = context.getAssets().open(assetPath);
             BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = br.readLine()) != null) {
                sb.append(line).append('\n');
            }
            return sb.toString().trim();
        } catch (IOException e) {
            return "";
        }
    }

    private String secretKeyName(String slotId) {
        return "ai_slot_api_key_" + slotId;
    }

    private String defaultFallbackJson() {
        return "{\"active_slot_id\":\"slot_1\",\"auto_fallback\":true,\"slots\":[" +
                "{\"id\":\"slot_1\",\"name\":\"Slot 1 (Primary Coding)\",\"role\":\"code_gen\",\"provider\":\"openai_compatible\",\"base_url\":\"https://generativelanguage.googleapis.com/v1beta/openai/chat/completions\",\"model\":\"gemini-3.5-flash-lite\",\"temperature\":0.1,\"max_tokens\":4096,\"enabled\":true}," +
                "{\"id\":\"slot_2\",\"name\":\"Slot 2 (Fallback / Auto-Fix)\",\"role\":\"auto_fix\",\"provider\":\"openai_compatible\",\"base_url\":\"https://api.groq.com/openai/v1/chat/completions\",\"model\":\"llama-3.3-70b-versatile\",\"temperature\":0.0,\"max_tokens\":4096,\"enabled\":false}" +
                "]}";
    }
}
