package com.limelight.ui.files.picture;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Matrix;
import android.graphics.drawable.Drawable;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.widget.ImageView;
import android.widget.OverScroller;

final class ZoomPicture extends ImageView {
    interface Listener {
        void onTap();

        void onZoom(float zoom);
    }

    private static final float MAX = 12f;
    private static final float DOUBLE_TAP = 3f;
    private static final float MOST_DOUBLE_TAP = 6f;
    private static final int GLIDE_MS = 180;
    private static final float SMALL_GROWS = 6f;

    private final Matrix matrix = new Matrix();
    private final GestureDetector gestures;
    private final ScaleGestureDetector pinch;
    private float fit = 1f;
    private float scale = 1f;
    private float left;
    private float top;
    private final Listener listener;
    private final OverScroller flight;
    private ValueAnimator gliding;

    ZoomPicture(Context context, Listener listener) {
        super(context);
        this.listener = listener;
        flight = new OverScroller(context);
        setScaleType(ScaleType.MATRIX);
        pinch = new ScaleGestureDetector(context, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override
            public boolean onScale(ScaleGestureDetector detector) {
                zoom(scale * detector.getScaleFactor(), detector.getFocusX(), detector.getFocusY());
                return true;
            }
        });
        pinch.setQuickScaleEnabled(false);
        gestures = new GestureDetector(context, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onDown(MotionEvent e) {
                flight.forceFinished(true);
                return true;
            }

            @Override
            public boolean onSingleTapConfirmed(MotionEvent e) {
                listener.onTap();
                return true;
            }

            @Override
            public boolean onDoubleTap(MotionEvent e) {
                glide(isZoomed() ? 1f : closer(), e.getX(), e.getY());
                return true;
            }

            @Override
            public boolean onScroll(MotionEvent from, MotionEvent to, float x, float y) {
                left -= x;
                top -= y;
                place();
                return true;
            }

            @Override
            public boolean onFling(MotionEvent from, MotionEvent to, float byX, float byY) {
                if (isZoomed()) {
                    Drawable drawable = getDrawable();
                    float now = fit * scale;
                    int roomX = (int) Math.min(0, getWidth() - drawable.getIntrinsicWidth() * now);
                    int roomY = (int) Math.min(0, getHeight() - drawable.getIntrinsicHeight() * now);
                    flight.fling((int) left, (int) top, (int) byX, (int) byY, roomX, 0, roomY, 0);
                    postInvalidateOnAnimation();
                }
                return true;
            }
        });
    }

    boolean isZoomed() {
        return scale > 1.02f;
    }

    float getZoom() {
        return scale;
    }

    void show(Drawable drawable, boolean keepZoom) {
        Drawable before = getDrawable();
        float middleX = 0.5f;
        float middleY = 0.5f;
        if (keepZoom && before != null && before.getIntrinsicWidth() > 0) {
            middleX = (getWidth() / 2f - left) / (before.getIntrinsicWidth() * fit * scale);
            middleY = (getHeight() / 2f - top) / (before.getIntrinsicHeight() * fit * scale);
        }
        setImageDrawable(drawable);
        if (!keepZoom) {
            scale = 1f;
        }
        measureFit();
        if (keepZoom && drawable != null && isZoomed()) {
            left = getWidth() / 2f - middleX * drawable.getIntrinsicWidth() * fit * scale;
            top = getHeight() / 2f - middleY * drawable.getIntrinsicHeight() * fit * scale;
            place();
        }
    }

    private void measureFit() {
        Drawable drawable = getDrawable();
        if (drawable == null || getWidth() == 0 || drawable.getIntrinsicWidth() <= 0) {
            return;
        }
        fit = Math.min((float) getWidth() / drawable.getIntrinsicWidth(), (float) getHeight() / drawable.getIntrinsicHeight());
        fit = Math.min(fit, SMALL_GROWS);
        place();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        super.onSizeChanged(w, h, oldW, oldH);
        measureFit();
    }

    private void zoom(float wanted, float x, float y) {
        float next = Math.max(1f, Math.min(MAX, wanted));
        left = x - (x - left) * next / scale;
        top = y - (y - top) * next / scale;
        scale = next;
        place();
        listener.onZoom(next);
    }

    private float closer() {
        Drawable drawable = getDrawable();
        if (drawable == null || drawable.getIntrinsicWidth() <= 0) {
            return DOUBLE_TAP;
        }
        float whole = Math.max((float) getWidth() / drawable.getIntrinsicWidth(), (float) getHeight() / drawable.getIntrinsicHeight()) / fit;
        return Math.max(DOUBLE_TAP, Math.min(MOST_DOUBLE_TAP, whole));
    }

    private void glide(float wanted, float x, float y) {
        if (gliding != null) {
            gliding.cancel();
        }
        gliding = ValueAnimator.ofFloat(scale, wanted);
        gliding.setDuration(GLIDE_MS);
        gliding.addUpdateListener(animation -> zoom((float) animation.getAnimatedValue(), x, y));
        gliding.start();
    }

    void rest() {
        if (isZoomed()) {
            scale = 1f;
            place();
        }
    }

    boolean canPan(float by) {
        Drawable drawable = getDrawable();
        if (drawable == null || !isZoomed()) {
            return false;
        }
        float room = getWidth() - drawable.getIntrinsicWidth() * fit * scale;
        return by > 0 ? left < -1 : left > room + 1;
    }

    @Override
    public void computeScroll() {
        if (flight.computeScrollOffset()) {
            left = flight.getCurrX();
            top = flight.getCurrY();
            place();
            postInvalidateOnAnimation();
        }
    }

    private static float hold(float at, float size, float room) {
        return size <= room ? (room - size) / 2 : Math.max(room - size, Math.min(0, at));
    }

    private void place() {
        Drawable drawable = getDrawable();
        if (drawable == null) {
            return;
        }
        float now = fit * scale;
        left = hold(left, drawable.getIntrinsicWidth() * now, getWidth());
        top = hold(top, drawable.getIntrinsicHeight() * now, getHeight());
        matrix.setScale(now, now);
        matrix.postTranslate(left, top);
        setImageMatrix(matrix);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        pinch.onTouchEvent(event);
        if (!pinch.isInProgress() || event.getActionMasked() != MotionEvent.ACTION_MOVE) {
            gestures.onTouchEvent(event);
        }
        return true;
    }
}
