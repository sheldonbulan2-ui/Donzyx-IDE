package com.donzyx.ide.engine.ai.pro;

import android.content.Context;
import android.content.SharedPreferences;

import com.donzyx.ide.BuildConfig;

/**
 * Central lock gate and master ON/OFF controller for Pro Mode.
 * Pro Mode ALWAYS starts LOCKED (unlocked = false, enabled = false) on fresh install
 * and re-verifies entitlement on every startup via {@link ProEntitlementVerifier}.
 * Raw SharedPreferences are never trusted to unlock Pro Mode.
 */
public class ProModeLockManager {
    private static final String PREF_NAME = "donzyx_pro_mode_prefs";
    private static final String KEY_AUTO_APPLY = "pro_auto_apply_approved_edits";

    /**
     * Pluggable entitlement verifier ready for Supabase, Firebase, or Google Play Billing.
     */
    public interface ProEntitlementVerifier {
        boolean verifyEntitlement();
    }

    /**
     * Default verifier keeping Pro Mode unlocked for all users.
     */
    public static class UnlockedEntitlementVerifier implements ProEntitlementVerifier {
        @Override
        public boolean verifyEntitlement() {
            return true;
        }
    }

    /**
     * Strict locked verifier kept for explicit entitlement-gate testing or future billing hookup.
     */
    public static class LockedEntitlementVerifier implements ProEntitlementVerifier {
        @Override
        public boolean verifyEntitlement() {
            return false;
        }
    }

    public interface UpgradeHandler {
        void onUpgradeClicked();
    }

    // BuildConfig.DEBUG-only manual test flag; strictly disabled/ignored in release builds.
    public static final boolean DEBUG_DEV_UNLOCK_FLAG = false;

    private final SharedPreferences prefs;
    private volatile ProEntitlementVerifier verifier;
    private volatile UpgradeHandler upgradeHandler;
    private volatile boolean unlocked = false;
    private volatile boolean enabled = false;
    private final boolean debugBuildAllowed;
    private volatile boolean debugUnlocked = false;
    private final java.util.concurrent.CopyOnWriteArrayList<Runnable> stateListeners = new java.util.concurrent.CopyOnWriteArrayList<>();

    public void addStateListener(Runnable listener) {
        if (listener != null) stateListeners.add(listener);
    }

    public void removeStateListener(Runnable listener) {
        if (listener != null) stateListeners.remove(listener);
    }

    private void notifyStateListeners() {
        for (Runnable r : stateListeners) {
            try {
                r.run();
            } catch (Exception ignored) {
            }
        }
    }

    public ProModeLockManager(Context context) {
        this(context, new UnlockedEntitlementVerifier());
    }

    public ProModeLockManager(Context context, ProEntitlementVerifier verifier) {
        this.prefs = context.getApplicationContext().getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        this.verifier = verifier != null ? verifier : new LockedEntitlementVerifier();
        this.debugBuildAllowed = BuildConfig.DEBUG;
        refreshEntitlement();
    }

    /**
     * Pure-JVM constructor for unit tests.
     */
    public ProModeLockManager(ProEntitlementVerifier verifier, boolean debugBuildAllowed) {
        this.prefs = null;
        this.verifier = verifier != null ? verifier : new LockedEntitlementVerifier();
        this.debugBuildAllowed = debugBuildAllowed;
        refreshEntitlement();
    }

    public synchronized void setEntitlementVerifier(ProEntitlementVerifier verifier) {
        this.verifier = verifier != null ? verifier : new LockedEntitlementVerifier();
        refreshEntitlement();
    }

    public void setUpgradeHandler(UpgradeHandler handler) {
        this.upgradeHandler = handler;
    }

    public void triggerUpgrade() {
        UpgradeHandler h = this.upgradeHandler;
        if (h != null) {
            h.onUpgradeClicked();
        }
    }

    /**
     * Re-verifies entitlement via the verifier. Never reads unlock state from SharedPreferences.
     */
    public synchronized boolean refreshEntitlement() {
        boolean verified = false;
        try {
            verified = verifier != null && verifier.verifyEntitlement();
        } catch (Exception ignored) {
            verified = false;
        }
        if (!verified && debugBuildAllowed && (DEBUG_DEV_UNLOCK_FLAG || debugUnlocked)) {
            verified = true;
        }
        this.unlocked = verified;
        if (!this.unlocked) {
            this.enabled = false;
        }
        notifyStateListeners();
        return this.unlocked;
    }

    /**
     * Debug-only developer toggle for local testing. Completely ignored on release builds.
     */
    public synchronized boolean setDebugDevUnlock(boolean unlock) {
        if (!debugBuildAllowed) {
            this.debugUnlocked = false;
            return false;
        }
        this.debugUnlocked = unlock;
        return refreshEntitlement();
    }

    public boolean isProUnlocked() {
        return unlocked;
    }

    public boolean isProModeEnabled() {
        return unlocked && enabled;
    }

    /**
     * Strictly refuses to enable Pro Mode when locked.
     *
     * @return true if enabled state transitioned to ON, false if blocked by lock gate.
     */
    public synchronized boolean setProModeEnabled(boolean wantEnabled) {
        if (!unlocked) {
            this.enabled = false;
            notifyStateListeners();
            return false;
        }
        this.enabled = wantEnabled;
        notifyStateListeners();
        return this.enabled;
    }

    public boolean canRunProMode() {
        return isProUnlocked() && isProModeEnabled();
    }

    public boolean isAutoApplyApprovedEdits() {
        if (prefs == null) return false;
        return prefs.getBoolean(KEY_AUTO_APPLY, false);
    }

    public void setAutoApplyApprovedEdits(boolean autoApply) {
        if (prefs == null) return;
        prefs.edit().putBoolean(KEY_AUTO_APPLY, autoApply).apply();
    }

    public String getStatusPillText(ProjectTypeDetector.ProjectTarget target) {
        if (!isProUnlocked()) return "LOCKED";
        if (!isProModeEnabled()) return "PRO MODE: OFF";
        String badge = target != null ? target.shortBadge() : "WEB";
        return "PRO MODE: ON • " + badge;
    }
}
