package com.donzyx.ide.engine.ai.pipeline;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import com.donzyx.ide.BuildConfig;
import com.donzyx.ide.core.security.KeystoreManager;
import com.donzyx.ide.core.security.PathSandbox;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okhttp3.ResponseBody;

/**
 * Runs single-file code generation & Quality Auto-Fix with a strict 3-attempt retry loop:
 * 1) Injects hidden system_prompt.txt + project tree/config/target + RAG snippets
 * 2) Calls active slot (or falls back to Donzyx Free Relay when slot API key is blank)
 * 3) Validates with StrictOutputParser (reties once; falls back to slot_2 auto_fix if enabled)
 * 4) Writes valid complete code safely inside PathSandbox and saves in-memory backup for Undo
 * 5) Scans build/terminal logs against assets/error_fixes.json and runs targeted fixes at temp 0.0
 */
public class AiAutoFixRunner {
    private static final int MAX_ATTEMPTS = 3;
    private static final MediaType JSON_MEDIA = MediaType.get("application/json; charset=utf-8");

    public interface Callback {
        void onProgress(int attempt, int maxAttempts, String slotName, String statusMessage, List<String> checklistSteps, int activeStepIndex);
        void onSuccess(String filePath, String summary, String previousContent, String newContent, String slotUsed, int attemptsUsed);
        void onFailure(String lastError, int attemptsUsed);
    }

    private final Context context;
    private final AiSlotManager slotManager;
    private final ProjectContextInjector contextInjector;
    private final KeystoreManager keystore;
    private final OkHttpClient client;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private volatile String lastUndoPath = "";
    private volatile String lastUndoContent = null;
    private volatile File lastUndoProjectRoot = null;

    public AiAutoFixRunner(
            Context context,
            AiSlotManager slotManager,
            ProjectContextInjector contextInjector,
            KeystoreManager keystore,
            OkHttpClient client
    ) {
        this.context = context.getApplicationContext();
        this.slotManager = slotManager;
        this.contextInjector = contextInjector;
        this.keystore = keystore;
        this.client = client;
    }

    public boolean canUndo() {
        return lastUndoContent != null && lastUndoProjectRoot != null && !lastUndoPath.isEmpty();
    }

    public String getLastUndoPath() {
        return lastUndoPath;
    }

