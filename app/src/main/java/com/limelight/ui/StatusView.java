package com.limelight.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.animation.LinearInterpolator;
import android.widget.ImageView;

public class StatusView extends ImageView {
    public static final int OFF = 0;
    public static final int FOUND = 1;
    public static final int READY = 2;
    public static final int SEARCHING = 3;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private ValueAnimator motion;
    private float turn = 300;
    private int status = OFF;

    public StatusView(Context context) {
        super(context);
    }

    public StatusView(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    public void show(int newStatus) {
        if (status == newStatus) {
            return;
        }
        status = newStatus;
        update();
        invalidate();
    }

    private void update() {
        boolean wanted = status == SEARCHING && isAttachedToWindow();
        if (!wanted && motion != null) {
            motion.cancel();
            motion = null;
        } else if (wanted && motion == null) {
            motion = ValueAnimator.ofFloat(300, 660);
            motion.setDuration(1000);
            motion.setRepeatCount(ValueAnimator.INFINITE);
            motion.setInterpolator(new LinearInterpolator());
            motion.addUpdateListener(animator -> {
                turn = (float) animator.getAnimatedValue();
                invalidate();
            });
            motion.start();
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        update();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        update();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float cx = getWidth() / 2f;
        float cy = getHeight() / 2f;
        float side = Math.min(getWidth(), getHeight());
        float width = Math.max(getResources().getDisplayMetrics().density * 1.75f, side * 0.07f);
        float radius = side / 2f - width / 2f;
        if (status == READY) {
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Night.LIGHT);
            canvas.drawCircle(cx, cy, side / 2f, paint);
            return;
        }
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(width);
        paint.setColor(status == FOUND ? Night.LIGHT : Night.RING);
        canvas.drawCircle(cx, cy, radius, paint);
        if (status == SEARCHING) {
            paint.setColor(Night.LIGHT);
            paint.setStrokeCap(Paint.Cap.ROUND);
            canvas.drawArc(cx - radius, cy - radius, cx + radius, cy + radius, turn, 100, false, paint);
        }
    }
}
