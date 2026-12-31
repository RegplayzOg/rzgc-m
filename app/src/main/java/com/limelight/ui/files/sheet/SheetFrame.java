package com.limelight.ui.files.sheet;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;

import com.limelight.ui.files.Parts;

final class SheetFrame extends FrameLayout {
    private static final int WIDEST_DP = 560;
    private static final int SCRIM = 0xA6000000;
    private static final int COME_MS = 240;
    private static final int GO_MS = 160;

    final LinearLayout body;
    private final View scrim;
    private final LinearLayout panel;
    private final ScrollView scroll;
    private final Runnable onClosed;
    private final int slop;
    private VelocityTracker speed;
    private float downX;
    private float downY;
    private boolean dragging;
    private boolean outside;
    private boolean leaving;

    SheetFrame(Context context, Runnable onClosed) {
        super(context);
        this.onClosed = onClosed;
        slop = ViewConfiguration.get(context).getScaledTouchSlop();
        scrim = new View(context);
        scrim.setBackgroundColor(SCRIM);
        addView(scrim, Parts.filled());
        panel = Parts.column(context);
        float round = Parts.dp(this, 24);
        GradientDrawable shape = Parts.round(context, Parts.SHEET, 0);
        shape.setCornerRadii(new float[]{round, round, round, round, 0, 0, 0, 0});
        panel.setBackground(shape);
        panel.setClickable(true);
        View handle = new View(context);
        handle.setBackground(Parts.round(context, 0xFF4A4A4A, 2));
        LinearLayout.LayoutParams grip = Parts.spaced(context, Parts.dp(this, 36), Parts.dp(this, 4), 0, 10);
        grip.gravity = Gravity.CENTER_HORIZONTAL;
        grip.bottomMargin = Parts.dp(this, 6);
        panel.addView(handle, grip);
        scroll = new ScrollView(context);
        scroll.setVerticalScrollBarEnabled(false);
        body = Parts.column(context);
        int side = Parts.dp(this, 20);
        body.setClipToPadding(false);
        body.setPadding(side, Parts.dp(this, 8), side, Parts.dp(this, 20));
        scroll.addView(body);
        panel.addView(scroll, new LinearLayout.LayoutParams(Parts.FILL, Parts.WRAP));
        addView(panel, Parts.placed(Parts.FILL, Parts.WRAP, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL));
    }

    void edges(int left, int top, int right, int bottom) {
        LayoutParams place = (LayoutParams) panel.getLayoutParams();
        place.setMargins(left, top + Parts.dp(this, 16), right, 0);
        panel.setLayoutParams(place);
        panel.setPadding(0, 0, 0, bottom);
    }

    @Override
    protected void onMeasure(int width, int height) {
        LayoutParams place = (LayoutParams) panel.getLayoutParams();
        int room = MeasureSpec.getSize(width) - place.leftMargin - place.rightMargin;
        int widest = Parts.dp(this, WIDEST_DP);
        place.width = room > widest ? widest : Parts.FILL;
        super.onMeasure(width, height);
    }

    void come() {
        scrim.setAlpha(0);
        scrim.animate().alpha(1).setDuration(COME_MS);
        panel.setVisibility(INVISIBLE);
        panel.post(() -> {
            panel.setVisibility(VISIBLE);
            panel.setTranslationY(panel.getHeight());
            panel.animate().translationY(0).setDuration(COME_MS).setInterpolator(new DecelerateInterpolator(2f));
        });
    }

    void leave() {
        if (leaving) {
            return;
        }
        leaving = true;
        scrim.animate().alpha(0).setDuration(GO_MS);
        panel.animate().translationY(Math.max(panel.getHeight(), 1)).setDuration(GO_MS).setListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                onClosed.run();
            }
        });
    }

    private boolean isOnPanel(MotionEvent event) {
        return event.getX() >= panel.getLeft() && event.getX() < panel.getRight() && event.getY() >= panel.getTop();
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = event.getX();
                downY = event.getY();
                outside = !isOnPanel(event);
                dragging = false;
                return outside;
            case MotionEvent.ACTION_MOVE:
                float down = event.getY() - downY;
                if (down > slop && down > Math.abs(event.getX() - downX) && scroll.getScrollY() == 0) {
                    dragging = true;
                    downY = event.getY();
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
        if (outside) {
            if (event.getActionMasked() == MotionEvent.ACTION_UP) {
                leave();
            }
            return true;
        }
        if (!dragging) {
            return true;
        }
        speed.addMovement(event);
        float moved = Math.max(0, event.getY() - downY);
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_MOVE:
                panel.setTranslationY(moved);
                scrim.setAlpha(1 - Math.min(1, moved / Math.max(1, panel.getHeight())));
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                speed.computeCurrentVelocity(1000);
                boolean away = moved > panel.getHeight() / 3f || speed.getYVelocity() > Parts.dp(this, 700);
                speed.recycle();
                dragging = false;
                if (away && event.getActionMasked() == MotionEvent.ACTION_UP) {
                    leave();
                } else {
                    panel.animate().translationY(0).setDuration(GO_MS);
                    scrim.animate().alpha(1).setDuration(GO_MS);
                }
                break;
            default:
                break;
        }
        return true;
    }
}
