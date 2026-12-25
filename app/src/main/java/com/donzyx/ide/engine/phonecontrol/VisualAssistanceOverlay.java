package com.donzyx.ide.engine.phonecontrol;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

/**
 * Non-blocking transparent overlay canvas drawing:
 * - Glowing target UI element bounding boxes
 * - Animated pointer + tap ripple at real touch coordinates
 * - Optional arrow/callout annotation
 * - Top compact step-by-step HUD card styled from OverlayThemePrefs
 */
public class VisualAssistanceOverlay extends View {
    private final OverlayThemePrefs themePrefs;
    private final Paint boxPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint boxFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint arrowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint arrowHeadPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pointerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ripplePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint hudBgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint hudBorderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint hudTextPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private RectF highlightRect = null;
    private String hudText = "";
    private float pointerX = -1f;
    private float pointerY = -1f;
    private float rippleProgress = 1f;
    private ValueAnimator rippleAnimator;

    public VisualAssistanceOverlay(Context context, OverlayThemePrefs themePrefs) {
        super(context);
        this.themePrefs = themePrefs;
        boxPaint.setStyle(Paint.Style.STROKE);
        boxPaint.setStrokeWidth(5f);

        boxFillPaint.setStyle(Paint.Style.FILL);
        arrowPaint.setStyle(Paint.Style.STROKE);
        arrowPaint.setStrokeWidth(5f);
        arrowPaint.setStrokeCap(Paint.Cap.ROUND);
        arrowHeadPaint.setStyle(Paint.Style.FILL);
        pointerPaint.setStyle(Paint.Style.FILL);
        ripplePaint.setStyle(Paint.Style.STROKE);
        ripplePaint.setStrokeWidth(5f);

        hudBgPaint.setStyle(Paint.Style.FILL);
        hudBorderPaint.setStyle(Paint.Style.STROKE);
        hudBorderPaint.setStrokeWidth(2.5f);
        float scaledPx = android.util.TypedValue.applyDimension(
                android.util.TypedValue.COMPLEX_UNIT_SP, 13f, context.getResources().getDisplayMetrics()
        );
        hudTextPaint.setTextSize(scaledPx);
        hudTextPaint.setFakeBoldText(true);
    }

    public void showHighlight(int left, int top, int right, int bottom) {
        if (right > left && bottom > top) {
            highlightRect = new RectF(left, top, right, bottom);
        } else {
            highlightRect = null;
        }
        invalidate();
    }

    public void showHudText(String text) {
        this.hudText = text != null ? text : "";
        invalidate();
    }

    public void animateTapAt(int x, int y) {
        if (!themePrefs.isPointerEnabled()) return;
        pointerX = x;
        pointerY = y;
        if (rippleAnimator != null) rippleAnimator.cancel();
        rippleAnimator = ValueAnimator.ofFloat(0f, 1f);
        rippleAnimator.setDuration(550L);
        rippleAnimator.setInterpolator(new DecelerateInterpolator());
        rippleAnimator.addUpdateListener(anim -> {
            rippleProgress = (float) anim.getAnimatedValue();
            invalidate();
        });
        rippleAnimator.start();
    }

    public void clearVisuals() {
        highlightRect = null;
        hudText = "";
        pointerX = -1f;
        pointerY = -1f;
        rippleProgress = 1f;
        invalidate();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        if (rippleAnimator != null) rippleAnimator.cancel();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int accent = themePrefs.getAccentColor();
        boxPaint.setColor(accent);
        boxFillPaint.setColor(Color.argb(42, Color.red(accent), Color.green(accent), Color.blue(accent)));
        pointerPaint.setColor(accent);
        ripplePaint.setColor(accent);

        if (highlightRect != null) {
            canvas.drawRoundRect(highlightRect, 18f, 18f, boxFillPaint);
            canvas.drawRoundRect(highlightRect, 18f, 18f, boxPaint);
        }

        if (themePrefs.isPointerEnabled() && pointerX >= 0 && pointerY >= 0) {
            if (rippleProgress < 1f) {
                float radius = 16f + (76f * rippleProgress);
                ripplePaint.setAlpha(Math.round(255f * (1f - rippleProgress)));
                canvas.drawCircle(pointerX, pointerY, radius, ripplePaint);
            }
            canvas.drawCircle(pointerX, pointerY, 14f, pointerPaint);
        }

        if (!hudText.isEmpty()) {
            float margin = 36f;
            float maxW = getWidth() - (margin * 2f);
            hudBgPaint.setColor(themePrefs.getBgColorWithAlpha());
            hudBorderPaint.setColor(accent);
            hudTextPaint.setColor(themePrefs.getTextColor());

            String display = hudText.length() > 86 ? hudText.substring(0, 86) + "…" : hudText;
            float textW = Math.min(maxW - 48f, hudTextPaint.measureText(display));
            float boxW = Math.max(240f, textW + 56f);
            float left = (getWidth() - boxW) / 2f;
            float top = 92f;
            RectF card = new RectF(left, top, left + boxW, top + 86f);
            canvas.drawRoundRect(card, 26f, 26f, hudBgPaint);
            canvas.drawRoundRect(card, 26f, 26f, hudBorderPaint);
            canvas.drawText(display, left + 28f, top + 54f, hudTextPaint);

            // Vector arrow callout from floating HUD banner straight to highlighted target element
            if (highlightRect != null) {
                arrowPaint.setColor(accent);
                arrowHeadPaint.setColor(accent);
                float startX = getWidth() / 2f;
                float startY = card.bottom + 4f;
                float endX = highlightRect.centerX();
                float endY = highlightRect.top > card.bottom + 36f ? highlightRect.top - 10f : highlightRect.bottom + 10f;
                Path curve = new Path();
                curve.moveTo(startX, startY);
                float ctrlY = (startY + endY) / 2f;
                curve.quadTo(startX, ctrlY, endX, endY);
                canvas.drawPath(curve, arrowPaint);

                double angle = Math.atan2(endY - ctrlY, endX - startX);
                float headLen = 20f;
                Path head = new Path();
                head.moveTo(endX, endY);
                head.lineTo((float) (endX - headLen * Math.cos(angle - 0.5)), (float) (endY - headLen * Math.sin(angle - 0.5)));
                head.lineTo((float) (endX - headLen * Math.cos(angle + 0.5)), (float) (endY - headLen * Math.sin(angle + 0.5)));
                head.close();
                canvas.drawPath(head, arrowHeadPaint);
            }
        }
    }
}
