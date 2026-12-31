package com.limelight.ui.files.video;

import android.content.Context;
import android.view.SurfaceView;
import android.view.View;
import android.widget.FrameLayout;

final class VideoFrame extends FrameLayout {
    final SurfaceView surface;
    private float ratio;
    private boolean filled;

    VideoFrame(Context context) {
        super(context);
        surface = new SurfaceView(context);
        surface.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        addView(surface);
    }

    void setRatio(float value) {
        if (value > 0 && value != ratio) {
            ratio = value;
            requestLayout();
        }
    }

    float getRatio() {
        return ratio;
    }

    void setFilled(boolean on) {
        filled = on;
        requestLayout();
    }

    boolean isFilled() {
        return filled;
    }

    boolean canFill() {
        return ratio > 0 && getHeight() > 0 && Math.abs(ratio - (float) getWidth() / getHeight()) > 0.02f;
    }

    @Override
    protected void onMeasure(int width, int height) {
        int w = MeasureSpec.getSize(width);
        int h = MeasureSpec.getSize(height);
        setMeasuredDimension(w, h);
        int wide = w;
        int high = h;
        if (ratio > 0 && h > 0) {
            boolean flat = ratio > (float) w / h;
            if (flat != filled) {
                high = Math.round(w / ratio);
            } else {
                wide = Math.round(h * ratio);
            }
        }
        surface.measure(MeasureSpec.makeMeasureSpec(wide, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(high, MeasureSpec.EXACTLY));
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        int x = (right - left - surface.getMeasuredWidth()) / 2;
        int y = (bottom - top - surface.getMeasuredHeight()) / 2;
        surface.layout(x, y, x + surface.getMeasuredWidth(), y + surface.getMeasuredHeight());
    }
}
