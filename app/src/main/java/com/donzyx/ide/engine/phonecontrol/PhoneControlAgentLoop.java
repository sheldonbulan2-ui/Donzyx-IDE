package com.donzyx.ide.engine.phonecontrol;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.Uri;
import android.provider.AlarmClock;
import android.provider.MediaStore;
import android.provider.Settings;
import android.view.KeyEvent;

import com.donzyx.ide.engine.ai.pipeline.MultiProtocolAiClient;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

import okhttp3.OkHttpClient;

/**
 * Real-time Phone Control vision + UI-tree automation loop.
 * Uses the user's configured BYOK API key provider directly.
 * Features:
 * - Installed launcher app discovery (exact package names)
 * - Stuck-screen detection with anti-loop escalation hint
 * - Adaptive settle wait after launches/searches
 * - Direct Android Intents (search_web, search_youtube, open_url, open_settings, set_alarm, set_timer, copy_text)
 * - Malformed JSON retry feedback
 * - Live SessionListener for AI Chat status bar & completion summary posting
 * - Strict ZERO retention: ephemeral screenshots and UI trees live only in RAM.
 */
public class PhoneControlAgentLoop {
    private static final int MAX_STEPS = 20;

    public static class VisionProviderConfig {
        public final String protocol;
        public final String baseUrl;
        public final String modelId;
        public final String apiKey;

        public VisionProviderConfig(String protocol, String baseUrl, String modelId, String apiKey) {
            this.protocol = protocol != null ? protocol : "OPENAI_COMPAT";
            this.baseUrl = baseUrl != null ? baseUrl : "";
            this.modelId = modelId != null ? modelId : "";
            this.apiKey = apiKey != null ? apiKey : "";
        }
    }

    public interface VisionProviderResolver {
        VisionProviderConfig resolve() throws Exception;
    }

    public interface SessionListener {
        void onStateChanged(boolean running, String statusText);
        void onSessionFinished(String goal, String summary, boolean success);
    }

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
    private final OverlayThemePrefs themePrefs;
    private final OkHttpClient client;
    private final RealTouchEngine touchEngine;
    private final ScreenVisionCaptureManager captureManager;
    private final VoiceTextControlManager voiceTextManager;
    private final PhoneControlOverlayManager overlayManager;
    private volatile VisionProviderResolver providerResolver;
    private volatile SessionListener sessionListener;
    private volatile String cachedInstalledApps = "";
    private volatile long installedAppsCachedAtMs = 0L;

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final AtomicBoolean running = new AtomicBoolean(false);
    private final AtomicBoolean paused = new AtomicBoolean(false);
    private final AtomicBoolean stopRequested = new AtomicBoolean(false);

    public PhoneControlAgentLoop(
            Context context,
            OverlayThemePrefs themePrefs,
            OkHttpClient client,
            RealTouchEngine touchEngine,
            ScreenVisionCaptureManager captureManager,
            VoiceTextControlManager voiceTextManager,
            PhoneControlOverlayManager overlayManager
    ) {
        this.context = context.getApplicationContext();
        this.themePrefs = themePrefs;
        this.client = client;
        this.touchEngine = touchEngine;
        this.captureManager = captureManager;
        this.voiceTextManager = voiceTextManager;
        this.overlayManager = overlayManager;
    }

    public void setProviderResolver(VisionProviderResolver resolver) {
        this.providerResolver = resolver;
    }

