package com.donzyx.ide.engine.phonecontrol;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.graphics.Bitmap;
import android.graphics.Path;
import android.graphics.Rect;
import android.hardware.HardwareBuffer;
import android.os.Build;
import android.os.Bundle;
import android.util.Base64;
import android.view.Display;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

import androidx.annotation.NonNull;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * AccessibilityService powering zero-Shizuku Phone Control:
 * - Android 11+ (API 30+) zero-popup ephemeral screenshot capture (`takeScreenshotSync`)
 * - Semantic `tapByTextOrId` (direct Accessibility click immune to coordinate drift)
 * - Priority-ordered 150-node UI tree (clickable/editable/scrollable nodes first)
 * - IME Enter / Search button submit (`submitImeEnter`), Notifications & Quick Settings
 * - Global hardware key listener for emergency kill switch (double Vol-Down / double Esc)
 */
public class PhoneControlAccessibilityService extends AccessibilityService {
    private static volatile PhoneControlAccessibilityService instance;
    private static volatile Runnable emergencyStopCallback;
    private final SafetyGuard.KillSwitchTracker killTracker = new SafetyGuard.KillSwitchTracker();

    public static PhoneControlAccessibilityService getInstance() {
        return instance;
    }

    public static boolean isRunning() {
        return instance != null;
    }

