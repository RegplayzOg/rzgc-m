package com.limelight.ui.keys;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;

class KeyButton extends TextView {
    static final int MARK_NONE = 0;
    static final int MARK_ON = 1;
    static final int MARK_LOCKED = 2;

    private int mark = -1;
    private final float density;

    KeyButton(Context context, String label) {
        super(context);
        density = context.getResources().getDisplayMetrics().density;
        setText(label);
        setTextColor(Color.WHITE);
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        setGravity(Gravity.CENTER);
        setSingleLine(true);
        setAllCaps(false);
        setFocusable(false);
        setClickable(true);
        setMinWidth(dp(36));
        setMinimumWidth(dp(36));
        setPadding(dp(8), 0, dp(8), 0);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, dp(34));
        lp.setMargins(dp(2), dp(2), dp(2), dp(2));
        setLayoutParams(lp);
        setMark(MARK_NONE);
    }

    @Override
    public void setPressed(boolean pressed) {
        super.setPressed(pressed);
        setAlpha(pressed ? 0.6f : 1f);
    }

    int dp(int v) {
        return Math.round(v * density);
    }

    void setMark(int newMark) {
        if (newMark == mark) {
            return;
        }
        mark = newMark;
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(8));
        int fill;
        int stroke;
        switch (newMark) {
            case MARK_ON:
                fill = 0xFF2F7DE1;
                stroke = 0xFF8DB8F5;
                break;
            case MARK_LOCKED:
                fill = 0xFFD9822B;
                stroke = 0xFFF5C58D;
                break;
            default:
                fill = 0xFF3A404A;
                stroke = 0xFF555C68;
                break;
        }
        bg.setColor(fill);
        bg.setStroke(Math.max(1, dp(1)), stroke);
        setBackground(bg);
    }
}
