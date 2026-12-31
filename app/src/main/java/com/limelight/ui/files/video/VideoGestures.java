package com.limelight.ui.files.video;

import android.content.Context;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;

import com.limelight.ui.files.Parts;

final class VideoGestures {
    interface Listener {
        void onTap();

        void onMiddleTwice();

        void onJump(boolean forward);

        void onHold(boolean on);

        void onSlide(boolean right, float part, boolean begins);

        void onSlideEnd();

        void onSpread(boolean wide);
    }

    private static final long AGAIN_MS = 650;
    private static final float SIDE = 0.36f;
    private static final int EDGE_DP = 36;
    private static final int START_DP = 14;

    private final View view;
    private final Listener listener;
    private final GestureDetector gestures;
    private final ScaleGestureDetector pinch;
    private float downX;
    private float downY;
    private float slideY;
    private long jumpUntil;
    private boolean jumpForward;
    private boolean swallowed;
    private boolean sliding;
    private boolean holding;
    private boolean pinched;

    VideoGestures(Context context, View view, Listener listener) {
        this.view = view;
        this.listener = listener;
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
                int side = side(e.getX());
                if (side == 0) {
                    listener.onMiddleTwice();
                } else {
                    jump(side > 0, e.getEventTime());
                }
                return true;
            }

            @Override
            public void onLongPress(MotionEvent e) {
                if (!sliding && !pinched) {
                    holding = true;
                    listener.onHold(true);
                }
            }
        });
        pinch = new ScaleGestureDetector(context, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            private float total;

            @Override
            public boolean onScaleBegin(ScaleGestureDetector detector) {
                total = 1;
                return true;
            }

            @Override
            public boolean onScale(ScaleGestureDetector detector) {
                pinched = true;
                total *= detector.getScaleFactor();
                if (total > 1.15f || total < 0.87f) {
                    listener.onSpread(total > 1);
                }
                return true;
            }
        });
        pinch.setQuickScaleEnabled(false);
    }

    private int side(float x) {
        return x < view.getWidth() * SIDE ? -1 : x > view.getWidth() * (1 - SIDE) ? 1 : 0;
    }

    private void jump(boolean forward, long now) {
        jumpForward = forward;
        jumpUntil = now + AGAIN_MS;
        listener.onJump(forward);
    }

    boolean onTouch(MotionEvent event) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            downX = event.getX();
            downY = event.getY();
            sliding = false;
            pinched = false;
            swallowed = event.getEventTime() < jumpUntil && side(downX) == (jumpForward ? 1 : -1);
            if (swallowed) {
                jump(jumpForward, event.getEventTime());
            }
        }
        if (swallowed) {
            return true;
        }
        pinch.onTouchEvent(event);
        if (action == MotionEvent.ACTION_MOVE && event.getPointerCount() == 1 && !pinched && !holding) {
            slide(event);
        }
        if (sliding) {
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                sliding = false;
                listener.onSlideEnd();
            }
            return true;
        }
        gestures.onTouchEvent(event);
        if (holding && (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL)) {
            holding = false;
            listener.onHold(false);
        }
        return true;
    }

    private void slide(MotionEvent event) {
        float x = event.getX() - downX;
        float y = event.getY() - downY;
        boolean right = downX > view.getWidth() / 2f;
        if (!sliding) {
            int edge = Parts.dp(view, EDGE_DP);
            boolean inside = downY > edge && downY < view.getHeight() - edge;
            if (!inside || Math.abs(y) < Parts.dp(view, START_DP) || Math.abs(y) < Math.abs(x) * 1.5f) {
                return;
            }
            sliding = true;
            slideY = event.getY();
            MotionEvent stop = MotionEvent.obtain(event);
            stop.setAction(MotionEvent.ACTION_CANCEL);
            gestures.onTouchEvent(stop);
            stop.recycle();
            listener.onSlide(right, 0, true);
            return;
        }
        listener.onSlide(right, (slideY - event.getY()) / (view.getHeight() * 0.7f), false);
    }
}
