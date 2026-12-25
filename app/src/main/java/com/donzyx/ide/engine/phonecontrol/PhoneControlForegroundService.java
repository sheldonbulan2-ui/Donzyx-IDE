package com.donzyx.ide.engine.phonecontrol;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;

import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;
import androidx.core.app.ServiceCompat;
import androidx.core.content.ContextCompat;

import com.donzyx.ide.AppContainer;
import com.donzyx.ide.DonzyxApplication;
import com.donzyx.ide.MainActivity;

/**
 * Persistent foreground service hosting Phone Control overlays, Voice/Text control,
 * and emergency STOP controls across other apps (API 26–35 compatible).
 */
public class PhoneControlForegroundService extends Service {
    public static final String CHANNEL_ID = "donzyx_phone_control_channel";
    public static final int NOTIFICATION_ID = 9412;
    public static final String ACTION_START = "com.donzyx.ide.PHONE_CONTROL_START";
    public static final String ACTION_STOP = "com.donzyx.ide.PHONE_CONTROL_STOP";
    public static final String ACTION_TOGGLE_PAUSE = "com.donzyx.ide.PHONE_CONTROL_TOGGLE_PAUSE";
    public static final String EXTRA_GOAL = "extra_goal";

    public static void startSession(Context context, String goal) {
        Intent intent = new Intent(context, PhoneControlForegroundService.class);
        intent.setAction(ACTION_START);
        if (goal != null) intent.putExtra(EXTRA_GOAL, goal);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.startForegroundService(intent);
        } else {
            context.startService(intent);
        }
    }

    public static void stopSession(Context context) {
        Intent intent = new Intent(context, PhoneControlForegroundService.class);
        intent.setAction(ACTION_STOP);
        try {
            context.startService(intent);
        } catch (Exception ignored) {
            context.stopService(new Intent(context, PhoneControlForegroundService.class));
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        createChannel();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent != null ? intent.getAction() : ACTION_START;
        AppContainer container = ((DonzyxApplication) getApplication()).getContainer();

        if (ACTION_STOP.equals(action)) {
            container.getPhoneControlAgentLoop().stopImmediately();
            stopForeground(STOP_FOREGROUND_REMOVE);
            stopSelf();
            return START_NOT_STICKY;
        }

        if (ACTION_TOGGLE_PAUSE.equals(action)) {
            boolean nextPaused = !container.getPhoneControlAgentLoop().isPaused();
            container.getPhoneControlAgentLoop().setPaused(nextPaused);
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (nm != null) {
                nm.notify(NOTIFICATION_ID, buildNotification(nextPaused));
            }
            return START_STICKY;
        }

        if (!container.getOverlayThemePrefs().isPhoneControlEnabled()) {
            stopSelf();
            return START_NOT_STICKY;
        }

        Notification notification = buildNotification(false);
        int fgsType = 0;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            fgsType = ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE;
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                fgsType |= ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE;
            }
            if (container.getScreenVisionCaptureManager().hasMediaProjectionConsent()) {
                fgsType |= ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION;
            }
        }
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgsType);

        PhoneControlAccessibilityService.setEmergencyStopCallback(() -> stopSession(getApplicationContext()));

        container.getVoiceTextControlManager().setListener(new VoiceTextControlManager.TranscriptListener() {
            @Override
            public void onListeningChanged(boolean listening) {
                container.getPhoneControlOverlayManager().setGlowState(
                        listening ? EdgeGlowOverlayView.GlowState.LISTENING
                                : (container.getPhoneControlAgentLoop().isPaused()
                                ? EdgeGlowOverlayView.GlowState.PAUSED
                                : EdgeGlowOverlayView.GlowState.ACTIVE)
                );
            }

            @Override
            public void onPartialTranscript(String partialText) {
                container.getPhoneControlOverlayManager().showHudAndHighlight("Hearing: " + partialText, null);
            }

            @Override
            public void onInstructionSubmitted(String instruction, boolean fromVoice) {
                if (!container.getPhoneControlAgentLoop().isRunning()) {
                    container.getPhoneControlAgentLoop().startGoal(instruction);
                } else {
                    container.getPhoneControlOverlayManager().showHudAndHighlight("Updated: " + instruction, null);
                }
            }

            @Override
            public void onVoiceError(String message) {
                container.getPhoneControlOverlayManager().showHudAndHighlight(message, null);
            }
        });

        container.getPhoneControlOverlayManager().showOverlays(new FloatingBubbleOverlay.BubbleActions() {
            @Override
            public void onMicTap() {
                if (container.getVoiceTextControlManager().isListening()) {
                    container.getVoiceTextControlManager().stopListening();
                } else {
                    container.getVoiceTextControlManager().startListening();
                }
            }

            @Override
            public void onTextSubmit(String text) {
                container.getVoiceTextControlManager().submitTextInstruction(text);
            }

            @Override
            public void onPauseToggle() {
                boolean next = !container.getPhoneControlAgentLoop().isPaused();
                container.getPhoneControlAgentLoop().setPaused(next);
            }

            @Override
            public void onStopTap() {
                stopSession(getApplicationContext());
            }

            @Override public void onDragMove(float dx, float dy, float rawX, float rawY) {}
            @Override public void onDragEnd(float rawX, float rawY) {}
        });

        String goal = intent != null ? intent.getStringExtra(EXTRA_GOAL) : null;
        if (goal != null && !goal.trim().isEmpty()) {
            container.getPhoneControlAgentLoop().startGoal(goal);
        } else {
            container.getPhoneControlOverlayManager().showHudAndHighlight("Phone Control Ready • Tap Mic or Text", null);
        }

        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        AppContainer container = ((DonzyxApplication) getApplication()).getContainer();
        container.getPhoneControlAgentLoop().stopImmediately();
        PhoneControlAccessibilityService.setEmergencyStopCallback(null);
        super.onDestroy();
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private void createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel ch = new NotificationChannel(
                    CHANNEL_ID,
                    "Phone Control",
                    NotificationManager.IMPORTANCE_LOW
            );
            ch.setDescription("Phone Control active session & emergency STOP");
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (nm != null) nm.createNotificationChannel(ch);
        }
    }

    private Notification buildNotification(boolean paused) {
        Intent openIntent = new Intent(this, MainActivity.class);
        PendingIntent openPi = PendingIntent.getActivity(
                this, 0, openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        Intent pauseIntent = new Intent(this, PhoneControlForegroundService.class).setAction(ACTION_TOGGLE_PAUSE);
        PendingIntent pausePi = PendingIntent.getService(
                this, 2, pauseIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        Intent stopIntent = new Intent(this, PhoneControlForegroundService.class).setAction(ACTION_STOP);
        PendingIntent stopPi = PendingIntent.getService(
                this, 1, stopIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        return new NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_menu_compass)
                .setContentTitle(paused ? "Phone Control Paused" : "Phone Control Active")
                .setContentText("RAM-only vision • Pause/Stop here or Double Vol-Down")
                .setContentIntent(openPi)
                .setOngoing(true)
                .addAction(paused ? android.R.drawable.ic_media_play : android.R.drawable.ic_media_pause, paused ? "RESUME" : "PAUSE", pausePi)
                .addAction(android.R.drawable.ic_delete, "STOP", stopPi)
                .build();
    }
}
