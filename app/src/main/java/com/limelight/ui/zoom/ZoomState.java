package com.limelight.ui.zoom;

public final class ZoomState {
    public static final float MAX_SCALE = 5f;
    private static final float SNAP_SCALE = 1.06f;

    private float containerWidth;
    private float containerHeight;
    private float baseWidth;
    private float baseHeight;
    private float scale = 1f;
    private float x;
    private float y;
    private float covered;
    private boolean shifted;
    private float unshiftedY;
    private boolean movedWhileCovered;

    public void setSizes(float containerWidth, float containerHeight, float baseWidth, float baseHeight) {
        if (this.containerWidth == containerWidth && this.containerHeight == containerHeight
                && this.baseWidth == baseWidth && this.baseHeight == baseHeight) {
            return;
        }
        float centerX = this.baseWidth > 0 ? toLocalX(this.containerWidth / 2) / this.baseWidth : 0.5f;
        float centerY = this.baseHeight > 0 ? toLocalY(this.containerHeight / 2) / this.baseHeight : 0.5f;
        this.containerWidth = containerWidth;
        this.containerHeight = containerHeight;
        this.baseWidth = baseWidth;
        this.baseHeight = baseHeight;
        x = containerWidth / 2 - centerX * baseWidth * scale;
        y = containerHeight / 2 - centerY * baseHeight * scale;
        shifted = false;
        clamp();
    }

    public float scale() {
        return scale;
    }

    public float x() {
        return x;
    }

    public float y() {
        return y;
    }

    public boolean isZoomed() {
        return scale > 1f;
    }

    public float toLocalX(float containerX) {
        return (containerX - x) / scale;
    }

    public float toLocalY(float containerY) {
        return (containerY - y) / scale;
    }

    public void transform(float focusX, float focusY, float ratio, float dx, float dy) {
        float next = Math.max(1f, Math.min(MAX_SCALE, scale * ratio));
        float applied = next / scale;
        x = focusX - (focusX - x) * applied + dx;
        y = focusY - (focusY - y) * applied + dy;
        scale = next;
        shifted = false;
        movedWhileCovered = covered > 0;
        clamp();
    }

    public void settle() {
        if (scale < SNAP_SCALE) {
            reset();
        }
    }

    public void reset() {
        scale = 1f;
        x = (containerWidth - baseWidth) / 2;
        y = (containerHeight - baseHeight) / 2;
        shifted = false;
        clamp();
    }

    public void setCovered(float covered, float revealLocalY, float margin) {
        this.covered = Math.max(0, Math.min(covered, containerHeight));
        if (shifted) {
            y = unshiftedY;
            shifted = false;
        }
        if (this.covered == 0) {
            movedWhileCovered = false;
        }
        if (this.covered > 0 && revealLocalY >= 0 && !movedWhileCovered) {
            float limit = containerHeight - this.covered - margin;
            float overlap = y + revealLocalY * scale - limit;
            if (overlap > 0) {
                unshiftedY = y;
                shifted = true;
                y -= overlap;
            }
        }
        clamp();
    }

    public float covered() {
        return covered;
    }

    public float clampVisibleX(float localX) {
        float min = Math.max(0, toLocalX(0));
        float max = Math.min(baseWidth, toLocalX(containerWidth));
        return Math.max(min, Math.min(max, localX));
    }

    public float clampVisibleY(float localY) {
        float min = Math.max(0, toLocalY(0));
        float max = Math.max(min, Math.min(baseHeight, toLocalY(containerHeight - covered)));
        return Math.max(min, Math.min(max, localY));
    }

    private void clamp() {
        x = clampAxis(x, containerWidth, baseWidth * scale, 0);
        y = clampAxis(y, containerHeight, baseHeight * scale, covered);
    }

    private static float clampAxis(float position, float container, float size, float hidden) {
        float high = size <= container ? (container - size) / 2 : 0;
        float low = size <= container ? high : container - size;
        if (hidden > 0) {
            low = Math.min(low, container - hidden - size);
        }
        return Math.max(low, Math.min(high, position));
    }
}
