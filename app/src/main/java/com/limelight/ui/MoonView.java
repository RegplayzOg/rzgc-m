package com.limelight.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.LinearInterpolator;
import android.widget.ImageView;

public class MoonView extends ImageView {
    private static final float[][] CRATERS = {{-0.32f, -0.30f, 0.20f}, {0.30f, 0.06f, 0.26f}, {-0.16f, 0.42f, 0.15f}, {0.18f, -0.52f, 0.11f}, {-0.58f, 0.12f, 0.10f}};

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path lit = new Path();
    private final RectF box = new RectF();
    private ValueAnimator motion;
    private float phase;
    private float target = -1;
    private boolean searching;

    public MoonView(Context context) {
        super(context);
    }

    public MoonView(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    public void show(float newTarget) {
        if (!searching && target == newTarget) {
            return;
        }
        boolean first = target < 0 && !searching;
        searching = false;
        target = newTarget;
        stop();
        if (first || !isAttachedToWindow()) {
            setPhase(newTarget);
            return;
        }
        motion = ValueAnimator.ofFloat(phase, newTarget);
        motion.setDuration(450);
        motion.setInterpolator(new DecelerateInterpolator());
        motion.addUpdateListener(animator -> setPhase((float) animator.getAnimatedValue()));
        motion.start();
    }

    public void search() {
        if (searching) {
            return;
        }
        searching = true;
        target = -1;
        if (isAttachedToWindow()) {
            startSearch();
        } else {
            setPhase(0.3f);
        }
    }

    private void startSearch() {
        stop();
        motion = ValueAnimator.ofFloat(0.08f, 0.92f);
        motion.setDuration(1500);
        motion.setRepeatCount(ValueAnimator.INFINITE);
        motion.setRepeatMode(ValueAnimator.REVERSE);
        motion.setInterpolator(new LinearInterpolator());
        motion.addUpdateListener(animator -> setPhase((float) animator.getAnimatedValue()));
        motion.start();
    }

    private void stop() {
        if (motion != null) {
            motion.cancel();
            motion = null;
        }
    }

    private void setPhase(float newPhase) {
        phase = newPhase;
        invalidate();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (searching) {
            startSearch();
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        stop();
        if (!searching && target >= 0) {
            phase = target;
        }
        super.onDetachedFromWindow();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        paint(canvas, getWidth() / 2f, getHeight() / 2f, Math.min(getWidth(), getHeight()) / 2f * 0.86f);
    }

    private void paint(Canvas canvas, float cx, float cy, float radius) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Night.RAISED);
        canvas.drawCircle(cx, cy, radius, paint);
        if (phase > 0.01f) {
            float bulge = radius * Math.abs(1 - 2 * phase);
            lit.rewind();
            box.set(cx - radius, cy - radius, cx + radius, cy + radius);
            lit.arcTo(box, -90, 180, true);
            box.set(cx - bulge, cy - radius, cx + bulge, cy + radius);
            lit.arcTo(box, 90, phase < 0.5f ? -180 : 180, false);
            lit.close();
            paint.setColor(Night.MOON);
            canvas.drawPath(lit, paint);
            canvas.save();
            canvas.clipPath(lit);
            paint.setColor(Night.MOON_SHADE);
            for (float[] crater : CRATERS) {
                canvas.drawCircle(cx + crater[0] * radius, cy + crater[1] * radius, crater[2] * radius, paint);
            }
            canvas.restore();
        }
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(1, radius * 0.04f));
        paint.setColor(phase > 0.98f ? Night.MOON_SHADE : 0xFF4A5A91);
        canvas.drawCircle(cx, cy, radius, paint);
    }
}
