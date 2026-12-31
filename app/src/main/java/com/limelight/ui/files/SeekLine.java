package com.limelight.ui.files;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;

import com.limelight.ui.keys.PanelStyle;

public final class SeekLine extends View {
    public interface Listener {
        void onSeeking(long to);

        void onSeek(long to);
    }

    private static final int STEP_MS = 10_000;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Listener listener;
    private final float thick;
    private final float knob;
    private long length;
    private long at;
    private long loaded;
    private boolean holding;

    public SeekLine(Context context, Listener listener) {
        super(context);
        this.listener = listener;
        thick = Parts.dp(this, 4);
        knob = Parts.dp(this, 7);
        setFocusable(true);
        setMinimumHeight(Parts.dp(this, 44));
        setContentDescription("Position");
    }

    public void set(long position, long ready, long total) {
        length = Math.max(0, total);
        loaded = ready;
        if (!holding) {
            at = position;
        }
        invalidate();
    }

    public boolean isHolding() {
        return holding;
    }

    @Override
    protected void onMeasure(int width, int height) {
        setMeasuredDimension(MeasureSpec.getSize(width), resolveSize(getSuggestedMinimumHeight(), height));
    }

    private float x(long time) {
        float room = getWidth() - 2 * knob;
        return knob + (length <= 0 ? 0 : room * Math.max(0, Math.min(length, time)) / length);
    }

    private void bar(Canvas canvas, float to, int color) {
        float middle = getHeight() / 2f;
        paint.setColor(color);
        canvas.drawRoundRect(knob, middle - thick / 2, Math.max(knob + thick, to), middle + thick / 2, thick / 2, thick / 2, paint);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        bar(canvas, getWidth() - knob, 0x40FFFFFF);
        if (length <= 0) {
            return;
        }
        if (loaded > at) {
            bar(canvas, x(loaded), 0x66FFFFFF);
        }
        bar(canvas, x(at), PanelStyle.LIGHT);
        canvas.drawCircle(x(at), getHeight() / 2f, holding || isFocused() ? knob * 1.4f : knob, paint);
    }

    private long time(float x) {
        float room = Math.max(1, getWidth() - 2 * knob);
        return (long) (length * Math.max(0, Math.min(1, (x - knob) / room)));
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (length <= 0) {
            return false;
        }
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                holding = true;
                if (getParent() != null) {
                    getParent().requestDisallowInterceptTouchEvent(true);
                }
                move(time(event.getX()));
                return true;
            case MotionEvent.ACTION_MOVE:
                move(time(event.getX()));
                return true;
            case MotionEvent.ACTION_UP:
                holding = false;
                at = time(event.getX());
                listener.onSeek(at);
                invalidate();
                return true;
            case MotionEvent.ACTION_CANCEL:
                holding = false;
                invalidate();
                return true;
            default:
                return true;
        }
    }

    private void move(long to) {
        at = to;
        listener.onSeeking(to);
        invalidate();
    }

    private boolean step(int by) {
        if (length <= 0) {
            return false;
        }
        at = Math.max(0, Math.min(length, at + by));
        listener.onSeek(at);
        invalidate();
        return true;
    }

    @Override
    public boolean onKeyDown(int code, KeyEvent event) {
        if (code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT) {
            return step(code == KeyEvent.KEYCODE_DPAD_RIGHT ? STEP_MS : -STEP_MS);
        }
        return super.onKeyDown(code, event);
    }

    @Override
    public CharSequence getAccessibilityClassName() {
        return "android.widget.SeekBar";
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setText(Clock.text(at) + " of " + Clock.text(length));
        info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD);
        info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD);
    }

    @Override
    public boolean performAccessibilityAction(int action, Bundle arguments) {
        if (action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD || action == AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD) {
            return step(action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD ? STEP_MS : -STEP_MS);
        }
        return super.performAccessibilityAction(action, arguments);
    }
}
