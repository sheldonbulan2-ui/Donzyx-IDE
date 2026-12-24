package com.donzyx.ide.engine.phonecontrol;

import android.content.Context;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.TextView;

/**
 * Coordinates all Phone Control overlays via WindowManager (TYPE_APPLICATION_OVERLAY).
 * Guarantees safe removal and zero memory leaks on stop/destroy.
 */
public class PhoneControlOverlayManager {
    private final Context context;
    private final WindowManager windowManager;
    private final OverlayThemePrefs themePrefs;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private EdgeGlowOverlayView edgeGlowView;
    private VisualAssistanceOverlay visualOverlay;
    private FloatingBubbleOverlay bubbleView;
    private TextView dismissTargetView;
    private SafetyConfirmationOverlay safetyView;
    private WindowManager.LayoutParams bubbleParams;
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

    public void showOverlays(FloatingBubbleOverlay.BubbleActions actions) {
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

            // 2. Visual Assistance overlay (bounding boxes, pointer, ripple, HUD card)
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

            // 3. Bottom-center circular "X" dismiss drop zone (hidden until dragging)
            dismissTargetView = new TextView(context);
            dismissTargetView.setText("X");
            dismissTargetView.setTextSize(20f);
            dismissTargetView.setTextColor(Color.WHITE);
            dismissTargetView.setGravity(Gravity.CENTER);
            GradientDrawable xCircle = new GradientDrawable();
            xCircle.setShape(GradientDrawable.OVAL);
            xCircle.setColor(Color.argb(220, 220, 38, 38));
            xCircle.setStroke(3, Color.WHITE);
            dismissTargetView.setBackground(xCircle);
            dismissTargetView.setVisibility(View.GONE);
            WindowManager.LayoutParams xParams = new WindowManager.LayoutParams(
                    136, 136, overlayType,
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE | WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                    PixelFormat.TRANSLUCENT
            );
            xParams.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
            xParams.y = 88;
            try {
                windowManager.addView(dismissTargetView, xParams);
            } catch (Exception ignored) {
            }

            // 4. Draggable Floating Bubble (FLAG_NOT_FOCUSABLE by default so Back button stays free!)
            bubbleParams = new WindowManager.LayoutParams(
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    overlayType,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                    PixelFormat.TRANSLUCENT
            );
            bubbleParams.gravity = Gravity.TOP | Gravity.START;
            int screenW = context.getResources().getDisplayMetrics().widthPixels;
            int screenH = context.getResources().getDisplayMetrics().heightPixels;
            bubbleParams.x = Math.max(16, screenW - 156);
            bubbleParams.y = 320;

            bubbleView = new FloatingBubbleOverlay(context, themePrefs, new FloatingBubbleOverlay.BubbleActions() {
                @Override public void onMicTap() { actions.onMicTap(); }
                @Override public void onTextSubmit(String text) { actions.onTextSubmit(text); }
                @Override public void onPauseToggle() { actions.onPauseToggle(); }
                @Override public void onStopTap() { actions.onStopTap(); }

                @Override
                public void onFocusRequested(boolean needFocus) {
                    if (bubbleParams != null && bubbleView != null) {
                        if (needFocus) {
                            bubbleParams.flags &= ~WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
                        } else {
                            bubbleParams.flags |= WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
                        }
                        try {
                            windowManager.updateViewLayout(bubbleView, bubbleParams);
                        } catch (Exception ignored) {
                        }
                    }
                }

                @Override
                public void onDragMove(float dx, float dy, float rawX, float rawY) {
                    if (dismissTargetView != null && dismissTargetView.getVisibility() != View.VISIBLE) {
                        dismissTargetView.setVisibility(View.VISIBLE);
                    }
                    if (bubbleParams != null && bubbleView != null) {
                        bubbleParams.x += Math.round(dx);
                        bubbleParams.y += Math.round(dy);
                        try {
                            windowManager.updateViewLayout(bubbleView, bubbleParams);
                        } catch (Exception ignored) {
                        }
                    }
                }

                @Override
                public void onDragEnd(float rawX, float rawY) {
                    if (dismissTargetView != null) dismissTargetView.setVisibility(View.GONE);
                    int curW = context.getResources().getDisplayMetrics().widthPixels;
                    int curH = context.getResources().getDisplayMetrics().heightPixels;
                    if (isInDismissZone(rawX, rawY, curW, curH)) {
                        actions.onStopTap();
                        return;
                    }
                    if (bubbleParams != null && bubbleView != null) {
                        bubbleParams.x = snapEdgeX(rawX, curW, Math.max(120, bubbleView.getWidth()));
                        try {
                            windowManager.updateViewLayout(bubbleView, bubbleParams);
                        } catch (Exception ignored) {
                        }
                    }
                }
            });
            try {
                windowManager.addView(bubbleView, bubbleParams);
            } catch (Exception ignored) {
            }
            showing = true;
        });
    }

    public void setGlowState(EdgeGlowOverlayView.GlowState state) {
        mainHandler.post(() -> {
            if (edgeGlowView != null) edgeGlowView.setGlowState(state);
            if (bubbleView != null) {
                bubbleView.setPausedState(state == EdgeGlowOverlayView.GlowState.PAUSED);
                bubbleView.setListeningState(state == EdgeGlowOverlayView.GlowState.LISTENING);
            }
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
                if (dismissTargetView != null) {
                    try { windowManager.removeView(dismissTargetView); } catch (Exception ignored) {}
                    dismissTargetView = null;
                }
                if (bubbleView != null) {
                    try { windowManager.removeView(bubbleView); } catch (Exception ignored) {}
                    bubbleView = null;
                }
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
