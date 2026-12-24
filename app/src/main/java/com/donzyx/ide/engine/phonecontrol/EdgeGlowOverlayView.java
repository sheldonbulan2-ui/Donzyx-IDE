package com.donzyx.ide.engine.phonecontrol;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.SweepGradient;
import android.view.View;
import android.view.animation.LinearInterpolator;

/**
 * Non-touchable full-screen animated edge glow border indicating Phone Control live state:
 * - ACTIVE: Cyan / Violet pulse (or custom glow color)
 * - LISTENING: Emerald pulse
 * - CONFIRMING: Amber pulse
 * - PAUSED: Dimmed subtle outline
 */
public class EdgeGlowOverlayView extends View {
    public enum GlowState {
        ACTIVE,
        LISTENING,
        CONFIRMING,
        PAUSED
    }

    private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint crispPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF borderRect = new RectF();
    private final Matrix gradMatrix = new Matrix();
    private final OverlayThemePrefs themePrefs;

    private GlowState state = GlowState.ACTIVE;
    private ValueAnimator animator;
    private float rotationDeg = 0f;
    private SweepGradient sweepGradient;

    public EdgeGlowOverlayView(Context context, OverlayThemePrefs themePrefs) {
        super(context);
        this.themePrefs = themePrefs;
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.P) {
            setLayerType(LAYER_TYPE_SOFTWARE, null);
        }
        glowPaint.setStyle(Paint.Style.STROKE);
        glowPaint.setStrokeWidth(26f);
        glowPaint.setMaskFilter(new BlurMaskFilter(22f, BlurMaskFilter.Blur.NORMAL));

        crispPaint.setStyle(Paint.Style.STROKE);
        crispPaint.setStrokeWidth(6f);
        initAnimator();
    }

    private void initAnimator() {
        animator = ValueAnimator.ofFloat(0f, 360f);
        animator.setDuration(3200L);
        animator.setRepeatCount(ValueAnimator.INFINITE);
        animator.setInterpolator(new LinearInterpolator());
        animator.addUpdateListener(anim -> {
            rotationDeg = (float) anim.getAnimatedValue();
            invalidate();
        });
    }

    public void setGlowState(GlowState newState) {
        this.state = newState != null ? newState : GlowState.ACTIVE;
        rebuildShader();
        invalidate();
    }

    public void refreshTheme() {
        rebuildShader();
        invalidate();
    }

    private void rebuildShader() {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;

        int[] colors;
        switch (state) {
            case LISTENING:
                colors = new int[]{
                        Color.parseColor("#10B981"),
                        Color.parseColor("#34D399"),
                        Color.parseColor("#059669"),
                        Color.parseColor("#10B981")
                };
                break;
            case CONFIRMING:
                colors = new int[]{
                        Color.parseColor("#F59E0B"),
                        Color.parseColor("#FBBF24"),
                        Color.parseColor("#D97706"),
                        Color.parseColor("#F59E0B")
                };
                break;
            case PAUSED:
                colors = new int[]{
                        Color.parseColor("#64748B"),
                        Color.parseColor("#475569"),
                        Color.parseColor("#64748B")
                };
                break;
            case ACTIVE:
            default:
                int custom = themePrefs.getGlowColor();
                colors = new int[]{
                        Color.parseColor("#06B6D4"),
                        custom,
                        Color.parseColor("#38BDF8"),
                        Color.parseColor("#06B6D4")
                };
                break;
        }
        sweepGradient = new SweepGradient(w / 2f, h / 2f, colors, null);
        glowPaint.setShader(sweepGradient);
        crispPaint.setShader(sweepGradient);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        borderRect.set(4f, 4f, w - 4f, h - 4f);
        rebuildShader();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (animator != null && !animator.isRunning()) {
            animator.start();
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        if (animator != null) {
            animator.cancel();
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (!themePrefs.isGlowEnabled()) return;
        if (sweepGradient == null) rebuildShader();
        if (sweepGradient == null) return;

        float intensity = themePrefs.getGlowIntensityPercent() / 100f;
        int alpha = state == GlowState.PAUSED
                ? Math.round(70f * intensity)
                : Math.round(215f * intensity);
        glowPaint.setAlpha(alpha);
        crispPaint.setAlpha(Math.min(255, alpha + 30));

        gradMatrix.setRotate(rotationDeg, getWidth() / 2f, getHeight() / 2f);
        sweepGradient.setLocalMatrix(gradMatrix);

        float corner = 68f;
        canvas.drawRoundRect(borderRect, corner, corner, glowPaint);
        canvas.drawRoundRect(borderRect, corner, corner, crispPaint);
    }
}
