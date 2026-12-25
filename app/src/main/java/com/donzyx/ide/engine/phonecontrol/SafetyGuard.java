package com.donzyx.ide.engine.phonecontrol;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Safety guardrails & emergency double-press kill-switch detector (pure-JVM testable).
 */
public final class SafetyGuard {
    public static final long KILL_SWITCH_WINDOW_MS = 500L;

    private static final List<String> SEND_KEYWORDS = Arrays.asList(
            "send", "post", "reply", "publish", "tweet", "submit message", "send sms", "send email"
    );
    private static final List<String> DELETE_KEYWORDS = Arrays.asList(
            "delete permanently", "uninstall", "erase", "format", "factory reset", "wipe data", "remove account"
    );
    private static final List<String> FINANCE_KEYWORDS = Arrays.asList(
            "pay", "transfer", "confirm purchase", "send money", "checkout", "place order", "withdraw", "bank"
    );
    private static final List<String> AUTH_KEYWORDS = Arrays.asList(
            "password", "one-time", "otp", "passcode", "pin code", "allow all files", "grant permission", "device admin"
    );

    public static class SafetyCheckResult {
        public final boolean requiresConfirmation;
        public final String reason;

        public SafetyCheckResult(boolean requiresConfirmation, String reason) {
            this.requiresConfirmation = requiresConfirmation;
            this.reason = reason != null ? reason : "";
        }
    }

    /**
     * Detects double-press emergency kill switch (Volume Down or Escape twice within 500ms).
     */
    public static class KillSwitchTracker {
        private long lastVolDownMs = 0L;
        private long lastEscapeMs = 0L;

        public boolean onVolumeDownPress(long nowMs) {
            boolean triggered = lastVolDownMs > 0L && (nowMs - lastVolDownMs) <= KILL_SWITCH_WINDOW_MS;
            lastVolDownMs = triggered ? 0L : nowMs;
            return triggered;
        }

        public boolean onEscapePress(long nowMs) {
            boolean triggered = lastEscapeMs > 0L && (nowMs - lastEscapeMs) <= KILL_SWITCH_WINDOW_MS;
            lastEscapeMs = triggered ? 0L : nowMs;
            return triggered;
        }

        public void reset() {
            lastVolDownMs = 0L;
            lastEscapeMs = 0L;
        }
    }

    private SafetyGuard() {
    }

    public static SafetyCheckResult evaluate(
            boolean aiFlaggedSensitive,
            String aiReason,
            String actionType,
            String targetText,
            String hudText,
            String uiTreeSnapshot
    ) {
        if (aiFlaggedSensitive) {
            String reason = (aiReason != null && !aiReason.trim().isEmpty())
                    ? aiReason.trim()
                    : "AI flagged this action as sensitive.";
            return new SafetyCheckResult(true, reason);
        }

        String type = safe(actionType).toLowerCase(Locale.US);
        // Never block read-only/navigation actions (search, open_url, swipe, wait, done, copy_text)
        boolean mutatingTouch = "tap".equals(type) || "long_press".equals(type) || "type".equals(type) || "type_and_submit".equals(type);
        if (!mutatingTouch) {
            return new SafetyCheckResult(false, "");
        }

        // Only evaluate the planned action's target/label (NOT arbitrary page text) to eliminate false positives
        String actionContext = (safe(targetText) + " " + safe(hudText)).toLowerCase(Locale.US);

        if (containsAny(actionContext, FINANCE_KEYWORDS)) {
            return new SafetyCheckResult(true, "Financial, banking, or checkout action detected.");
        }
        if (containsAny(actionContext, DELETE_KEYWORDS)) {
            return new SafetyCheckResult(true, "Permanent deletion, uninstall, or reset action detected.");
        }
        if (containsAny(actionContext, AUTH_KEYWORDS)) {
            return new SafetyCheckResult(true, "Password, OTP, or security permission interaction detected.");
        }
        if (containsAny(actionContext, SEND_KEYWORDS) && ("tap".equals(type) || "long_press".equals(type))) {
            return new SafetyCheckResult(true, "Sending a message, email, reply, or public post.");
        }
        return new SafetyCheckResult(false, "");
    }

    private static boolean containsAny(String haystack, List<String> keywords) {
        for (String kw : keywords) {
            if (haystack.contains(kw)) return true;
        }
        return false;
    }

    private static String safe(String s) {
        return s != null ? s : "";
    }

    private static String truncate(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max);
    }
}
