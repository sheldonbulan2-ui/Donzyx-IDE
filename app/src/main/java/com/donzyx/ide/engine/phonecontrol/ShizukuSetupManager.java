package com.donzyx.ide.engine.phonecontrol;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.IBinder;

import com.donzyx.ide.BuildConfig;

import rikka.shizuku.Shizuku;

/**
 * Manages 1-tap Shizuku detection, permission granting, and AIDL UserService binding.
 * Primary engine for real hardware touches; gracefully reports Accessibility Fallback status.
 */
public class ShizukuSetupManager {
    public static final String SHIZUKU_PACKAGE = "moe.shizuku.privileged.api";
    public static final String SHIZUKU_DOWNLOAD_URL = "https://shizuku.rikka.app/download/";
    public static final int REQUEST_CODE_SHIZUKU = 7021;

    public interface StatusListener {
        void onStatusChanged(StatusSnapshot snapshot);
    }

    public static class StatusSnapshot {
        public final boolean installed;
        public final boolean running;
        public final boolean permissionGranted;
        public final boolean userServiceBound;
        public final boolean accessibilityActive;
        public final String engineLabel;

        public StatusSnapshot(
                boolean installed,
                boolean running,
                boolean permissionGranted,
                boolean userServiceBound,
                boolean accessibilityActive,
                String engineLabel
        ) {
            this.installed = installed;
            this.running = running;
            this.permissionGranted = permissionGranted;
            this.userServiceBound = userServiceBound;
            this.accessibilityActive = accessibilityActive;
            this.engineLabel = engineLabel;
        }
    }

    private final Context context;
    private volatile IPhoneControlService userService;
    private volatile boolean bound = false;
    private volatile boolean autoConnectArmed = true;
    private StatusListener listener;

    private final Shizuku.UserServiceArgs serviceArgs;

