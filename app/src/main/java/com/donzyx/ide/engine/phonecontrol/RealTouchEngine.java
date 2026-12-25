package com.donzyx.ide.engine.phonecontrol;

import android.accessibilityservice.AccessibilityService;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Rect;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.view.KeyEvent;
import android.view.WindowManager;
import android.view.WindowMetrics;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Executes real system-level touch, swipe, typing, key, and app-launch events.
 * Primary: Shizuku privileged AIDL UserService.
 * Fallback: PhoneControlAccessibilityService dispatchGesture().
 */
public class RealTouchEngine {
    private final Context context;
    private final ShizukuSetupManager shizuku;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    public RealTouchEngine(Context context, ShizukuSetupManager shizuku) {
        this.context = context.getApplicationContext();
        this.shizuku = shizuku;
    }

    public static int clampCoordinate(int value, int max) {
        if (max <= 1) return 0;
        return Math.max(0, Math.min(max - 1, value));
    }

    public static boolean needsClipboardPaste(String text) {
        if (text == null || text.isEmpty()) return false;
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (ch == '\n' || ch == '\r' || ch == '\t' || ch > 126 || ch < 32) {
                return true;
            }
            if ("\"'`$\\;|&<>(){}[]#*?!~".indexOf(ch) >= 0) {
                return true;
            }
        }
        return false;
    }

    @SuppressWarnings("deprecation")
    public int[] getScreenSize() {
        WindowManager wm = (WindowManager) context.getSystemService(Context.WINDOW_SERVICE);
        if (wm == null) return new int[]{1080, 2400};
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            WindowMetrics metrics = wm.getCurrentWindowMetrics();
            Rect bounds = metrics.getBounds();
            return new int[]{Math.max(1, bounds.width()), Math.max(1, bounds.height())};
        }
        DisplayMetrics dm = new DisplayMetrics();
        wm.getDefaultDisplay().getRealMetrics(dm);
        return new int[]{Math.max(1, dm.widthPixels), Math.max(1, dm.heightPixels)};
    }

    public boolean tapSync(int rawX, int rawY) {
        int[] sz = getScreenSize();
        int x = clampCoordinate(rawX, sz[0]);
        int y = clampCoordinate(rawY, sz[1]);
        IPhoneControlService svc = shizuku.getUserService();
        if (svc != null) {
            try {
                return svc.execCommand("input tap " + x + " " + y) == 0;
            } catch (Exception ignored) {
            }
        }
        PhoneControlAccessibilityService acc = PhoneControlAccessibilityService.getInstance();
        return acc != null && acc.performTap(x, y);
    }

    public boolean longPressSync(int rawX, int rawY, int durationMs) {
        int[] sz = getScreenSize();
        int x = clampCoordinate(rawX, sz[0]);
        int y = clampCoordinate(rawY, sz[1]);
        int dur = Math.max(400, durationMs);
        IPhoneControlService svc = shizuku.getUserService();
        if (svc != null) {
            try {
                return svc.execCommand("input swipe " + x + " " + y + " " + x + " " + y + " " + dur) == 0;
            } catch (Exception ignored) {
            }
        }
        PhoneControlAccessibilityService acc = PhoneControlAccessibilityService.getInstance();
        return acc != null && acc.performSwipe(x, y, x, y, dur);
    }

    public boolean swipeSync(int x1, int y1, int x2, int y2, int durationMs) {
        int[] sz = getScreenSize();
        int cx1 = clampCoordinate(x1, sz[0]);
        int cy1 = clampCoordinate(y1, sz[1]);
        int cx2 = clampCoordinate(x2, sz[0]);
        int cy2 = clampCoordinate(y2, sz[1]);
        int dur = Math.max(100, durationMs);
        IPhoneControlService svc = shizuku.getUserService();
        if (svc != null) {
            try {
                return svc.execCommand("input swipe " + cx1 + " " + cy1 + " " + cx2 + " " + cy2 + " " + dur) == 0;
            } catch (Exception ignored) {
            }
        }
        PhoneControlAccessibilityService acc = PhoneControlAccessibilityService.getInstance();
        return acc != null && acc.performSwipe(cx1, cy1, cx2, cy2, dur);
    }

    public boolean typeTextSync(String text) {
        if (text == null || text.isEmpty()) return false;
        IPhoneControlService svc = shizuku.getUserService();
        if (svc == null) {
            PhoneControlAccessibilityService acc = PhoneControlAccessibilityService.getInstance();
            return acc != null && acc.setFocusedText(text);
        }

        if (needsClipboardPaste(text)) {
            mainHandler.post(() -> {
                ClipboardManager cm = (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
                if (cm != null) {
                    cm.setPrimaryClip(ClipData.newPlainText("donzyx_input", text));
                }
            });
            try {
                Thread.sleep(140L);
                return svc.execCommand("input keyevent " + KeyEvent.KEYCODE_PASTE) == 0;
            } catch (Exception ignored) {
                return false;
            }
        }

        String escaped = text.replace(" ", "%s");
        try {
            return svc.execCommand("input text \"" + escaped + "\"") == 0;
        } catch (Exception ignored) {
            return false;
        }
    }

    public boolean pressKeySync(int keyCode) {
        IPhoneControlService svc = shizuku.getUserService();
        if (svc != null) {
            try {
                return svc.execCommand("input keyevent " + keyCode) == 0;
            } catch (Exception ignored) {
            }
        }
        PhoneControlAccessibilityService acc = PhoneControlAccessibilityService.getInstance();
        if (acc != null) {
            if (keyCode == KeyEvent.KEYCODE_BACK) {
                return acc.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK);
            } else if (keyCode == KeyEvent.KEYCODE_HOME) {
                return acc.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME);
            } else if (keyCode == KeyEvent.KEYCODE_APP_SWITCH) {
                return acc.performGlobalAction(AccessibilityService.GLOBAL_ACTION_RECENTS);
            } else if (keyCode == KeyEvent.KEYCODE_ENTER || keyCode == KeyEvent.KEYCODE_SEARCH) {
                return acc.submitImeEnter();
            }
        }
        return false;
    }

    public boolean copyToClipboardSync(String text) {
        if (text == null) return false;
        mainHandler.post(() -> {
            ClipboardManager cm = (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(ClipData.newPlainText("donzyx_phone_control", text));
            }
        });
        return true;
    }

    public boolean tapByTextOrIdSync(String query) {
        PhoneControlAccessibilityService acc = PhoneControlAccessibilityService.getInstance();
        return acc != null && acc.tapByTextOrId(query);
    }

    public boolean openNotificationsSync() {
        PhoneControlAccessibilityService acc = PhoneControlAccessibilityService.getInstance();
        return acc != null && acc.openNotifications();
    }

    public boolean openQuickSettingsSync() {
        PhoneControlAccessibilityService acc = PhoneControlAccessibilityService.getInstance();
        return acc != null && acc.openQuickSettings();
    }

    public boolean returnToDonzyxIdeSync() {
        return launchAppSync(context.getPackageName());
    }

    public boolean launchAppSync(String packageName) {
        if (packageName == null || packageName.trim().isEmpty()) return false;
        String pkg = packageName.trim();
        try {
            Intent launch = context.getPackageManager().getLaunchIntentForPackage(pkg);
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                context.startActivity(launch);
                return true;
            }
        } catch (Exception ignored) {
        }
        IPhoneControlService svc = shizuku.getUserService();
        if (svc != null && pkg.matches("[a-zA-Z0-9._]+")) {
            try {
                return svc.execCommand("monkey -p " + pkg + " -c android.intent.category.LAUNCHER 1") == 0;
            } catch (Exception ignored) {
            }
        }
        return false;
    }

    public void tapAsync(int x, int y) {
        executor.execute(() -> tapSync(x, y));
    }
}
