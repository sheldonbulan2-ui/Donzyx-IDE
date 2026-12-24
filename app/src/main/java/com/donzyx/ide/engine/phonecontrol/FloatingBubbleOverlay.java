package com.donzyx.ide.engine.phonecontrol;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Draggable floating bubble visible over other apps with edge snapping and expandable control bar:
 * - Voice Mic
 * - Text Input steering bar
 * - Pause / User Takeover
 * - Red STOP
 * - Minimize
 */
public class FloatingBubbleOverlay extends LinearLayout {
    public interface BubbleActions {
        void onMicTap();
        void onTextSubmit(String text);
        void onPauseToggle();
        void onStopTap();
        void onDragMove(float dx, float dy, float rawX, float rawY);
        void onDragEnd(float rawX, float rawY);
        default void onFocusRequested(boolean needFocus) {}
    }

    private final BubbleActions actions;
    private final OverlayThemePrefs themePrefs;
    private final TextView bubbleIcon;
    private final LinearLayout expandedPanel;
    private final LinearLayout textRow;
    private final Button pauseBtn;
    private final Button micBtn;
    private boolean expanded = false;
    private boolean paused = false;
    private boolean listening = false;
    private float downRawX;
    private float downRawY;
    private boolean moved;

    public FloatingBubbleOverlay(Context context, OverlayThemePrefs themePrefs, BubbleActions actions) {
        super(context);
        this.themePrefs = themePrefs;
        this.actions = actions;
        setOrientation(VERTICAL);
        setGravity(Gravity.END);

        bubbleIcon = new TextView(context);
        bubbleIcon.setText("PC");
        bubbleIcon.setTextSize(14f);
        bubbleIcon.setTextColor(Color.WHITE);
        bubbleIcon.setGravity(Gravity.CENTER);
        bubbleIcon.setPadding(24, 24, 24, 24);
        updateBubbleDrawable();

        bubbleIcon.setOnTouchListener((v, event) -> {
            switch (event.getAction()) {
                case MotionEvent.ACTION_DOWN:
                    downRawX = event.getRawX();
                    downRawY = event.getRawY();
                    moved = false;
                    return true;
                case MotionEvent.ACTION_MOVE:
                    float dx = event.getRawX() - downRawX;
                    float dy = event.getRawY() - downRawY;
                    if (Math.hypot(dx, dy) > 8f) moved = true;
                    if (moved) {
                        actions.onDragMove(dx, dy, event.getRawX(), event.getRawY());
                        downRawX = event.getRawX();
                        downRawY = event.getRawY();
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                    if (!moved) {
                        toggleExpanded();
                    } else {
                        actions.onDragEnd(event.getRawX(), event.getRawY());
                    }
                    return true;
                default:
                    return false;
            }
        });

        expandedPanel = new LinearLayout(context);
        expandedPanel.setOrientation(VERTICAL);
        expandedPanel.setPadding(16, 14, 16, 14);
        GradientDrawable panelBg = new GradientDrawable();
        panelBg.setColor(themePrefs.getBgColorWithAlpha());
        panelBg.setCornerRadius(24f);
        panelBg.setStroke(2, themePrefs.getAccentColor());
        expandedPanel.setBackground(panelBg);
        expandedPanel.setVisibility(View.GONE);

        LinearLayout row = new LinearLayout(context);
        row.setOrientation(HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        micBtn = makeMiniButton(context, "Mic", Color.parseColor("#0F766E"));
        micBtn.setOnClickListener(v -> actions.onMicTap());
        row.addView(micBtn);

        Button textToggleBtn = makeMiniButton(context, "Text", Color.parseColor("#1D4ED8"));
        row.addView(textToggleBtn);

        pauseBtn = makeMiniButton(context, "Pause", Color.parseColor("#B45309"));
        pauseBtn.setOnClickListener(v -> actions.onPauseToggle());
        row.addView(pauseBtn);

        Button stopBtn = makeMiniButton(context, "STOP", Color.parseColor("#DC2626"));
        stopBtn.setOnClickListener(v -> actions.onStopTap());
        row.addView(stopBtn);

        Button minBtn = makeMiniButton(context, "—", Color.parseColor("#334155"));
        minBtn.setOnClickListener(v -> toggleExpanded());
        row.addView(minBtn);

        expandedPanel.addView(row);

        textRow = new LinearLayout(context);
        textRow.setOrientation(HORIZONTAL);
        textRow.setPadding(0, 10, 0, 0);
        textRow.setVisibility(View.GONE);

        EditText input = new EditText(context);
        input.setHint("Steer task or ask...");
        input.setHintTextColor(Color.parseColor("#94A3B8"));
        input.setTextColor(themePrefs.getTextColor());
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        input.setSingleLine(true);
        LinearLayout.LayoutParams inLp = new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f);
        textRow.addView(input, inLp);

        Button sendBtn = makeMiniButton(context, "Go", themePrefs.getAccentColor());
        sendBtn.setOnClickListener(v -> {
            String t = input.getText().toString().trim();
            if (!t.isEmpty()) {
                input.setText("");
                textRow.setVisibility(View.GONE);
                actions.onFocusRequested(false);
                actions.onTextSubmit(t);
            }
        });
        textRow.addView(sendBtn);
        expandedPanel.addView(textRow);

        textToggleBtn.setOnClickListener(v -> {
            boolean willShow = textRow.getVisibility() != View.VISIBLE;
            textRow.setVisibility(willShow ? View.VISIBLE : View.GONE);
            actions.onFocusRequested(willShow);
        });

        addView(bubbleIcon);
        addView(expandedPanel);
    }

    private Button makeMiniButton(Context context, String text, int bgColor) {
        Button b = new Button(context);
        b.setText(text);
        b.setTextSize(11f);
        b.setAllCaps(false);
        b.setTextColor(Color.WHITE);
        b.setPadding(16, 8, 16, 8);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        GradientDrawable d = new GradientDrawable();
        d.setColor(bgColor);
        d.setCornerRadius(16f);
        b.setBackground(d);
        LinearLayout.LayoutParams lp = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        lp.setMargins(4, 0, 4, 0);
        b.setLayoutParams(lp);
        return b;
    }

    private void toggleExpanded() {
        expanded = !expanded;
        expandedPanel.setVisibility(expanded ? View.VISIBLE : View.GONE);
    }

    public void setPausedState(boolean isPaused) {
        this.paused = isPaused;
        pauseBtn.setText(isPaused ? "Resume" : "Pause");
        updateBubbleDrawable();
    }

    public void setListeningState(boolean isListening) {
        this.listening = isListening;
        micBtn.setText(isListening ? "On..." : "Mic");
        updateBubbleDrawable();
    }

    private void updateBubbleDrawable() {
        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        int strokeColor = listening
                ? Color.parseColor("#10B981")
                : paused
                ? Color.parseColor("#F59E0B")
                : themePrefs.getAccentColor();
        circle.setColor(Color.parseColor("#0F172A"));
        circle.setStroke(6, strokeColor);
        bubbleIcon.setBackground(circle);
    }
}
