package com.donzyx.ide.engine.phonecontrol;

import android.content.Context;

import com.donzyx.ide.BuildConfig;
import com.donzyx.ide.core.security.KeystoreManager;
import com.donzyx.ide.engine.ai.pipeline.MultiProtocolAiClient;
import com.donzyx.ide.engine.ai.pro.ProModeLockManager;
import com.donzyx.ide.engine.ai.pro.ProSlotRouter;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okhttp3.ResponseBody;

/**
 * Real-time Phone Control vision + UI-tree agent loop.
 * Strictly gated behind ProModeLockManager.canRunProMode() && OverlayThemePrefs.isPhoneControlEnabled().
 * Enforces ZERO retention: clears ephemeral screenshot Base64 and UI tree buffers immediately after each step.
 */
public class PhoneControlAgentLoop {
    private static final int MAX_STEPS = 20;
    private static final MediaType JSON_MEDIA = MediaType.get("application/json; charset=utf-8");

    public static class ParsedAction {
        public final String thought;
        public final String hudText;
        public final int[] highlightBounds;
        public final boolean isSensitive;
        public final String sensitiveReason;
        public final String type;
        public final int x;
        public final int y;
        public final int x2;
        public final int y2;
        public final int durationMs;
        public final String text;
        public final int keyCode;
        public final String packageName;
        public final String message;

        public ParsedAction(
                String thought,
                String hudText,
                int[] highlightBounds,
                boolean isSensitive,
                String sensitiveReason,
                String type,
                int x,
                int y,
                int x2,
                int y2,
                int durationMs,
                String text,
                int keyCode,
                String packageName,
                String message
        ) {
            this.thought = thought;
            this.hudText = hudText;
            this.highlightBounds = highlightBounds;
            this.isSensitive = isSensitive;
            this.sensitiveReason = sensitiveReason;
            this.type = type;
            this.x = x;
            this.y = y;
            this.x2 = x2;
            this.y2 = y2;
            this.durationMs = durationMs;
            this.text = text;
            this.keyCode = keyCode;
            this.packageName = packageName;
            this.message = message;
        }
    }

    private final Context context;
    private final ProModeLockManager lockManager;
    private final OverlayThemePrefs themePrefs;
    private final ProSlotRouter slotRouter;
    private final KeystoreManager keystore;
    private final OkHttpClient client;
    private final RealTouchEngine touchEngine;
    private final ScreenVisionCaptureManager captureManager;
    private final VoiceTextControlManager voiceTextManager;
    private final PhoneControlOverlayManager overlayManager;

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final AtomicBoolean running = new AtomicBoolean(false);
    private final AtomicBoolean paused = new AtomicBoolean(false);
    private final AtomicBoolean stopRequested = new AtomicBoolean(false);

    public PhoneControlAgentLoop(
            Context context,
            ProModeLockManager lockManager,
            OverlayThemePrefs themePrefs,
            ProSlotRouter slotRouter,
            KeystoreManager keystore,
            OkHttpClient client,
            RealTouchEngine touchEngine,
            ScreenVisionCaptureManager captureManager,
            VoiceTextControlManager voiceTextManager,
            PhoneControlOverlayManager overlayManager
    ) {
        this.context = context.getApplicationContext();
        this.lockManager = lockManager;
        this.themePrefs = themePrefs;
        this.slotRouter = slotRouter;
        this.keystore = keystore;
        this.client = client;
        this.touchEngine = touchEngine;
        this.captureManager = captureManager;
        this.voiceTextManager = voiceTextManager;
        this.overlayManager = overlayManager;
    }

    public boolean isRunning() {
        return running.get();
    }

    public boolean isPaused() {
        return paused.get();
    }

    public void setPaused(boolean wantPaused) {
        paused.set(wantPaused);
        overlayManager.setGlowState(wantPaused ? EdgeGlowOverlayView.GlowState.PAUSED : EdgeGlowOverlayView.GlowState.ACTIVE);
        if (wantPaused) {
            overlayManager.showHudAndHighlight("Paused • User Takeover Active", null);
        }
    }

    public void stopImmediately() {
        stopRequested.set(true);
        running.set(false);
        paused.set(false);
        voiceTextManager.stopListening();
        voiceTextManager.clearQueue();
        overlayManager.hideAll();
    }

