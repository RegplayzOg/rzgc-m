package com.limelight.ui.keys;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.Bundle;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.SeekBar;

class SliderView extends View {
    interface Listener {
        void onValue(int value);
    }

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int min;
    private final int max;
    private final int step;
    private final Listener listener;
    private final float thumb;
    private int value;
    private float downX;
    private boolean dragging;

    SliderView(Context context, String name, int min, int max, int step, Listener listener) {
        super(context);
        this.min = min;
        this.max = max;
        this.step = step;
        this.listener = listener;
        this.value = min;
        thumb = PanelStyle.dp(context, 10);
        setContentDescription(name);
        setClickable(true);
    }

    int getValue() {
        return value;
    }

    void setValue(int newValue) {
        value = Math.max(min, Math.min(newValue, max));
        invalidate();
    }

    private void choose(int newValue) {
        int old = value;
        setValue(newValue);
        if (value != old) {
            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            listener.onValue(value);
        }
    }

    private void chooseAt(float x) {
        float share = PanelGeometry.clamp((x - thumb) / Math.max(1, getWidth() - 2 * thumb), 0, 1);
        choose(min + Math.round(share * (max - min) / step) * step);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (!isEnabled()) {
            return true;
        }
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = event.getX();
                dragging = false;
                setPressed(true);
                invalidate();
                return true;
            case MotionEvent.ACTION_MOVE:
                if (!dragging && Math.abs(event.getX() - downX)
                        > ViewConfiguration.get(getContext()).getScaledTouchSlop()) {
                    dragging = true;
                    getParent().requestDisallowInterceptTouchEvent(true);
                }
                if (dragging) {
                    chooseAt(event.getX());
                }
                return true;
            case MotionEvent.ACTION_UP:
                chooseAt(event.getX());
                setPressed(false);
                invalidate();
                return true;
            case MotionEvent.ACTION_CANCEL:
                setPressed(false);
                invalidate();
                return true;
            default:
                return true;
        }
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        setMeasuredDimension(resolveSize(PanelStyle.dp(getContext(), 160), widthMeasureSpec),
                resolveSize(PanelStyle.dp(getContext(), 44), heightMeasureSpec));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float y = getHeight() / 2f;
        float x = thumb + (getWidth() - 2 * thumb) * (value - min) / Math.max(1, max - min);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeWidth(thumb * 0.4f);
        paint.setColor(PanelStyle.FIELD_EDGE);
        canvas.drawLine(thumb, y, getWidth() - thumb, y, paint);
        paint.setColor(PanelStyle.ON);
        canvas.drawLine(thumb, y, x, y, paint);
        paint.setColor(0xFFFFFFFF);
        canvas.drawCircle(x, y, isPressed() ? thumb : thumb * 0.85f, paint);
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setClassName(SeekBar.class.getName());
        info.setRangeInfo(AccessibilityNodeInfo.RangeInfo.obtain(
                AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_PERCENT, min, max, value));
        info.addAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD);
        info.addAction(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD);
    }

    @Override
    public boolean performAccessibilityAction(int action, Bundle arguments) {
        if (action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD) {
            choose(value + step);
            return true;
        }
        if (action == AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD) {
            choose(value - step);
            return true;
        }
        return super.performAccessibilityAction(action, arguments);
    }
}