    public void setSessionListener(SessionListener listener) {
        this.sessionListener = listener;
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
            emitStatus(true, "Paused • User Takeover Active");
        } else {
            emitStatus(true, "Resumed Phone Control");
        }
    }

    public void stopImmediately() {
        stopRequested.set(true);
        running.set(false);
        paused.set(false);
        voiceTextManager.stopListening();
        voiceTextManager.clearQueue();
        captureManager.releaseProjectionSession();
        overlayManager.hideAll();
        notifyState(false, "");
    }

    public void startGoal(String initialGoal) {
        if (!themePrefs.isPhoneControlEnabled()) {
            emitStatus(false, "Phone Control is turned OFF.");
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

    private void emitStatus(boolean isRun, String text) {
        if (isRun) {
            overlayManager.showHudAndHighlight(text, null);
        }
        notifyState(isRun, text);
    }

    private void notifyState(boolean isRun, String text) {
        SessionListener l = this.sessionListener;
        if (l != null) {
            try { l.onStateChanged(isRun, text); } catch (Exception ignored) {}
        }
    }

    private void notifyFinished(String goal, String summary, boolean success) {
        SessionListener l = this.sessionListener;
        if (l != null) {
            try { l.onSessionFinished(goal, summary, success); } catch (Exception ignored) {}
        }
    }

    private void runLoop(String initialGoal) {
        String activeGoal = initialGoal;
        String systemPrompt = readAsset("phone_control_prompt.txt");
        String installedApps = getInstalledAppsSummary();
        Deque<String> recentHistory = new ArrayDeque<>();
        int lastScreenHash = 0;
        int stuckCount = 0;
        String pendingParseError = "";
        String finalSummary = "Reached step limit without final confirmation.";
        boolean succeeded = false;

        overlayManager.setGlowState(EdgeGlowOverlayView.GlowState.ACTIVE);
        notifyState(true, "Starting: " + activeGoal);

        try {
            for (int step = 1; step <= MAX_STEPS && !stopRequested.get(); step++) {
                String steer = voiceTextManager.pollPendingInstruction();
                if (steer != null && !steer.isEmpty()) {
                    activeGoal = steer;
                    recentHistory.clear();
                    stuckCount = 0;
                    pendingParseError = "";
                    emitStatus(true, "Steering: " + steer);
                }

                while (paused.get() && !stopRequested.get()) {
                    Thread.sleep(200L);
                }
                if (stopRequested.get()) {
                    finalSummary = "Stopped by user.";
                    break;
                }

                emitStatus(true, "Step " + step + "/" + MAX_STEPS + ": Observing screen...");
                ScreenVisionCaptureManager.ScreenSnapshot snap = captureManager.captureEphemeral();
                String activePkg = "";
                PhoneControlAccessibilityService acc = PhoneControlAccessibilityService.getInstance();
                if (acc != null) {
                    activePkg = acc.getActivePackageName();
                }

                int curHash = (activePkg + "|" + snap.uiTreeJson).hashCode();
                if (step > 1 && curHash == lastScreenHash) {
                    stuckCount++;
                } else {
                    stuckCount = 0;
                }
                lastScreenHash = curHash;

                long settleMs = 650L;
                try {
                    String stuckWarning = stuckCount >= 2
                            ? "Screen did not change after the last " + stuckCount + " action(s). Try a completely different action (scroll, press back, direct search_web/search_youtube/open_settings intent, or tap another element)."
                            : "";

                    String rawReply = callVisionProvider(
                            systemPrompt,
                            activeGoal,
                            snap,
                            activePkg,
                            installedApps,
                            recentHistory,
                            stuckWarning,
                            pendingParseError
                    );
                    pendingParseError = "";

                    ParsedAction parsed = parseActionJson(rawReply);
                    if (parsed == null) {
                        pendingParseError = "Previous reply was NOT a valid single JSON object matching the schema. Reply with ONLY raw JSON.";
                        emitStatus(true, "Invalid action format; retrying...");
                        Thread.sleep(450L);
                        continue;
                    }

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
                        notifyState(true, "Waiting for confirmation: " + check.reason);
                        boolean approved = awaitUserConfirmation(check.reason, parsed.type + " " + parsed.hudText);
                        if (!approved || stopRequested.get()) {
                            finalSummary = "Cancelled at safety confirmation: " + check.reason;
                            stopImmediately();
                            break;
                        }
                    }

                    String label = parsed.hudText.isEmpty() ? ("Step " + step + ": " + parsed.type) : parsed.hudText;
                    overlayManager.showHudAndHighlight(label, parsed.highlightBounds);
                    notifyState(true, label);

                    boolean done = executeAction(parsed);
                    settleMs = computeSettleDelayMs(parsed.type);

                    String histEntry = "Step " + step + ": " + parsed.type +
                            (parsed.packageName.isEmpty() ? "" : " pkg=" + parsed.packageName) +
                            (parsed.text.isEmpty() ? "" : " text=\"" + parsed.text + "\"") +
                            (parsed.hudText.isEmpty() ? "" : " (" + parsed.hudText + ")");
                    recentHistory.addLast(histEntry);
                    while (recentHistory.size() > 6) recentHistory.removeFirst();

                    if (done) {
                        finalSummary = parsed.message.isEmpty() ? "Task completed." : parsed.message;
                        succeeded = true;
                        emitStatus(true, finalSummary);
                        Thread.sleep(900L);
                        break;
                    }
                } finally {
                    snap.clear();
                }

                Thread.sleep(settleMs);
            }
        } catch (Exception err) {
            finalSummary = "Phone Control error: " + err.getMessage();
            succeeded = false;
            emitStatus(true, finalSummary);
        } finally {
            running.set(false);
            notifyState(false, "");
            notifyFinished(activeGoal, finalSummary, succeeded);
        }
    }

    public static long computeSettleDelayMs(String actionType) {
        if (actionType == null) return 650L;
        switch (actionType.toLowerCase(Locale.US)) {
            case "launch_app":
            case "search_web":
            case "search_youtube":
            case "play_media":
            case "open_url":
            case "open_settings":
                return 1350L;
            case "type_and_submit":
                return 1000L;
            case "swipe":
            case "scroll_down":
            case "scroll_up":
                return 750L;
            default:
                return 600L;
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
            case "scroll_down": {
                int[] sz = touchEngine.getScreenSize();
                int cx = sz[0] / 2;
                touchEngine.swipeSync(cx, (int) (sz[1] * 0.74f), cx, (int) (sz[1] * 0.26f), 320);
                return false;
            }
            case "scroll_up": {
                int[] sz = touchEngine.getScreenSize();
                int cx = sz[0] / 2;
                touchEngine.swipeSync(cx, (int) (sz[1] * 0.28f), cx, (int) (sz[1] * 0.76f), 320);
                return false;
            }
            case "play_media":
                playMediaIntent(a.text);
                return false;
            case "media_control":
                executeMediaControl(a.text);
                return false;
            case "inspect_screen":
                return true;
            case "type":
                touchEngine.typeTextSync(a.text);
                return false;
            case "type_and_submit":
                if (a.x > 0 && a.y > 0) {
                    overlayManager.animateTap(a.x, a.y);
                    touchEngine.tapSync(a.x, a.y);
                    Thread.sleep(280L);
                }
                touchEngine.typeTextSync(a.text);
                Thread.sleep(200L);
                touchEngine.pressKeySync(KeyEvent.KEYCODE_ENTER);
                return false;
            case "search_web": {
                String q = Uri.encode(a.text != null ? a.text.trim() : "");
                openExternalUrl("https://www.google.com/search?q=" + q);
                return false;
            }
            case "search_youtube": {
                String q = Uri.encode(a.text != null ? a.text.trim() : "");
                openExternalUrl("https://www.youtube.com/results?search_query=" + q);
                return false;
            }
            case "open_url": {
                String u = a.text != null ? a.text.trim() : "";
                if (!u.isEmpty()) {
                    if (!u.startsWith("http://") && !u.startsWith("https://")) {
                        u = "https://" + u;
                    }
                    openExternalUrl(u);
                }
                return false;
            }
            case "open_settings":
                openSettingsIntent(a.text);
                return false;
            case "set_alarm":
                setAlarmIntent(a.text);
                return false;
            case "set_timer":
                setTimerIntent(a.durationMs, a.text);
                return false;
            case "copy_text":
                touchEngine.copyToClipboardSync(a.text);
                return false;
            case "key":
                touchEngine.pressKeySync(resolveKeyCode(a.keyCode, a.text));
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

    private void playMediaIntent(String query) {
        String q = query != null ? query.trim() : "";
        if (q.isEmpty()) return;
        try {
            Intent i = new Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH);
            i.putExtra(android.app.SearchManager.QUERY, q);
            i.putExtra(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/*");
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(i);
            return;
        } catch (Exception ignored) {
        }
        openExternalUrl("https://www.youtube.com/results?search_query=" + Uri.encode(q));
    }

    private void executeMediaControl(String cmd) {
        if (cmd == null) return;
        switch (cmd.trim().toLowerCase(Locale.US)) {
            case "play_pause":
            case "play":
            case "pause":
                touchEngine.pressKeySync(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE);
                break;
            case "next":
                touchEngine.pressKeySync(KeyEvent.KEYCODE_MEDIA_NEXT);
                break;
            case "previous":
            case "prev":
                touchEngine.pressKeySync(KeyEvent.KEYCODE_MEDIA_PREVIOUS);
                break;
            case "volume_up":
                touchEngine.pressKeySync(KeyEvent.KEYCODE_VOLUME_UP);
                break;
            case "volume_down":
                touchEngine.pressKeySync(KeyEvent.KEYCODE_VOLUME_DOWN);
                break;
            default:
                break;
        }
    }

    /**
     * Automatically detects whether a chatbox prompt should run through Phone Control
     * when Phone Control is enabled in Settings — without needing a separate Phone button.
     */
    public static boolean isLikelyPhoneCommand(String rawPrompt) {
        if (rawPrompt == null) return false;
        String p = rawPrompt.trim().toLowerCase(Locale.US);
        if (p.length() < 4) return false;
        if (p.startsWith("/phone")) return true;

        // Pure coding/file prompts stay in AI Chat
        if (p.contains("code") || p.contains("html") || p.contains("php") || p.contains("python")
                || p.contains("c++") || p.contains("kotlin") || p.contains("java")
                || p.contains("database") || p.contains("sql") || p.contains("schema")
                || p.contains("project") || p.contains("refactor") || p.contains("debug")
                || p.contains("create a website") || p.contains("build an app")) {
            return false;
        }

        String[] prefixes = {
                "open ", "buksan ", "launch ", "play ", "i-play ", "patugtugin ",
                "search ", "hanapin ", "google ", "youtube ", "inspect ", "i-inspect ",
                "check screen", "tap ", "click ", "pindutin ", "scroll ", "swipe ",
                "set alarm", "set timer", "go to settings", "open settings",
                "turn on wifi", "turn off wifi", "turn on bluetooth", "turn off bluetooth",
                "pause music", "resume music", "next song", "volume up", "volume down",
                "control phone", "on my phone"
        };
        for (String pref : prefixes) {
            if (p.startsWith(pref) || p.contains(" " + pref)) {
                return true;
            }
        }
        return false;
    }

    private void openExternalUrl(String url) {
        try {
            Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(intent);
        } catch (Exception ignored) {
        }
    }

    private void openSettingsIntent(String target) {
        String key = target != null ? target.trim().toLowerCase(Locale.US) : "main";
        String action;
        switch (key) {
            case "wifi": action = Settings.ACTION_WIFI_SETTINGS; break;
            case "bluetooth": action = Settings.ACTION_BLUETOOTH_SETTINGS; break;
            case "display": action = Settings.ACTION_DISPLAY_SETTINGS; break;
            case "apps": action = Settings.ACTION_APPLICATION_SETTINGS; break;
            case "battery": action = Settings.ACTION_BATTERY_SAVER_SETTINGS; break;
            case "developer": action = Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS; break;
            case "accessibility": action = Settings.ACTION_ACCESSIBILITY_SETTINGS; break;
            case "overlay": action = Settings.ACTION_MANAGE_OVERLAY_PERMISSION; break;
            default: action = Settings.ACTION_SETTINGS; break;
        }
        try {
            Intent i = new Intent(action);
            if (Settings.ACTION_MANAGE_OVERLAY_PERMISSION.equals(action)) {
                i.setData(Uri.parse("package:" + context.getPackageName()));
            }
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(i);
        } catch (Exception ignored) {
        }
    }

    private void setAlarmIntent(String spec) {
        if (spec == null || spec.trim().isEmpty()) return;
        try {
            String[] parts = spec.split("\\|", 2);
            String[] hm = parts[0].trim().split(":");
            int hour = Integer.parseInt(hm[0].trim());
            int minute = hm.length > 1 ? Integer.parseInt(hm[1].trim()) : 0;
            String label = parts.length > 1 ? parts[1].trim() : "Donzyx Alarm";
            Intent i = new Intent(AlarmClock.ACTION_SET_ALARM)
                    .putExtra(AlarmClock.EXTRA_HOUR, Math.max(0, Math.min(23, hour)))
                    .putExtra(AlarmClock.EXTRA_MINUTES, Math.max(0, Math.min(59, minute)))
                    .putExtra(AlarmClock.EXTRA_MESSAGE, label)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(i);
        } catch (Exception ignored) {
        }
    }

    private void setTimerIntent(int durationMs, String label) {
        try {
            int seconds = Math.max(5, durationMs >= 1000 ? durationMs / 1000 : durationMs);
            Intent i = new Intent(AlarmClock.ACTION_SET_TIMER)
                    .putExtra(AlarmClock.EXTRA_LENGTH, seconds)
                    .putExtra(AlarmClock.EXTRA_MESSAGE, (label != null && !label.isEmpty()) ? label : "Donzyx Timer")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(i);
        } catch (Exception ignored) {
        }
    }

    private int resolveKeyCode(int numericCode, String keyName) {
        if (numericCode > 0) return numericCode;
        if (keyName == null) return KeyEvent.KEYCODE_ENTER;
        switch (keyName.trim().toLowerCase(Locale.US)) {
            case "back": return KeyEvent.KEYCODE_BACK;
            case "home": return KeyEvent.KEYCODE_HOME;
            case "recents":
            case "app_switch": return KeyEvent.KEYCODE_APP_SWITCH;
            case "delete":
            case "backspace": return KeyEvent.KEYCODE_DEL;
            case "search": return KeyEvent.KEYCODE_SEARCH;
            case "enter":
            default: return KeyEvent.KEYCODE_ENTER;
        }
    }

    private String getInstalledAppsSummary() {
        long now = System.currentTimeMillis();
        if (!cachedInstalledApps.isEmpty() && (now - installedAppsCachedAtMs) < 60_000L) {
            return cachedInstalledApps;
        }
        try {
            PackageManager pm = context.getPackageManager();
            Intent mainIntent = new Intent(Intent.ACTION_MAIN, null);
            mainIntent.addCategory(Intent.CATEGORY_LAUNCHER);
            List<ResolveInfo> resolved = pm.queryIntentActivities(mainIntent, 0);
            List<String> entries = new ArrayList<>();
            for (ResolveInfo ri : resolved) {
                if (ri.activityInfo == null) continue;
                String pkg = ri.activityInfo.packageName;
                CharSequence lbl = ri.loadLabel(pm);
                String name = lbl != null ? lbl.toString().replace('\n', ' ').trim() : pkg;
                entries.add(name + "=" + pkg);
                if (entries.size() >= 65) break;
            }
            Collections.sort(entries);
            cachedInstalledApps = String.join(", ", entries);
            installedAppsCachedAtMs = now;
        } catch (Exception ignored) {
            cachedInstalledApps = "";
        }
        return cachedInstalledApps;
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

    private String callVisionProvider(
            String systemPrompt,
            String goal,
            ScreenVisionCaptureManager.ScreenSnapshot snap,
            String activePackage,
            String installedApps,
            Deque<String> recentHistory,
            String stuckWarning,
            String parseError
    ) throws Exception {
        VisionProviderResolver resolver = this.providerResolver;
        if (resolver == null) {
            throw new IOException("No AI API key configured. Add an API key in Settings > API Keys.");
        }
        VisionProviderConfig cfg = resolver.resolve();
        if (cfg == null || cfg.apiKey.isEmpty()) {
            throw new IOException("Missing API key. Open Settings > API Keys to add your key.");
        }

        if (isLikelyTextOnlyModel(cfg.modelId)) {
            overlayManager.showHudAndHighlight("Note: " + cfg.modelId + " may use UI tree only.", null);
        }

        StringBuilder histSb = new StringBuilder();
        if (recentHistory.isEmpty()) {
            histSb.append("None yet (Step 1).");
        } else {
            for (String h : recentHistory) {
                histSb.append("- ").append(h).append('\n');
            }
        }

        StringBuilder meta = new StringBuilder();
        meta.append("GOAL: ").append(goal);
        meta.append("\nACTIVE_PACKAGE: ").append(activePackage.isEmpty() ? "(unknown)" : activePackage);
        if (!installedApps.isEmpty()) {
            meta.append("\nINSTALLED_APPS: ").append(installedApps);
        }
        meta.append("\nRECENT_HISTORY:\n").append(histSb);
        if (stuckWarning != null && !stuckWarning.isEmpty()) {
            meta.append("\nSTUCK_WARNING: ").append(stuckWarning);
        }
        if (parseError != null && !parseError.isEmpty()) {
            meta.append("\nPARSE_ERROR: ").append(parseError);
        }
        meta.append("\nSCREEN: ").append(snap.screenWidth).append('x').append(snap.screenHeight);
        meta.append("\nUI_TREE_JSON: ").append(snap.uiTreeJson);

        return MultiProtocolAiClient.call(
                client, cfg.protocol, cfg.baseUrl, cfg.modelId, cfg.apiKey,
                systemPrompt, meta.toString(),
                snap.base64Jpeg.isEmpty() ? null : snap.base64Jpeg,
                0.2, 1024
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
