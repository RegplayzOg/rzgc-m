package com.limelight.ui.files.picture;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.content.Context;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.ViewConfiguration;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;

import com.limelight.ui.files.Parts;

final class PicturePager extends FrameLayout {
    interface Pages {
        int count();

        void fill(ZoomPicture view, int index);

        void onPage(int index);

        void onTap();

        void onZoom(int index, float zoom);
    }

    private static final int GAP_DP = 16;
    private static final int SLIDE_MS = 220;

    private final Pages pages;
    private final ZoomPicture[] views = new ZoomPicture[3];
    private final int[] shown = {-1, -1, -1};
    private final int slop;
    private VelocityTracker speed;
    private float downX;
    private float downY;
    private float drag;
    private boolean dragging;
    private boolean sliding;
    private boolean many;
    private int index;

    PicturePager(Context context, Pages pages) {
        super(context);
        this.pages = pages;
        slop = ViewConfiguration.get(context).getScaledTouchSlop();
        for (int i = 0; i < 3; i++) {
            ZoomPicture view = new ZoomPicture(context, new ZoomPicture.Listener() {
                @Override
                public void onTap() {
                    pages.onTap();
                }

                @Override
                public void onZoom(float zoom) {
                    pages.onZoom(index, zoom);
                }
            });
            views[i] = view;
            addView(view, Parts.filled());
        }
    }

    ZoomPicture view(int number) {
        for (int i = 0; i < 3; i++) {
            if (shown[i] == number) {
                return views[i];
            }
        }
        return null;
    }

    int getIndex() {
        return index;
    }

    void open(int number) {
        index = number;
        for (int i = 0; i < 3; i++) {
            int page = page(i);
            if (shown[i] != page) {
                shown[i] = page;
                if (page < 0 || page >= pages.count()) {
                    views[i].show(null, false);
                    views[i].setVisibility(INVISIBLE);
                } else {
                    views[i].setVisibility(VISIBLE);
                    pages.fill(views[i], page);
                }
            } else if (page != index && page >= 0 && page < pages.count()) {
                views[i].rest();
            }
        }
        drag = 0;
        place();
        pages.onPage(number);
    }

    private int page(int slot) {
        int base = index - 1;
        return base + ((slot - base) % 3 + 3) % 3;
    }

    private float step() {
        return getWidth() + Parts.dp(this, GAP_DP);
    }

    private void place() {
        for (int i = 0; i < 3; i++) {
            views[i].setTranslationX((page(i) - index) * step() + drag);
        }
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        super.onSizeChanged(w, h, oldW, oldH);
        place();
    }

    boolean step(int by) {
        int next = index + by;
        if (sliding || next < 0 || next >= pages.count()) {
            return false;
        }
        slide(by);
        return true;
    }

    private void slide(int by) {
        sliding = true;
        float to = -by * step();
        for (int i = 0; i < 3; i++) {
            views[i].animate().translationX((page(i) - index) * step() + to).setDuration(SLIDE_MS)
                    .setInterpolator(new DecelerateInterpolator(1.6f)).setListener(i > 0 ? null : new AnimatorListenerAdapter() {
                        @Override
                        public void onAnimationEnd(Animator animation) {
                            views[0].animate().setListener(null);
                            sliding = false;
                            if (by == 0) {
                                drag = 0;
                                place();
                            } else {
                                post(() -> open(index + by));
                            }
                        }
                    });
        }
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = event.getX();
                downY = event.getY();
                many = false;
                return sliding;
            case MotionEvent.ACTION_POINTER_DOWN:
                many = true;
                return false;
            case MotionEvent.ACTION_MOVE:
                float x = event.getX() - downX;
                ZoomPicture now = view(index);
                if (!many && !sliding && Math.abs(x) > slop && Math.abs(x) > Math.abs(event.getY() - downY) * 1.2f
                        && (now == null || !now.canPan(x))) {
                    downX = event.getX();
                    dragging = true;
                    speed = VelocityTracker.obtain();
                    return true;
                }
                return false;
            default:
                return false;
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (!dragging) {
            return true;
        }
        speed.addMovement(event);
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_MOVE:
                drag = event.getX() - downX;
                boolean edge = drag > 0 ? index == 0 : index == pages.count() - 1;
                drag = edge ? drag / 3 : drag;
                place();
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                speed.computeCurrentVelocity(1000);
                float fling = speed.getXVelocity();
                speed.recycle();
                dragging = false;
                int by = 0;
                if (event.getActionMasked() == MotionEvent.ACTION_UP) {
                    boolean fast = Math.abs(fling) > Parts.dp(this, 350) && fling > 0 == drag > 0;
                    by = fast || Math.abs(drag) > getWidth() * 0.4f ? drag > 0 ? -1 : 1 : 0;
                    by = index + by < 0 || index + by >= pages.count() ? 0 : by;
                }
                slide(by);
                break;
            default:
                break;
        }
        return true;
    }
}
