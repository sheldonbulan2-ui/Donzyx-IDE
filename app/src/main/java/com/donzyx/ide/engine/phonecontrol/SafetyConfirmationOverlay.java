package com.donzyx.ide.engine.phonecontrol;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Floating Amber Safety Confirmation card shown before ANY sensitive action
 * (send message/post, delete/uninstall, payment/banking, password/OTP/permission).
 */
public class SafetyConfirmationOverlay extends LinearLayout {
    public interface DecisionListener {
        void onApproveOnce();
        void onDenyAndStop();
    }

    private final TextView reasonText;
    private final TextView actionText;
    private DecisionListener listener;

    public SafetyConfirmationOverlay(Context context, OverlayThemePrefs themePrefs) {
        super(context);
        setOrientation(VERTICAL);
        setPadding(40, 32, 40, 32);

        int accent = themePrefs.getAccentColor();
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(themePrefs.getBgColorWithAlpha());
        bg.setCornerRadius(32f);
        bg.setStroke(4, Color.parseColor("#F59E0B"));
        setBackground(bg);

        TextView title = new TextView(context);
        title.setText("Safety Confirmation Required");
        title.setTextColor(Color.parseColor("#FBBF24"));
        title.setTextSize(16f);
        title.setPadding(0, 0, 0, 10);
        addView(title);

        reasonText = new TextView(context);
        reasonText.setTextColor(themePrefs.getTextColor());
        reasonText.setTextSize(14f);
        reasonText.setPadding(0, 0, 0, 8);
        addView(reasonText);

        actionText = new TextView(context);
        actionText.setTextColor(Color.parseColor("#94A3B8"));
        actionText.setTextSize(12f);
        actionText.setPadding(0, 0, 0, 20);
        addView(actionText);

        LinearLayout buttons = new LinearLayout(context);
        buttons.setOrientation(HORIZONTAL);
        buttons.setGravity(Gravity.END);

        Button denyBtn = new Button(context);
        denyBtn.setText("Deny & Stop");
        denyBtn.setTextColor(themePrefs.getTextColor());
        GradientDrawable denyBg = new GradientDrawable();
        denyBg.setColor(Color.parseColor("#B91C1C"));
        denyBg.setCornerRadius(20f);
        denyBtn.setBackground(denyBg);
        denyBtn.setOnClickListener(v -> {
            if (listener != null) listener.onDenyAndStop();
        });

        LinearLayout.LayoutParams denyLp = new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f);
        denyLp.setMargins(0, 0, 14, 0);
        buttons.addView(denyBtn, denyLp);

        Button approveBtn = new Button(context);
        approveBtn.setText("Approve Once");
        approveBtn.setTextColor(Color.parseColor("#0B1120"));
        GradientDrawable approveBg = new GradientDrawable();
        approveBg.setColor(accent);
        approveBg.setCornerRadius(20f);
        approveBtn.setBackground(approveBg);
        approveBtn.setOnClickListener(v -> {
            if (listener != null) listener.onApproveOnce();
        });

        LinearLayout.LayoutParams approveLp = new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f);
        buttons.addView(approveBtn, approveLp);

        addView(buttons);
    }

    public void bind(String reason, String plannedAction, DecisionListener listener) {
        this.reasonText.setText(reason != null ? reason : "Sensitive action detected.");
        this.actionText.setText(plannedAction != null ? plannedAction : "");
        this.listener = listener;
    }
}