    public boolean undoLastEdit() {
        if (!canUndo()) return false;
        try {
            File target = PathSandbox.INSTANCE.resolveSafe(lastUndoProjectRoot, lastUndoPath);
            writeFileUtf8(target, lastUndoContent);
            lastUndoContent = null;
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    public String lookupErrorHint(String errorLog) {
        if (errorLog == null || errorLog.trim().isEmpty()) return "";
        String raw = readAsset("error_fixes.json");
        if (raw.isEmpty()) return "";
        try {
            JSONObject dict = new JSONObject(raw);
            StringBuilder hints = new StringBuilder();
            Iterator<String> keys = dict.keys();
            while (keys.hasNext()) {
                String k = keys.next();
                if (errorLog.toLowerCase().contains(k.toLowerCase())) {
                    hints.append("- ").append(k).append(": ").append(dict.optString(k)).append('\n');
                }
            }
            return hints.toString().trim();
        } catch (JSONException e) {
            return "";
        }
    }

    public void runAutoFixFromLog(
            File projectRoot,
            String targetRelativePath,
            String errorLog,
            Callback callback
    ) {
        String hint = lookupErrorHint(errorLog);
        StringBuilder task = new StringBuilder();
        task.append("Fix the build/runtime error in the target file and return the complete fixed file.\n\n");
        task.append("### ERROR LOG\n```\n").append(truncate(errorLog, 3000)).append("\n```\n");
        if (!hint.isEmpty()) {
            task.append("\n### KNOWN FIX HINTS\n").append(hint).append('\n');
        }
        executePipeline(projectRoot, targetRelativePath, task.toString(), false, true, callback);
    }

    public void runSingleFileEdit(
            File projectRoot,
            String targetRelativePath,
            String userInstruction,
            boolean isNewFile,
            Callback callback
    ) {
        executePipeline(projectRoot, targetRelativePath, userInstruction, isNewFile, false, callback);
    }

    private void executePipeline(
            File projectRoot,
            String targetRelativePath,
            String taskText,
            boolean isNewFile,
            boolean preferAutoFixRole,
            Callback callback
    ) {
        executor.execute(() -> {
            List<String> steps = new ArrayList<>();
            steps.add("Inject project context & RAG snippets");
            steps.add("Generate complete file (Attempt 1/3)");
            steps.add("Validate Quality Gate (<file_edit> & no TODOs)");
            steps.add("Apply safe edit & save Undo snapshot");

            postProgress(callback, 1, MAX_ATTEMPTS, "Context Injector", "Building context...", steps, 0);

            ProjectContextInjector.InjectedPayload payload =
                    contextInjector.buildPayload(projectRoot, targetRelativePath, taskText, isNewFile);

            AiSlotManager.AiSlot primary = preferAutoFixRole
                    ? slotManager.getSlotForRole("auto_fix")
                    : slotManager.getActiveSlot();
            AiSlotManager.AiSlot fallback = slotManager.getFallbackSlot();

            String lastFailure = "Unknown error";
            String feedback = "";

            for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
                boolean useFallback = (attempt == MAX_ATTEMPTS && fallback != null && !fallback.id.equals(primary.id));
                AiSlotManager.AiSlot active = useFallback ? fallback : primary;
                double temp = preferAutoFixRole || "auto_fix".equalsIgnoreCase(active.role) ? 0.0 : active.temperature;

                steps.set(1, useFallback
                        ? "Fallback to " + active.name + " (Attempt " + attempt + "/3)"
                        : "Generate complete file (Attempt " + attempt + "/3)");
                postProgress(
                        callback,
                        attempt,
                        MAX_ATTEMPTS,
                        active.name,
                        useFallback ? "Fallback to " + active.name : "Attempt " + attempt + "/" + MAX_ATTEMPTS,
                        steps,
                        1
                );

                String userPrompt = feedback.isEmpty()
                        ? payload.userPrompt
                        : payload.userPrompt + "\n\n### PREVIOUS OUTPUT REJECTED BY QUALITY GATE\n" + feedback +
                        "\nFix that strictly and return the ENTIRE complete file wrapped in <file_edit path=\"...\">...</file_edit> and <summary>...</summary>.";

                String rawReply;
                try {
                    rawReply = callSlot(active, payload.systemPrompt, userPrompt, temp);
                } catch (Exception netErr) {
                    lastFailure = active.name + " request failed: " + netErr.getMessage();
                    feedback = "Network/API error on prior attempt.";
                    continue;
                }

                postProgress(callback, attempt, MAX_ATTEMPTS, active.name, "Validating Quality Gate...", steps, 2);
                StrictOutputParser.ParseResult parsed = StrictOutputParser.parseAndValidate(rawReply);
                if (!parsed.valid) {
                    lastFailure = parsed.failureReason;
                    feedback = parsed.failureReason;
                    continue;
                }

                String finalRelPath = parsed.path.isEmpty() ? targetRelativePath : parsed.path;
                postProgress(callback, attempt, MAX_ATTEMPTS, active.name, "Applying edit safely...", steps, 3);
                try {
                    File safeTarget = PathSandbox.INSTANCE.resolveSafe(projectRoot, finalRelPath);
                    String prevContent = safeTarget.exists() ? readFileUtf8(safeTarget) : "";
                    writeFileUtf8(safeTarget, parsed.code);
                    lastUndoProjectRoot = projectRoot;
                    lastUndoPath = finalRelPath;
                    lastUndoContent = prevContent;
                    final int usedAttempts = attempt;
                    final String usedSlot = active.name;
                    mainHandler.post(() -> callback.onSuccess(finalRelPath, parsed.summary, prevContent, parsed.code, usedSlot, usedAttempts));
                    return;
                } catch (Exception ioErr) {
                    lastFailure = "Failed writing " + finalRelPath + ": " + ioErr.getMessage();
                    break;
                }
            }

            final String errFinal = lastFailure;
            mainHandler.post(() -> callback.onFailure(errFinal, MAX_ATTEMPTS));
        });
    }

    private String callSlot(AiSlotManager.AiSlot slot, String systemPrompt, String userPrompt, double temperature) throws IOException, JSONException {
        // Seamless built-in fallback: if user hasn't entered a custom BYOK key for this slot,
        // route automatically through Donzyx Free Relay using the logged-in user session JWT.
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
                .put("temperature", temperature)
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

        try (Response resp = client.newCall(rb.build()).execute()) {
            ResponseBody rbBody = resp.body();
            String raw = rbBody != null ? rbBody.string() : "";
            if (!resp.isSuccessful()) {
                throw new IOException("HTTP " + resp.code() + ": " + truncate(raw, 220));
            }
            JSONObject obj = new JSONObject(raw);
            JSONArray choices = obj.optJSONArray("choices");
            if (choices == null || choices.length() == 0) {
                throw new IOException("No choices returned by AI provider.");
            }
            JSONObject msg = choices.getJSONObject(0).optJSONObject("message");
            return msg != null ? msg.optString("content", "") : "";
        }
    }

    private void postProgress(Callback cb, int attempt, int maxAttempts, String slotName, String status, List<String> steps, int activeIdx) {
        List<String> copy = new ArrayList<>(steps);
        mainHandler.post(() -> cb.onProgress(attempt, maxAttempts, slotName, status, copy, activeIdx));
    }

    private String readAsset(String path) {
        try (InputStream is = context.getAssets().open(path);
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

    private String readFileUtf8(File file) throws IOException {
        try (InputStream is = new java.io.FileInputStream(file);
             BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
            StringBuilder sb = new StringBuilder();
            char[] buf = new char[2048];
            int n;
            while ((n = br.read(buf)) != -1) {
                sb.append(buf, 0, n);
            }
            return sb.toString();
        }
    }

    private void writeFileUtf8(File file, String content) throws IOException {
        File parent = file.getParentFile();
        if (parent != null && !parent.exists()) {
            parent.mkdirs();
        }
        try (OutputStreamWriter writer = new OutputStreamWriter(new FileOutputStream(file), StandardCharsets.UTF_8)) {
            writer.write(content);
        }
    }

    private String truncate(String s, int max) {
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(s.length() - max);
    }
}