    public void startGoal(String initialGoal) {
        if (!lockManager.canRunProMode() || !themePrefs.isPhoneControlEnabled()) {
            overlayManager.showHudAndHighlight("Phone Control is locked or turned OFF.", null);
            return;
        }
        stopRequested.set(false);
        paused.set(false);
        if (running.getAndSet(true)) {
            voiceTextManager.submitTextInstruction(initialGoal);
            return;
        }
        executor.execute(() -> runLoop(initialGoal != null ? initialGoal.trim() : ""));
    }

    private void runLoop(String initialGoal) {
        String activeGoal = initialGoal;
        String systemPrompt = readAsset("pro/phone_control_prompt.txt");
        overlayManager.setGlowState(EdgeGlowOverlayView.GlowState.ACTIVE);

        try {
            for (int step = 1; step <= MAX_STEPS && !stopRequested.get(); step++) {
                // Drain mid-task voice/text steering immediately
                String steer = voiceTextManager.pollPendingInstruction();
                if (steer != null && !steer.isEmpty()) {
                    activeGoal = steer;
                    overlayManager.showHudAndHighlight("Steering: " + steer, null);
                }

                while (paused.get() && !stopRequested.get()) {
                    Thread.sleep(200L);
                }
                if (stopRequested.get()) break;

                overlayManager.showHudAndHighlight("Step " + step + "/" + MAX_STEPS + ": Observing screen...", null);
                ScreenVisionCaptureManager.ScreenSnapshot snap = captureManager.captureEphemeral();
                try {
                    String rawReply = callVisionSlot(systemPrompt, activeGoal, snap);
                    ParsedAction parsed = parseActionJson(rawReply);
                    if (parsed == null) {
                        overlayManager.showHudAndHighlight("Could not parse AI action; waiting...", null);
                        Thread.sleep(500L);
                        continue;
                    }

                    // Safety Gate before ANY sensitive action
                    SafetyGuard.SafetyCheckResult check = SafetyGuard.evaluate(
                            parsed.isSensitive,
                            parsed.sensitiveReason,
                            parsed.type,
                            parsed.text,
                            parsed.hudText,
                            snap.uiTreeJson
                    );
                    if (check.requiresConfirmation && themePrefs.isConfirmSensitiveActions()) {
                        overlayManager.showHudAndHighlight("Waiting for Safety Confirmation", parsed.highlightBounds);
                        boolean approved = awaitUserConfirmation(check.reason, parsed.type + " " + parsed.hudText);
                        if (!approved || stopRequested.get()) {
                            stopImmediately();
                            break;
                        }
                    }

                    overlayManager.showHudAndHighlight(
                            parsed.hudText.isEmpty() ? ("Step " + step + ": " + parsed.type) : parsed.hudText,
                            parsed.highlightBounds
                    );

                    boolean done = executeAction(parsed);
                    if (done) {
                        overlayManager.showHudAndHighlight(parsed.message.isEmpty() ? "Task completed." : parsed.message, null);
                        Thread.sleep(900L);
                        break;
                    }
                } finally {
                    // Strict Zero-Retention cleanup immediately after every step
                    snap.clear();
                }

                Thread.sleep(650L);
            }
        } catch (Exception err) {
            overlayManager.showHudAndHighlight("Phone Control error: " + err.getMessage(), null);
        } finally {
            running.set(false);
        }
    }

    private boolean executeAction(ParsedAction a) throws InterruptedException {
        switch (a.type.toLowerCase(Locale.US)) {
            case "tap":
                overlayManager.animateTap(a.x, a.y);
                touchEngine.tapSync(a.x, a.y);
                return false;
            case "long_press":
                overlayManager.animateTap(a.x, a.y);
                touchEngine.longPressSync(a.x, a.y, a.durationMs);
                return false;
            case "swipe":
                overlayManager.animateTap(a.x, a.y);
                touchEngine.swipeSync(a.x, a.y, a.x2, a.y2, a.durationMs);
                return false;
            case "type":
                touchEngine.typeTextSync(a.text);
                return false;
            case "key":
                touchEngine.pressKeySync(a.keyCode);
                return false;
            case "launch_app":
                touchEngine.launchAppSync(a.packageName);
                return false;
            case "annotate":
                overlayManager.showHudAndHighlight(a.message.isEmpty() ? a.hudText : a.message, a.highlightBounds);
                Thread.sleep(1000L);
                return false;
            case "wait":
                Thread.sleep(Math.max(300, Math.min(3000, a.durationMs)));
                return false;
            case "done":
                return true;
            default:
                return false;
        }
    }