    private final ServiceConnection userServiceConnection = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder service) {
            userService = IPhoneControlService.Stub.asInterface(service);
            bound = userService != null;
            notifyListener();
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            userService = null;
            bound = false;
            notifyListener();
        }
    };

    private final Shizuku.OnBinderReceivedListener binderReceivedListener = () -> {
        if (isPermissionGranted()) {
            bindUserService();
        } else if (autoConnectArmed) {
            try {
                if (!Shizuku.isPreV11()) {
                    Shizuku.requestPermission(REQUEST_CODE_SHIZUKU);
                }
            } catch (Throwable ignored) {
            }
        }
        notifyListener();
    };

    private final Shizuku.OnBinderDeadListener binderDeadListener = () -> {
        userService = null;
        bound = false;
        notifyListener();
    };

    private final Shizuku.OnRequestPermissionResultListener permListener = (requestCode, grantResult) -> {
        if (requestCode == REQUEST_CODE_SHIZUKU) {
            if (grantResult == PackageManager.PERMISSION_GRANTED) {
                bindUserService();
            }
            notifyListener();
        }
    };

    public ShizukuSetupManager(Context context) {
        this.context = context.getApplicationContext();
        this.serviceArgs = new Shizuku.UserServiceArgs(
                new ComponentName(this.context.getPackageName(), PhoneControlUserService.class.getName())
        )
                .daemon(false)
                .processNameSuffix("phonecontrol")
                .debuggable(BuildConfig.DEBUG)
                .version(BuildConfig.VERSION_CODE);
        try {
            Shizuku.addBinderReceivedListenerSticky(binderReceivedListener);
            Shizuku.addBinderDeadListener(binderDeadListener);
            Shizuku.addRequestPermissionResultListener(permListener);
        } catch (Throwable ignored) {
        }
    }

    public void setStatusListener(StatusListener listener) {
        this.listener = listener;
        notifyListener();
    }

    public boolean isShizukuInstalled() {
        try {
            context.getPackageManager().getPackageInfo(SHIZUKU_PACKAGE, 0);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    public boolean isShizukuRunning() {
        try {
            return Shizuku.pingBinder();
        } catch (Throwable e) {
            return false;
        }
    }

    public boolean isPermissionGranted() {
        if (!isShizukuRunning()) return false;
        try {
            if (Shizuku.isPreV11()) return false;
            return Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED;
        } catch (Throwable e) {
            return false;
        }
    }

    public IPhoneControlService getUserService() {
        if (userService != null && bound) return userService;
        if (isPermissionGranted()) {
            bindUserService();
        }
        return userService;
    }

    public synchronized void bindUserService() {
        if (bound || !isPermissionGranted()) return;
        try {
            Shizuku.bindUserService(serviceArgs, userServiceConnection);
        } catch (Throwable ignored) {
        }
    }

    public synchronized void unbindUserService() {
        if (!bound) return;
        try {
            Shizuku.unbindUserService(serviceArgs, userServiceConnection, true);
        } catch (Throwable ignored) {
        } finally {
            userService = null;
            bound = false;
        }
    }

    public void requestTouchPermission() {
        if (!isShizukuRunning()) return;
        try {
            if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
                bindUserService();
                notifyListener();
            } else {
                Shizuku.requestPermission(REQUEST_CODE_SHIZUKU);
            }
        } catch (Throwable ignored) {
        }
    }

    public void openShizukuOrDownload() {
        autoConnectArmed = true;
        try {
            if (isShizukuInstalled()) {
                Intent launch = context.getPackageManager().getLaunchIntentForPackage(SHIZUKU_PACKAGE);
                if (launch != null) {
                    launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    context.startActivity(launch);
                    return;
                }
            }
            Intent web = new Intent(Intent.ACTION_VIEW, Uri.parse(SHIZUKU_DOWNLOAD_URL));
            web.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(web);
        } catch (Exception ignored) {
        }
    }

    /**
     * 1-tap smart connect:
     * - Not installed -> opens Shizuku download page
     * - Installed & stopped -> arms auto-connect and launches Shizuku immediately
     * - Running & unauthorized -> prompts Shizuku permission dialog immediately
     * - Running & authorized -> binds AIDL UserService immediately
     */
    public String quickConnect() {
        autoConnectArmed = true;
        if (!isShizukuInstalled()) {
            openShizukuOrDownload();
            return "Opening Shizuku download page...";
        }
        if (!isShizukuRunning()) {
            openShizukuOrDownload();
            return "Opening Shizuku — tap Start inside Shizuku and Donzyx will auto-connect.";
        }
        if (!isPermissionGranted()) {
            requestTouchPermission();
            return "Approve Shizuku permission prompt to connect.";
        }
        bindUserService();
        notifyListener();
        return "Shizuku connected and hardware touches ready.";
    }

    /**
     * Opens Android Developer Options / Wireless Debugging directly for rapid Shizuku pairing.
     */
    public void openWirelessDebuggingSettings() {
        autoConnectArmed = true;
        try {
            Intent dev = new Intent(android.provider.Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS);
            dev.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(dev);
        } catch (Exception e) {
            try {
                Intent fallback = new Intent(android.provider.Settings.ACTION_SETTINGS);
                fallback.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                context.startActivity(fallback);
            } catch (Exception ignored) {
            }
        }
    }

    public StatusSnapshot getSnapshot() {
        boolean installed = isShizukuInstalled();
        boolean running = isShizukuRunning();
        boolean granted = isPermissionGranted();
        boolean accActive = PhoneControlAccessibilityService.isRunning();
        String label;
        if (granted && running) {
            label = "Shizuku Connected • Real Hardware Touches Active";
        } else if (accActive) {
            label = "Accessibility Fallback Active";
        } else if (running) {
            label = "Shizuku Running • Tap Grant Access";
        } else if (installed) {
            label = "Shizuku Stopped • Launch Shizuku Service";
        } else {
            label = "Shizuku Not Installed";
        }
        return new StatusSnapshot(installed, running, granted, bound, accActive, label);
    }

    public void notifyListener() {
        StatusListener l = listener;
        if (l != null) {
            l.onStatusChanged(getSnapshot());
        }
    }

    public void release() {
        unbindUserService();
        try {
            Shizuku.removeBinderReceivedListener(binderReceivedListener);
            Shizuku.removeBinderDeadListener(binderDeadListener);
            Shizuku.removeRequestPermissionResultListener(permListener);
        } catch (Throwable ignored) {
        }
    }
}
