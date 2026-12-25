package com.donzyx.ide.engine.phonecontrol;

import android.content.Context;
import android.graphics.PixelFormat;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.WindowManager;

/**
 * Coordinates non-intrusive Phone Control overlays via WindowManager (TYPE_APPLICATION_OVERLAY).
 * No floating icon/bubble clutter — commands are driven directly from Donzyx AI Chat, while
 * Edge Glow, Visual Assistance highlights/pointer/HUD, and Safety Confirmation render cleanly.
 */
public class PhoneControlOverlayManager {
    private final Context context;
    private final WindowManager windowManager;
    private final OverlayThemePrefs themePrefs;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private EdgeGlowOverlayView edgeGlowView;
    private VisualAssistanceOverlay visualOverlay;
    private SafetyConfirmationOverlay safetyView;
    private boolean showing = false;

    public PhoneControlOverlayManager(Context context, OverlayThemePrefs themePrefs) {
        this.context = context.getApplicationContext();
        this.windowManager = (WindowManager) this.context.getSystemService(Context.WINDOW_SERVICE);
        this.themePrefs = themePrefs;
    }

    public static boolean canDrawOverlays(Context context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            return Settings.canDrawOverlays(context);
        }
        return true;
    }

    public void showOverlays(FloatingBubbleOverlay.BubbleActions ignoredActions) {
        mainHandler.post(() -> {
            if (showing || !canDrawOverlays(context) || windowManager == null) return;

            int overlayType = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                    ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                    : WindowManager.LayoutParams.TYPE_PHONE;

            // 1. Edge Glow (non-touchable full-screen border)
            edgeGlowView = new EdgeGlowOverlayView(context, themePrefs);
            WindowManager.LayoutParams glowParams = new WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.MATCH_PARENT,
                    overlayType,
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                            | WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                            | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                    PixelFormat.TRANSLUCENT
            );
            try {
                windowManager.addView(edgeGlowView, glowParams);
            } catch (Exception ignored) {
            }

            // 2. Visual Assistance overlay (bounding boxes, pointer, ripple, top HUD banner)
            visualOverlay = new VisualAssistanceOverlay(context, themePrefs);
            WindowManager.LayoutParams visParams = new WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.MATCH_PARENT,
                    overlayType,
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                            | WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                    PixelFormat.TRANSLUCENT
            );
            try {
                windowManager.addView(visualOverlay, visParams);
            } catch (Exception ignored) {
            }

            showing = true;
        });
    }

    public void setGlowState(EdgeGlowOverlayView.GlowState state) {
        mainHandler.post(() -> {
            if (edgeGlowView != null) edgeGlowView.setGlowState(state);
        });
    }

    public void showHudAndHighlight(String hudText, int[] bounds) {
        mainHandler.post(() -> {
            if (visualOverlay != null) {
                visualOverlay.showHudText(hudText);
                if (bounds != null && bounds.length == 4) {
                    visualOverlay.showHighlight(bounds[0], bounds[1], bounds[2], bounds[3]);
                } else {
                    visualOverlay.showHighlight(0, 0, 0, 0);
                }
            }
        });
    }

    public void animateTap(int x, int y) {
        mainHandler.post(() -> {
            if (visualOverlay != null) visualOverlay.animateTapAt(x, y);
        });
    }

    public void showSafetyConfirmation(String reason, String plannedAction, SafetyConfirmationOverlay.DecisionListener listener) {
        mainHandler.post(() -> {
            dismissSafetyInternal();
            if (!canDrawOverlays(context) || windowManager == null) return;
            setGlowState(EdgeGlowOverlayView.GlowState.CONFIRMING);
            safetyView = new SafetyConfirmationOverlay(context, themePrefs);
            safetyView.bind(reason, plannedAction, new SafetyConfirmationOverlay.DecisionListener() {
                @Override
                public void onApproveOnce() {
                    dismissSafetyInternal();
                    setGlowState(EdgeGlowOverlayView.GlowState.ACTIVE);
                    listener.onApproveOnce();
                }

                @Override
                public void onDenyAndStop() {
                    dismissSafetyInternal();
                    listener.onDenyAndStop();
                }
            });
            int overlayType = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                    ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                    : WindowManager.LayoutParams.TYPE_PHONE;
            WindowManager.LayoutParams p = new WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    overlayType,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                    PixelFormat.TRANSLUCENT
            );
            p.gravity = Gravity.BOTTOM;
            p.y = 140;
            try {
                windowManager.addView(safetyView, p);
            } catch (Exception ignored) {
            }
        });
    }

    private void dismissSafetyInternal() {
        if (safetyView != null && windowManager != null) {
            try {
                windowManager.removeView(safetyView);
            } catch (Exception ignored) {
            }
            safetyView = null;
        }
    }

    public static int snapEdgeX(float dropRawX, int screenWidth, int bubbleWidth) {
        return dropRawX < (screenWidth / 2f) ? 16 : Math.max(16, screenWidth - bubbleWidth - 16);
    }

    public static boolean isInDismissZone(float dropRawX, float dropRawY, int screenWidth, int screenHeight) {
        float centerX = screenWidth / 2f;
        float centerY = screenHeight - 156f;
        return Math.hypot(dropRawX - centerX, dropRawY - centerY) <= 130f;
    }

    public void hideAll() {
        mainHandler.post(() -> {
            dismissSafetyInternal();
            if (windowManager != null) {
                if (visualOverlay != null) {
                    try { windowManager.removeView(visualOverlay); } catch (Exception ignored) {}
                    visualOverlay = null;
                }
                if (edgeGlowView != null) {
                    try { windowManager.removeView(edgeGlowView); } catch (Exception ignored) {}
                    edgeGlowView = null;
                }
            }
            showing = false;
        });
    }
}
