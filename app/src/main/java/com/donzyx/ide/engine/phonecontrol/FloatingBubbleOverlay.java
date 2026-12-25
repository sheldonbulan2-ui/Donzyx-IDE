package com.donzyx.ide.engine.phonecontrol;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Sleek, modern floating assistant orb & glassmorphic action pill visible over other apps.
 * Replaces legacy blocky buttons with crisp vector glyphs, proper dp sizing, and clean contrast.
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
    private final OrbView bubbleOrb;
    private final LinearLayout expandedPanel;
    private final LinearLayout textRow;
    private final TextView pauseGlyph;
    private final TextView micGlyph;
    private final View statusDot;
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
        setClipChildren(false);
        setClipToPadding(false);

        int orbSize = dp(52);
        FrameLayout orbWrapper = new FrameLayout(context);
        LinearLayout.LayoutParams orbWrapLp = new LayoutParams(orbSize + dp(8), orbSize + dp(8));
        orbWrapLp.gravity = Gravity.END;
        orbWrapper.setLayoutParams(orbWrapLp);

        bubbleOrb = new OrbView(context);
        FrameLayout.LayoutParams orbLp = new FrameLayout.LayoutParams(orbSize, orbSize, Gravity.CENTER);
        bubbleOrb.setLayoutParams(orbLp);
        bubbleOrb.setElevation(dp(8));
        orbWrapper.addView(bubbleOrb);

        // Tiny live status dot on bottom-right corner of the orb
        statusDot = new View(context);
        FrameLayout.LayoutParams dotLp = new FrameLayout.LayoutParams(dp(11), dp(11), Gravity.BOTTOM | Gravity.END);
        dotLp.setMargins(0, 0, dp(5), dp(5));
        statusDot.setLayoutParams(dotLp);
        updateStatusDot();
        orbWrapper.addView(statusDot);

        orbWrapper.setOnTouchListener((v, event) -> {
            switch (event.getAction()) {
                case MotionEvent.ACTION_DOWN:
                    downRawX = event.getRawX();
                    downRawY = event.getRawY();
                    moved = false;
                    v.animate().scaleX(0.92f).scaleY(0.92f).setDuration(90).start();
                    return true;
                case MotionEvent.ACTION_MOVE:
                    float dx = event.getRawX() - downRawX;
                    float dy = event.getRawY() - downRawY;
                    if (Math.hypot(dx, dy) > dp(6)) moved = true;
                    if (moved) {
                        actions.onDragMove(dx, dy, event.getRawX(), event.getRawY());
                        downRawX = event.getRawX();
                        downRawY = event.getRawY();
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    v.animate().scaleX(1f).scaleY(1f).setDuration(110).start();
                    if (!moved && event.getAction() == MotionEvent.ACTION_UP) {
                        toggleExpanded();
                    } else if (moved) {
                        actions.onDragEnd(event.getRawX(), event.getRawY());
                    }
                    return true;
                default:
                    return false;
            }
        });

        // Sleek obsidian floating pill control bar
        expandedPanel = new LinearLayout(context);
        expandedPanel.setOrientation(VERTICAL);
        expandedPanel.setPadding(dp(10), dp(8), dp(10), dp(8));
        GradientDrawable panelBg = new GradientDrawable();
        panelBg.setColor(Color.argb(238, 12, 16, 26));
        panelBg.setCornerRadius(dp(22));
        panelBg.setStroke(dp(1), Color.argb(120, 56, 189, 248));
        expandedPanel.setBackground(panelBg);
        expandedPanel.setElevation(dp(10));
        LinearLayout.LayoutParams panelLp = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        panelLp.setMargins(0, dp(6), dp(2), 0);
        expandedPanel.setLayoutParams(panelLp);
        expandedPanel.setVisibility(View.GONE);

        LinearLayout row = new LinearLayout(context);
        row.setOrientation(HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        micGlyph = makePillAction(context, "Mic", Color.parseColor("#0D9488"), () -> actions.onMicTap());
        row.addView(micGlyph);

        TextView askBtn = makePillAction(context, "Ask", Color.parseColor("#2563EB"), () -> {});
        row.addView(askBtn);

        pauseGlyph = makePillAction(context, "Pause", Color.parseColor("#D97706"), () -> actions.onPauseToggle());
        row.addView(pauseGlyph);

        row.addView(makePillAction(context, "Stop", Color.parseColor("#DC2626"), () -> actions.onStopTap()));

        TextView closeBtn = makePillAction(context, "×", Color.parseColor("#334155"), this::toggleExpanded);
        row.addView(closeBtn);

        expandedPanel.addView(row);

        // Inline command/steering input bar
        textRow = new LinearLayout(context);
        textRow.setOrientation(HORIZONTAL);
        textRow.setGravity(Gravity.CENTER_VERTICAL);
        textRow.setPadding(0, dp(8), 0, 0);
        textRow.setVisibility(View.GONE);

        EditText input = new EditText(context);
        input.setHint("Ask or tell phone what to do...");
        input.setHintTextColor(Color.parseColor("#64748B"));
        input.setTextColor(Color.WHITE);
        input.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        input.setImeOptions(EditorInfo.IME_ACTION_GO);
        input.setSingleLine(true);
        input.setPadding(dp(12), dp(8), dp(12), dp(8));
        GradientDrawable inBg = new GradientDrawable();
        inBg.setColor(Color.parseColor("#1E293B"));
        inBg.setCornerRadius(dp(14));
        input.setBackground(inBg);

        LinearLayout.LayoutParams inLp = new LayoutParams(dp(190), LayoutParams.WRAP_CONTENT, 1f);
        inLp.setMargins(0, 0, dp(6), 0);
        textRow.addView(input, inLp);

        Runnable submitAction = () -> {
            String t = input.getText().toString().trim();
            if (!t.isEmpty()) {
                input.setText("");
                textRow.setVisibility(View.GONE);
                actions.onFocusRequested(false);
                actions.onTextSubmit(t);
            }
        };

        input.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_GO || actionId == EditorInfo.IME_ACTION_DONE) {
                submitAction.run();
                return true;
            }
            return false;
        });

        textRow.addView(makePillAction(context, "Go", Color.parseColor("#0EA5E9"), submitAction));
        expandedPanel.addView(textRow);

        askBtn.setOnClickListener(v -> {
            boolean willShow = textRow.getVisibility() != View.VISIBLE;
            textRow.setVisibility(willShow ? View.VISIBLE : View.GONE);
            actions.onFocusRequested(willShow);
        });

        addView(orbWrapper);
        addView(expandedPanel);
    }

    private TextView makePillAction(Context context, String label, int bgColor, Runnable onClick) {
        TextView tv = new TextView(context);
        tv.setText(label);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setTextColor(Color.WHITE);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(dp(11), dp(7), dp(11), dp(7));
        GradientDrawable d = new GradientDrawable();
        d.setColor(bgColor);
        d.setCornerRadius(dp(14));
        tv.setBackground(d);
        LinearLayout.LayoutParams lp = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        lp.setMargins(dp(3), 0, dp(3), 0);
        tv.setLayoutParams(lp);
        tv.setOnClickListener(v -> onClick.run());
        return tv;
    }

    private void toggleExpanded() {
        expanded = !expanded;
        expandedPanel.setVisibility(expanded ? View.VISIBLE : View.GONE);
        if (!expanded && textRow.getVisibility() == View.VISIBLE) {
            textRow.setVisibility(View.GONE);
            actions.onFocusRequested(false);
        }
    }

    public void setPausedState(boolean isPaused) {
        this.paused = isPaused;
        pauseGlyph.setText(isPaused ? "Play" : "Pause");
        updateStatusDot();
        bubbleOrb.invalidate();
    }

    public void setListeningState(boolean isListening) {
        this.listening = isListening;
        micGlyph.setText(isListening ? "Live" : "Mic");
        updateStatusDot();
        bubbleOrb.invalidate();
    }

    private void updateStatusDot() {
        int color = listening
                ? Color.parseColor("#10B981")
                : paused
                ? Color.parseColor("#F59E0B")
                : Color.parseColor("#38BDF8");
        GradientDrawable dot = new GradientDrawable();
        dot.setShape(GradientDrawable.OVAL);
        dot.setColor(color);
        dot.setStroke(dp(2), Color.parseColor("#0B0F1A"));
        statusDot.setBackground(dot);
    }

    private int dp(int value) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, value, getResources().getDisplayMetrics()
        ));
    }

    /**
     * Custom vector AI sparkle orb drawn with crisp anti-aliasing and subtle cyan-indigo ring.
     */
    private final class OrbView extends View {
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint ringPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint sparklePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path sparklePath = new Path();

        OrbView(Context context) {
            super(context);
            fillPaint.setColor(Color.parseColor("#0F172A"));
            fillPaint.setStyle(Paint.Style.FILL);
            ringPaint.setStyle(Paint.Style.STROKE);
            ringPaint.setStrokeWidth(dp(3));
            sparklePaint.setStyle(Paint.Style.FILL);
            sparklePaint.setColor(Color.WHITE);
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            int start = Color.parseColor("#38BDF8");
            int end = Color.parseColor("#6366F1");
            ringPaint.setShader(new LinearGradient(0, 0, w, h, start, end, Shader.TileMode.CLAMP));

            float cx = w / 2f;
            float cy = h / 2f;
            float r = Math.min(w, h) * 0.23f;
            float inner = r * 0.28f;
            sparklePath.reset();
            sparklePath.moveTo(cx, cy - r);
            sparklePath.quadTo(cx + inner, cy - inner, cx + r, cy);
            sparklePath.quadTo(cx + inner, cy + inner, cx, cy + r);
            sparklePath.quadTo(cx - inner, cy + inner, cx - r, cy);
            sparklePath.quadTo(cx - inner, cy - inner, cx, cy - r);
            sparklePath.close();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float cx = getWidth() / 2f;
            float cy = getHeight() / 2f;
            float radius = Math.min(cx, cy) - dp(2);
            canvas.drawCircle(cx, cy, radius, fillPaint);

            if (listening) {
                ringPaint.setShader(null);
                ringPaint.setColor(Color.parseColor("#10B981"));
            } else if (paused) {
                ringPaint.setShader(null);
                ringPaint.setColor(Color.parseColor("#F59E0B"));
            } else {
                ringPaint.setShader(new LinearGradient(0, 0, getWidth(), getHeight(),
                        Color.parseColor("#38BDF8"), Color.parseColor("#6366F1"), Shader.TileMode.CLAMP));
            }
            canvas.drawCircle(cx, cy, radius, ringPaint);
            canvas.drawPath(sparklePath, sparklePaint);
        }
    }
}
