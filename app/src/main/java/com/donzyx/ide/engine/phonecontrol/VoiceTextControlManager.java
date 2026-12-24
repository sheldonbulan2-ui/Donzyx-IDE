package com.donzyx.ide.engine.phonecontrol;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;

import androidx.core.content.ContextCompat;

import java.util.ArrayList;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * Real-time Voice <-> Text instruction manager with thread-safe steering queue.
 * Streams Android SpeechRecognizer partial & final transcripts strictly in memory — zero disk audio files.
 */
public class VoiceTextControlManager {
    public interface TranscriptListener {
        void onListeningChanged(boolean listening);
        void onPartialTranscript(String partialText);
        void onInstructionSubmitted(String instruction, boolean fromVoice);
        void onVoiceError(String message);
    }

    private final Context context;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ConcurrentLinkedQueue<String> instructionQueue = new ConcurrentLinkedQueue<>();
    private SpeechRecognizer recognizer;
    private TranscriptListener listener;
    private volatile boolean listening = false;
    private volatile boolean continuousMode = false;
    private volatile boolean userStopped = false;
    private volatile String latestInstruction = "";
    private volatile String lastEarlyIntent = "";

    public VoiceTextControlManager(Context context) {
        this.context = context.getApplicationContext();
    }

    public void setListener(TranscriptListener listener) {
        this.listener = listener;
    }

    public boolean isListening() {
        return listening;
    }

    public boolean isContinuousMode() {
        return continuousMode;
    }

    public void setContinuousMode(boolean enabled) {
        this.continuousMode = enabled;
    }

    /**
     * Extracts clear act-while-speaking intents early from partial transcripts.
     */
    public static String detectEarlyIntent(String partial) {
        if (partial == null) return "";
        String lower = partial.trim().toLowerCase(java.util.Locale.US);
        if (lower.startsWith("open ") && lower.length() >= 8) return partial.trim();
        if (lower.startsWith("wait") || lower.startsWith("stop") || lower.startsWith("cancel")) return partial.trim();
        if (lower.startsWith("scroll ") && lower.length() >= 10) return partial.trim();
        if (lower.startsWith("go back") || lower.startsWith("go home")) return partial.trim();
        return "";
    }

    public void submitTextInstruction(String text) {
        if (text == null || text.trim().isEmpty()) return;
        String clean = text.trim();
        latestInstruction = clean;
        instructionQueue.add(clean);
        if (listener != null) {
            mainHandler.post(() -> listener.onInstructionSubmitted(clean, false));
        }
    }

    public String pollPendingInstruction() {
        return instructionQueue.poll();
    }

    public String getLatestInstruction() {
        return latestInstruction;
    }

    public void clearQueue() {
        instructionQueue.clear();
        latestInstruction = "";
    }

    public void startListening() {
        userStopped = false;
        lastEarlyIntent = "";
        mainHandler.post(() -> {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                if (listener != null) listener.onVoiceError("Microphone permission required.");
                return;
            }
            if (!SpeechRecognizer.isRecognitionAvailable(context)) {
                if (listener != null) listener.onVoiceError("Speech recognition unavailable on this device.");
                return;
            }
            stopListeningInternal();
            try {
                recognizer = SpeechRecognizer.createSpeechRecognizer(context);
                recognizer.setRecognitionListener(new RecognitionListener() {
                    @Override public void onReadyForSpeech(Bundle params) { setListening(true); }
                    @Override public void onBeginningOfSpeech() {}
                    @Override public void onRmsChanged(float rmsdB) {}
                    @Override public void onBufferReceived(byte[] buffer) {}
                    @Override public void onEndOfSpeech() { setListening(false); }

                    @Override
                    public void onError(int error) {
                        setListening(false);
                        boolean recoverable = error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT;
                        if (continuousMode && !userStopped && recoverable) {
                            mainHandler.postDelayed(VoiceTextControlManager.this::startListening, 350L);
                            return;
                        }
                        if (listener != null) listener.onVoiceError("Voice error code: " + error);
                    }

                    @Override
                    public void onResults(Bundle results) {
                        setListening(false);
                        ArrayList<String> list = results != null ? results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION) : null;
                        if (list != null && !list.isEmpty()) {
                            String spoken = list.get(0).trim();
                            if (!spoken.isEmpty()) {
                                latestInstruction = spoken;
                                instructionQueue.add(spoken);
                                if (listener != null) listener.onInstructionSubmitted(spoken, true);
                            }
                        }
                        if (continuousMode && !userStopped) {
                            mainHandler.postDelayed(VoiceTextControlManager.this::startListening, 300L);
                        }
                    }

                    @Override
                    public void onPartialResults(Bundle partialResults) {
                        ArrayList<String> list = partialResults != null ? partialResults.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION) : null;
                        if (list != null && !list.isEmpty()) {
                            String partial = list.get(0).trim();
                            if (!partial.isEmpty()) {
                                if (listener != null) listener.onPartialTranscript(partial);
                                String early = detectEarlyIntent(partial);
                                if (!early.isEmpty() && !early.equalsIgnoreCase(lastEarlyIntent)) {
                                    lastEarlyIntent = early;
                                    instructionQueue.add(early);
                                }
                            }
                        }
                    }

                    @Override public void onEvent(int eventType, Bundle params) {}
                });

                Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
                intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
                intent.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
                recognizer.startListening(intent);
                setListening(true);
            } catch (Exception e) {
                setListening(false);
                if (listener != null) listener.onVoiceError("Could not start voice: " + e.getMessage());
            }
        });
    }

    public void stopListening() {
        userStopped = true;
        mainHandler.post(this::stopListeningInternal);
    }

    private void stopListeningInternal() {
        if (recognizer != null) {
            try {
                recognizer.cancel();
                recognizer.destroy();
            } catch (Exception ignored) {
            }
            recognizer = null;
        }
        setListening(false);
    }

    private void setListening(boolean val) {
        listening = val;
        if (listener != null) {
            listener.onListeningChanged(val);
        }
    }

    public void release() {
        stopListening();
        clearQueue();
    }
}