    public static void setEmergencyStopCallback(Runnable callback) {
        emergencyStopCallback = callback;
    }

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        instance = this;
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        // Ephemeral on-demand inspection only — zero logging or disk retention.
    }

    @Override
    public void onInterrupt() {
        killTracker.reset();
    }

    @Override
    protected boolean onKeyEvent(KeyEvent event) {
        if (event != null && event.getAction() == KeyEvent.ACTION_DOWN) {
            long now = System.currentTimeMillis();
            boolean triggered = false;
            if (event.getKeyCode() == KeyEvent.KEYCODE_VOLUME_DOWN) {
                triggered = killTracker.onVolumeDownPress(now);
            } else if (event.getKeyCode() == KeyEvent.KEYCODE_ESCAPE) {
                triggered = killTracker.onEscapePress(now);
            }
            if (triggered) {
                Runnable stop = emergencyStopCallback;
                if (stop != null) {
                    stop.run();
                }
                return true;
            }
        }
        return super.onKeyEvent(event);
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        if (instance == this) {
            instance = null;
        }
    }

    public boolean performTap(int x, int y) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return false;
        Path path = new Path();
        path.moveTo(x, y);
        GestureDescription gesture = new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(path, 0, 60))
                .build();
        return dispatchGesture(gesture, null, null);
    }

    public boolean performSwipe(int x1, int y1, int x2, int y2, int durationMs) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return false;
        Path path = new Path();
        path.moveTo(x1, y1);
        path.lineTo(x2, y2);
        GestureDescription gesture = new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(path, 0, Math.max(80, durationMs)))
                .build();
        return dispatchGesture(gesture, null, null);
    }

    /**
     * Semantic click by visible text, contentDescription, or resource-id (no Shizuku needed).
     */
    public boolean tapByTextOrId(String query) {
        if (query == null || query.trim().isEmpty()) return false;
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return false;
        String needle = query.trim().toLowerCase(Locale.US);
        AccessibilityNodeInfo hit = findBestMatchingNode(root, needle, 0);
        if (hit == null) return false;
        AccessibilityNodeInfo clickable = hit;
        int hops = 0;
        while (clickable != null && !clickable.isClickable() && hops < 5) {
            clickable = clickable.getParent();
            hops++;
        }
        if (clickable != null && clickable.isClickable()) {
            if (clickable.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                return true;
            }
        }
        Rect r = new Rect();
        hit.getBoundsInScreen(r);
        if (r.width() > 0 && r.height() > 0) {
            return performTap(r.centerX(), r.centerY());
        }
        return false;
    }

    private AccessibilityNodeInfo findBestMatchingNode(AccessibilityNodeInfo node, String needle, int depth) {
        if (node == null || depth > 18) return null;
        String t = node.getText() != null ? node.getText().toString().trim().toLowerCase(Locale.US) : "";
        String d = node.getContentDescription() != null ? node.getContentDescription().toString().trim().toLowerCase(Locale.US) : "";
        String id = node.getViewIdResourceName() != null ? node.getViewIdResourceName().toLowerCase(Locale.US) : "";
        if (t.equals(needle) || d.equals(needle) || id.endsWith("/" + needle) || id.equals(needle)) {
            return node;
        }
        AccessibilityNodeInfo partial = null;
        if ((!t.isEmpty() && t.contains(needle)) || (!d.isEmpty() && d.contains(needle)) || (!id.isEmpty() && id.contains(needle))) {
            partial = node;
        }
        for (int i = 0; i < node.getChildCount(); i++) {
            AccessibilityNodeInfo childHit = findBestMatchingNode(node.getChild(i), needle, depth + 1);
            if (childHit != null) {
                String ct = childHit.getText() != null ? childHit.getText().toString().trim().toLowerCase(Locale.US) : "";
                String cd = childHit.getContentDescription() != null ? childHit.getContentDescription().toString().trim().toLowerCase(Locale.US) : "";
                if (ct.equals(needle) || cd.equals(needle)) return childHit;
                if (partial == null) partial = childHit;
            }
        }
        return partial;
    }

    public boolean setFocusedText(String text) {
        if (text == null) return false;
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return false;
        AccessibilityNodeInfo target = findEditableTarget(root);
        if (target == null) return false;
        Bundle args = new Bundle();
        args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text);
        return target.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args);
    }

    private AccessibilityNodeInfo findEditableTarget(AccessibilityNodeInfo node) {
        if (node == null) return null;
        if (node.isEditable() && node.isFocused()) return node;
        for (int i = 0; i < node.getChildCount(); i++) {
            AccessibilityNodeInfo hit = findEditableTarget(node.getChild(i));
            if (hit != null && hit.isFocused()) return hit;
        }
        if (node.isEditable()) return node;
        for (int i = 0; i < node.getChildCount(); i++) {
            AccessibilityNodeInfo hit = findEditableTarget(node.getChild(i));
            if (hit != null) return hit;
        }
        return null;
    }

    public String getActivePackageName() {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null || root.getPackageName() == null) return "";
        return root.getPackageName().toString();
    }

    public boolean openNotifications() {
        return performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS);
    }

    public boolean openQuickSettings() {
        return performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS);
    }

    /**
     * Android 11+ (API 30+) zero-popup ephemeral screenshot capture via AccessibilityService.
     * Works without Shizuku and without MediaProjection consent prompts!
     * Immediately recycles Bitmap & HardwareBuffer — strict zero disk retention.
     */
    public ScreenVisionCaptureManager.EncodedFrame takeScreenshotSync(int maxHeightPx, int jpegQuality) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null;
        CountDownLatch latch = new CountDownLatch(1);
        AtomicReference<ScreenVisionCaptureManager.EncodedFrame> ref = new AtomicReference<>(null);
        try {
            takeScreenshot(Display.DEFAULT_DISPLAY, getMainExecutor(), new TakeScreenshotCallback() {
                @Override
                public void onSuccess(@NonNull ScreenshotResult screenshot) {
                    HardwareBuffer buffer = screenshot.getHardwareBuffer();
                    Bitmap hwBmp = null;
                    Bitmap softBmp = null;
                    Bitmap scaled = null;
                    try {
                        hwBmp = Bitmap.wrapHardwareBuffer(buffer, screenshot.getColorSpace());
                        if (hwBmp != null) {
                            softBmp = hwBmp.copy(Bitmap.Config.ARGB_8888, false);
                            if (softBmp != null) {
                                int w = softBmp.getWidth();
                                int h = softBmp.getHeight();
                                Bitmap toEncode = softBmp;
                                if (h > maxHeightPx && h > 0) {
                                    float ratio = (float) maxHeightPx / (float) h;
                                    int nw = Math.max(1, Math.round(w * ratio));
                                    scaled = Bitmap.createScaledBitmap(softBmp, nw, maxHeightPx, true);
                                    toEncode = scaled;
                                }
                                ByteArrayOutputStream baos = new ByteArrayOutputStream();
                                toEncode.compress(Bitmap.CompressFormat.JPEG, jpegQuality, baos);
                                String b64 = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP);
                                ref.set(new ScreenVisionCaptureManager.EncodedFrame(b64, toEncode.getWidth(), toEncode.getHeight()));
                            }
                        }
                    } catch (Throwable ignored) {
                    } finally {
                        if (scaled != null && scaled != softBmp) scaled.recycle();
                        if (softBmp != null) softBmp.recycle();
                        if (hwBmp != null) hwBmp.recycle();
                        try { buffer.close(); } catch (Exception ignored) {}
                        latch.countDown();
                    }
                }

                @Override
                public void onFailure(int errorCode) {
                    latch.countDown();
                }
            });
            latch.await(1800L, TimeUnit.MILLISECONDS);
        } catch (Throwable ignored) {
        }
        return ref.get();
    }

    /**
     * Submits the active editable input without Shizuku:
     * 1) API 30+ AccessibilityAction.ACTION_IME_ENTER
     * 2) Fallback: taps a visible clickable Search / Go / Done / Enter button on screen
     */
    public boolean submitImeEnter() {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return false;
        AccessibilityNodeInfo editable = findEditableTarget(root);
        if (editable != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            if (editable.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.getId())) {
                return true;
            }
        }
        AccessibilityNodeInfo submitBtn = findSubmitButton(root);
        if (submitBtn != null) {
            return submitBtn.performAction(AccessibilityNodeInfo.ACTION_CLICK);
        }
        return false;
    }

    private AccessibilityNodeInfo findSubmitButton(AccessibilityNodeInfo node) {
        if (node == null) return null;
        if (node.isClickable()) {
            String t = node.getText() != null ? node.getText().toString().trim().toLowerCase(Locale.US) : "";
            String d = node.getContentDescription() != null ? node.getContentDescription().toString().trim().toLowerCase(Locale.US) : "";
            String id = node.getViewIdResourceName() != null ? node.getViewIdResourceName().toLowerCase(Locale.US) : "";
            if (t.equals("search") || t.equals("go") || t.equals("done")
                    || d.equals("search") || d.equals("go") || d.equals("submit")
                    || id.contains("search_button") || id.contains("btn_search") || id.contains("ime_action")) {
                return node;
            }
        }
        for (int i = 0; i < node.getChildCount(); i++) {
            AccessibilityNodeInfo hit = findSubmitButton(node.getChild(i));
            if (hit != null) return hit;
        }
        return null;
    }

    /**
     * Priority-ordered 150-node UI tree: interactive (clickable/editable/scrollable) elements first
     * so bottom action buttons in heavy apps are never truncated.
     */
    public String dumpUiTreeJson() {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return "[]";
        List<JSONObject> interactive = new ArrayList<>();
        List<JSONObject> passive = new ArrayList<>();
        collectNodes(root, interactive, passive, 0);
        JSONArray out = new JSONArray();
        for (JSONObject o : interactive) {
            if (out.length() >= 150) break;
            out.put(o);
        }
        for (JSONObject o : passive) {
            if (out.length() >= 150) break;
            out.put(o);
        }
        return out.toString();
    }

    private void collectNodes(AccessibilityNodeInfo node, List<JSONObject> interactive, List<JSONObject> passive, int depth) {
        if (node == null || depth > 18 || (interactive.size() + passive.size()) >= 220) return;
        try {
            boolean isInteractive = node.isClickable() || node.isEditable() || node.isScrollable();
            boolean hasText = (node.getText() != null && node.getText().length() > 0)
                    || (node.getContentDescription() != null && node.getContentDescription().length() > 0);
            if (isInteractive || hasText) {
                Rect r = new Rect();
                node.getBoundsInScreen(r);
                if (r.width() > 0 && r.height() > 0) {
                    JSONObject o = new JSONObject();
                    String txt = node.getText() != null ? node.getText().toString() : "";
                    String desc = node.getContentDescription() != null ? node.getContentDescription().toString() : "";
                    String rid = node.getViewIdResourceName() != null ? node.getViewIdResourceName() : "";
                    if (!txt.isEmpty()) o.put("t", txt.length() > 100 ? txt.substring(0, 100) : txt);
                    if (!desc.isEmpty()) o.put("d", desc.length() > 80 ? desc.substring(0, 80) : desc);
                    if (!rid.isEmpty()) {
                        int slash = rid.indexOf('/');
                        o.put("id", slash >= 0 ? rid.substring(slash + 1) : rid);
                    }
                    if (node.isClickable()) o.put("c", true);
                    if (node.isEditable()) o.put("e", true);
                    if (node.isScrollable()) o.put("s", true);
                    JSONArray bounds = new JSONArray();
                    bounds.put(r.left).put(r.top).put(r.right).put(r.bottom);
                    o.put("b", bounds);
                    if (isInteractive) interactive.add(o);
                    else passive.add(o);
                }
            }
            for (int i = 0; i < node.getChildCount(); i++) {
                collectNodes(node.getChild(i), interactive, passive, depth + 1);
            }
        } catch (Exception ignored) {
        }
    }
}