    private boolean awaitUserConfirmation(String reason, String plannedAction) throws InterruptedException {
        AtomicBoolean approved = new AtomicBoolean(false);
        CountDownLatch latch = new CountDownLatch(1);
        overlayManager.showSafetyConfirmation(reason, plannedAction, new SafetyConfirmationOverlay.DecisionListener() {
            @Override
            public void onApproveOnce() {
                approved.set(true);
                latch.countDown();
            }

            @Override
            public void onDenyAndStop() {
                approved.set(false);
                latch.countDown();
            }
        });
        latch.await();
        return approved.get();
    }

    private String callVisionSlot(String systemPrompt, String goal, ScreenVisionCaptureManager.ScreenSnapshot snap) throws IOException, JSONException {
        ProSlotRouter.ProSlot slot = slotRouter.resolveSlot(ProSlotRouter.ROLE_CODER, false);
        String provider = slot.provider;
        String endpoint = slot.baseUrl;
        String apiKey = slot.apiKey;
        String model = slot.model;

        if (apiKey == null || apiKey.isEmpty()) {
            String relayOverride = keystore.getString(KeystoreManager.KEY_FREE_RELAY_URL, "");
            endpoint = (relayOverride != null && !relayOverride.trim().isEmpty())
                    ? relayOverride.trim()
                    : BuildConfig.FREE_RELAY_URL;
            provider = "openai_compatible";
            apiKey = keystore.getString(KeystoreManager.KEY_SESSION_TOKEN, "");
            if (model == null || model.isEmpty()) {
                model = "gemini-3.5-flash-lite";
            }
        }

        if (isLikelyTextOnlyModel(model)) {
            overlayManager.showHudAndHighlight("Warning: " + model + " may not support vision input.", null);
        }

        String metaPrompt = "GOAL: " + goal +
                "\nSCREEN: " + snap.screenWidth + "x" + snap.screenHeight +
                "\nUI_TREE_JSON: " + snap.uiTreeJson;

        return MultiProtocolAiClient.call(
                client, provider, endpoint, model, apiKey,
                systemPrompt, metaPrompt,
                snap.base64Jpeg.isEmpty() ? null : snap.base64Jpeg,
                0.1, 1024
        );
    }

    public static boolean isLikelyTextOnlyModel(String model) {
        if (model == null) return false;
        String l = model.toLowerCase(Locale.US);
        return l.contains("deepseek-coder") || l.contains("codellama") || l.contains("qwen2.5-coder");
    }

    public static ParsedAction parseActionJson(String raw) {
        if (raw == null) return null;
        int start = raw.indexOf('{');
        int end = raw.lastIndexOf('}');
        if (start < 0 || end <= start) return null;
        try {
            JSONObject root = new JSONObject(raw.substring(start, end + 1));
            int[] bounds = null;
            JSONArray bArr = root.optJSONArray("highlight_bounds");
            if (bArr != null && bArr.length() == 4) {
                bounds = new int[]{bArr.optInt(0), bArr.optInt(1), bArr.optInt(2), bArr.optInt(3)};
            }
            JSONObject act = root.optJSONObject("action");
            if (act == null) return null;
            return new ParsedAction(
                    root.optString("thought", ""),
                    root.optString("hud_text", ""),
                    bounds,
                    root.optBoolean("is_sensitive", false),
                    root.optString("sensitive_reason", ""),
                    act.optString("type", "wait"),
                    act.optInt("x", 0),
                    act.optInt("y", 0),
                    act.optInt("x2", 0),
                    act.optInt("y2", 0),
                    act.optInt("duration_ms", 300),
                    act.optString("text", ""),
                    act.optInt("key_code", 0),
                    act.optString("package", ""),
                    act.optString("message", "")
            );
        } catch (JSONException e) {
            return null;
        }
    }

    private String readAsset(String path) {
        try (InputStream is = context.getAssets().open(path);
             BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = br.readLine()) != null) sb.append(line).append('\n');
            return sb.toString().trim();
        } catch (IOException e) {
            return "";
        }
    }
}
