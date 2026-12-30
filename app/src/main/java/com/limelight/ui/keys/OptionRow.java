package com.limelight.ui.keys;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;

class OptionRow extends LinearLayout {
    interface Toggle {
        void onToggle(boolean on);
    }

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextView title;
    private final TextView detail;
    private SwitchView toggle;
    private boolean prominent;

    OptionRow(Context context, String titleText, String detailText) {
        super(context);
        setOrientation(HORIZONTAL);
        setGravity(Gravity.CENTER_VERTICAL);
        setWillNotDraw(false);
        setMotionEventSplittingEnabled(true);
        setPadding(PanelStyle.dp(context, 12), 0,
                PanelStyle.dp(context, 10), 0);

        LinearLayout words = new LinearLayout(context);
        words.setOrientation(VERTICAL);
        words.setPadding(0, PanelStyle.dp(context, 4), 0, PanelStyle.dp(context, 4));
        title = text(13, PanelStyle.TEXT);
        title.setText(titleText);
        words.addView(title);
        detail = text(11, PanelStyle.TEXT_DIM);
        setDetail(detailText);
        words.addView(detail);
        addView(words, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
    }

    private TextView text(float sizeSp, int color) {
        TextView view = new TextView(getContext());
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp);
        view.setTextColor(color);
        view.setIncludeFontPadding(false);
        return view;
    }

    OptionRow withSwitch(final Toggle listener) {
        toggle = new SwitchView(getContext());
        addTrailing(toggle, ViewGroup.LayoutParams.WRAP_CONTENT, 0);
        setHapticFeedbackEnabled(true);
        setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                setChecked(!toggle.isChecked());
                listener.onToggle(toggle.isChecked());
            }
        });
        return this;
    }

    OptionRow asMain() {
        prominent = true;
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        return this;
    }

    OptionRow withTrailing(View view) {
        addTrailing(view, ViewGroup.LayoutParams.WRAP_CONTENT, 0);
        return this;
    }

    OptionRow withWideTrailing(View view, float weight) {
        addTrailing(view, 0, weight);
        return this;
    }

    private void addTrailing(View view, int width, float weight) {
        LayoutParams lp = new LayoutParams(width, ViewGroup.LayoutParams.WRAP_CONTENT, weight);
        lp.leftMargin = PanelStyle.dp(getContext(), 8);
        addView(view, lp);
    }

    boolean isChecked() {
        return toggle != null && toggle.isChecked();
    }

    void setChecked(boolean on) {
        toggle.setChecked(on);
        if (prominent) {
            detail.setTextColor(on ? PanelStyle.TEXT : PanelStyle.TEXT_DIM);
        }
        invalidate();
    }

    void setTitle(String value) {
        title.setText(value);
    }

    void setDetail(String value) {
        detail.setText(value);
        detail.setVisibility(value == null ? GONE : VISIBLE);
    }

    void setUsable(boolean usable) {
        setEnabled(usable);
        setAlpha(usable ? 1f : 0.5f);
    }

    @Override
    protected void drawableStateChanged() {
        super.drawableStateChanged();
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float inset = PanelStyle.dp(getContext(), PanelStyle.GAP_DP) / 2f;
        float radius = PanelStyle.dp(getContext(), 8);
        int color = !prominent ? 0 : isChecked() ? PanelStyle.KEY : PanelStyle.KEY_SOFT;
        if (isPressed()) {
            color = color == 0 ? 0x1FFFFFFF : PanelStyle.blend(color, 0xFFFFFFFF, 0.12f);
        }
        if (color == 0) {
            return;
        }
        fill.setColor(color);
        canvas.drawRoundRect(inset, inset, getWidth() - inset, getHeight() - inset, radius, radius, fill);
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        if (toggle != null) {
            info.setClassName(Switch.class.getName());
            info.setCheckable(true);
            info.setChecked(toggle.isChecked());
        }
    }
}
