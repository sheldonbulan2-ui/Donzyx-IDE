package com.donzyx.ide.engine.phonecontrol;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.graphics.Path;
import android.graphics.Rect;
import android.os.Build;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Optional fallback AccessibilityService for devices where Shizuku is temporarily inactive,
 * AND global hardware key listener for emergency kill switch (double Volume Down / double Escape).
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
        // Ephemeral inspection is performed on demand only — nothing logged or stored.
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
            String t = node.getText() != null ? node.getText().toString().trim().toLowerCase() : "";
            String d = node.getContentDescription() != null ? node.getContentDescription().toString().trim().toLowerCase() : "";
            String id = node.getViewIdResourceName() != null ? node.getViewIdResourceName().toLowerCase() : "";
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

    public String dumpUiTreeJson() {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return "[]";
        JSONArray nodes = new JSONArray();
        collectNodes(root, nodes, 0);
        return nodes.toString();
    }

    private void collectNodes(AccessibilityNodeInfo node, JSONArray out, int depth) {
        if (node == null || depth > 14 || out.length() >= 80) return;
        try {
            boolean useful = node.isClickable() || node.isEditable() || node.isScrollable()
                    || (node.getText() != null && node.getText().length() > 0)
                    || (node.getContentDescription() != null && node.getContentDescription().length() > 0);
            if (useful) {
                Rect r = new Rect();
                node.getBoundsInScreen(r);
                if (r.width() > 0 && r.height() > 0) {
                    JSONObject o = new JSONObject();
                    o.put("t", node.getText() != null ? node.getText().toString() : "");
                    o.put("d", node.getContentDescription() != null ? node.getContentDescription().toString() : "");
                    o.put("id", node.getViewIdResourceName() != null ? node.getViewIdResourceName() : "");
                    o.put("c", node.isClickable());
                    o.put("e", node.isEditable());
                    JSONArray bounds = new JSONArray();
                    bounds.put(r.left).put(r.top).put(r.right).put(r.bottom);
                    o.put("b", bounds);
                    out.put(o);
                }
            }
            for (int i = 0; i < node.getChildCount(); i++) {
                collectNodes(node.getChild(i), out, depth + 1);
            }
        } catch (Exception ignored) {
        }
    }
}
