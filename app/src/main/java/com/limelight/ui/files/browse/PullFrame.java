package com.limelight.ui.files.browse;

import android.content.Context;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.FrameLayout;
import android.widget.ProgressBar;

import com.limelight.ui.files.Parts;

public final class PullFrame extends FrameLayout {
    private static final int FAR_DP = 72;
    private static final int SPINNER_DP = 40;
    private static final int LEAVE_MS = 180;
    private static final int LONGEST_MS = 8000;

    private final Runnable refresh;
    private final ProgressBar spinner;
    private final int slop;
    private final Runnable leave = this::done;
    private float downX;
    private float downY;
    private float pulled;
    private boolean pulling;
    private boolean busy;
    private boolean allowed = true;

    public PullFrame(Context context, Runnable refresh) {
        super(context);
        this.refresh = refresh;
        slop = ViewConfiguration.get(context).getScaledTouchSlop();
        spinner = new ProgressBar(context);
        int inner = Parts.dp(this, 6);
        spinner.setPadding(inner, inner, inner, inner);
        spinner.setBackground(Parts.round(context, Parts.TILE, SPINNER_DP / 2f));
        spinner.setVisibility(GONE);
        spinner.setElevation(Parts.dp(this, 6));
        spinner.setContentDescription("Refreshing");
    }

    public void build() {
        int side = Parts.dp(this, SPINNER_DP);
        addView(spinner, Parts.placed(side, side, Gravity.TOP | Gravity.CENTER_HORIZONTAL));
    }

    public void allow(boolean on) {
        allowed = on;
    }

    private boolean isAtTop() {
        for (int i = getChildCount() - 1; i >= 0; i--) {
            View child = getChildAt(i);
            if (child != spinner && child.getVisibility() == VISIBLE && child.canScrollVertically(-1)) {
                return false;
            }
        }
        return true;
    }

    private void place(float distance) {
        spinner.setTranslationY(distance - Parts.dp(this, SPINNER_DP + 8));
        float part = Math.min(1f, distance / Parts.dp(this, FAR_DP));
        spinner.setAlpha(part);
        spinner.setScaleX(0.6f + 0.4f * part);
        spinner.setScaleY(0.6f + 0.4f * part);
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = event.getX();
                downY = event.getY();
                pulling = false;
                return false;
            case MotionEvent.ACTION_MOVE:
                float down = event.getY() - downY;
                if (allowed && !busy && down > slop && down > Math.abs(event.getX() - downX) * 1.5f && isAtTop()) {
                    pulling = true;
                    downY = event.getY();
                    pulled = 0;
                    spinner.animate().cancel();
                    spinner.setVisibility(VISIBLE);
                    place(0);
                    return true;
                }
                return false;
            default:
                return false;
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (!pulling) {
            return super.onTouchEvent(event);
        }
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_MOVE:
                pulled = Math.max(0, event.getY() - downY) * 0.55f;
                place(Math.min(pulled, Parts.dp(this, FAR_DP) * 1.3f));
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                pulling = false;
                if (event.getActionMasked() == MotionEvent.ACTION_UP && pulled >= Parts.dp(this, FAR_DP)) {
                    busy = true;
                    place(Parts.dp(this, FAR_DP));
                    postDelayed(leave, LONGEST_MS);
                    refresh.run();
                } else {
                    hide();
                }
                return true;
            default:
                return true;
        }
    }

    private void hide() {
        spinner.animate().alpha(0f).setDuration(LEAVE_MS).withEndAction(() -> spinner.setVisibility(GONE));
    }

    public void done() {
        if (busy) {
            busy = false;
            removeCallbacks(leave);
            hide();
        }
    }
}
