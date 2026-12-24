package com.donzyx.ide.engine.phonecontrol;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;

/**
 * Persists Phone Control independent ON/OFF state, overlay customization, and safety settings.
 * Phone Control is gated strictly behind ProModeLockManager.canRunProMode().
 */
public class OverlayThemePrefs {
    private static final String PREF_NAME = "donzyx_phone_control_prefs";
    private static final String KEY_ENABLED = "phone_control_enabled";
    private static final String KEY_TEXT_COLOR = "overlay_text_color";
    private static final String KEY_BG_COLOR = "overlay_bg_color";
    private static final String KEY_BG_ALPHA = "overlay_bg_alpha";
    private static final String KEY_ACCENT_COLOR = "overlay_accent_color";
    private static final String KEY_GLOW_COLOR = "overlay_glow_color";
    private static final String KEY_GLOW_ENABLED = "overlay_glow_enabled";
    private static final String KEY_GLOW_INTENSITY = "overlay_glow_intensity";
    private static final String KEY_POINTER_ENABLED = "overlay_pointer_enabled";
    private static final String KEY_CONFIRM_SENSITIVE = "confirm_sensitive_actions";

    private final SharedPreferences prefs;

    public OverlayThemePrefs(Context context) {
        this.prefs = context.getApplicationContext().getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
    }

    public boolean isPhoneControlEnabled() {
        return prefs.getBoolean(KEY_ENABLED, false);
    }

    public void setPhoneControlEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_ENABLED, enabled).apply();
    }

    public int getTextColor() {
        return prefs.getInt(KEY_TEXT_COLOR, Color.parseColor("#F8FAFC"));
    }

    public void setTextColor(int color) {
        prefs.edit().putInt(KEY_TEXT_COLOR, color).apply();
    }

    public int getBgColor() {
        return prefs.getInt(KEY_BG_COLOR, Color.parseColor("#0B1120"));
    }

    public void setBgColor(int color) {
        prefs.edit().putInt(KEY_BG_COLOR, color).apply();
    }

    public int getBgAlphaPercent() {
        return Math.max(25, Math.min(100, prefs.getInt(KEY_BG_ALPHA, 88)));
    }

    public void setBgAlphaPercent(int percent) {
        prefs.edit().putInt(KEY_BG_ALPHA, Math.max(25, Math.min(100, percent))).apply();
    }

    public int getBgColorWithAlpha() {
        int base = getBgColor();
        int alpha = Math.round(255f * (getBgAlphaPercent() / 100f));
        return Color.argb(alpha, Color.red(base), Color.green(base), Color.blue(base));
    }

    public int getAccentColor() {
        return prefs.getInt(KEY_ACCENT_COLOR, Color.parseColor("#38BDF8"));
    }

    public void setAccentColor(int color) {
        prefs.edit().putInt(KEY_ACCENT_COLOR, color).apply();
    }

    public int getGlowColor() {
        return prefs.getInt(KEY_GLOW_COLOR, Color.parseColor("#7C3AED"));
    }

    public void setGlowColor(int color) {
        prefs.edit().putInt(KEY_GLOW_COLOR, color).apply();
    }

    public boolean isGlowEnabled() {
        return prefs.getBoolean(KEY_GLOW_ENABLED, true);
    }

    public void setGlowEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_GLOW_ENABLED, enabled).apply();
    }

    public int getGlowIntensityPercent() {
        return Math.max(20, Math.min(100, prefs.getInt(KEY_GLOW_INTENSITY, 75)));
    }

    public void setGlowIntensityPercent(int percent) {
        prefs.edit().putInt(KEY_GLOW_INTENSITY, Math.max(20, Math.min(100, percent))).apply();
    }

    public boolean isPointerEnabled() {
        return prefs.getBoolean(KEY_POINTER_ENABLED, true);
    }

    public void setPointerEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_POINTER_ENABLED, enabled).apply();
    }

    /**
     * Sensitive action confirmation stays locked ON by default for user safety.
     */
    public boolean isConfirmSensitiveActions() {
        return prefs.getBoolean(KEY_CONFIRM_SENSITIVE, true);
    }

    public void setConfirmSensitiveActions(boolean confirm) {
        prefs.edit().putBoolean(KEY_CONFIRM_SENSITIVE, confirm).apply();
    }
}
