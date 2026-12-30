package com.limelight.ui.files;

import android.content.Context;
import android.graphics.Matrix;
import android.graphics.drawable.Drawable;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.widget.ImageView;

final class ZoomPicture extends ImageView {
    interface Listener {
        void onTap();

        void onSwipe(int direction);
    }

    private static final float MAX = 12f;
    private static final float DOUBLE_TAP = 3f;

    private final Matrix matrix = new Matrix();
    private final GestureDetector gestures;
    private final ScaleGestureDetector pinch;
    private float fit = 1f;
    private float scale = 1f;
    private float left;
    private float top;
    private boolean pinched;

    ZoomPicture(Context context, Listener listener) {
        super(context);
        setScaleType(ScaleType.MATRIX);
        pinch = new ScaleGestureDetector(context, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override
            public boolean onScale(ScaleGestureDetector detector) {
                pinched = true;
                zoom(scale * detector.getScaleFactor(), detector.getFocusX(), detector.getFocusY());
                return true;
            }
        });
        pinch.setQuickScaleEnabled(false);
        gestures = new GestureDetector(context, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onDown(MotionEvent e) {
                return true;
            }

            @Override
            public boolean onSingleTapConfirmed(MotionEvent e) {
                listener.onTap();
                return true;
            }

            @Override
            public boolean onDoubleTap(MotionEvent e) {
                zoom(isZoomed() ? 1f : DOUBLE_TAP, e.getX(), e.getY());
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
            public boolean onFling(MotionEvent from, MotionEvent to, float x, float y) {
                if (!pinched && !isZoomed() && Math.abs(x) > Math.abs(y) * 1.5f && Math.abs(x) > Parts.dp(ZoomPicture.this, 300)) {
                    listener.onSwipe(x < 0 ? 1 : -1);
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
        setImageDrawable(drawable);
        if (!keepZoom) {
            scale = 1f;
        }
        measureFit();
    }

    private void measureFit() {
        Drawable drawable = getDrawable();
        if (drawable == null || getWidth() == 0 || drawable.getIntrinsicWidth() <= 0) {
            return;
        }
        fit = Math.min((float) getWidth() / drawable.getIntrinsicWidth(), (float) getHeight() / drawable.getIntrinsicHeight());
        fit = Math.min(fit, 4f);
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
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
            pinched = false;
        }
        pinch.onTouchEvent(event);
        if (!pinch.isInProgress() || event.getActionMasked() != MotionEvent.ACTION_MOVE) {
            gestures.onTouchEvent(event);
        }
        return true;
    }
}
