package com.limelight.ui.zoom;

public final class TwoFingerGesture {
    public enum Kind {
        NONE,
        UNDECIDED,
        SCROLL,
        VIEW
    }

    private final float pinchSlop;
    private final float dragSlop;
    private Kind kind = Kind.NONE;
    private float startSpan;
    private float startX;
    private float startY;
    private float lastSpan;
    private float lastX;
    private float lastY;
    private float ratio = 1f;
    private float dx;
    private float dy;

    public TwoFingerGesture(float pinchSlop, float dragSlop) {
        this.pinchSlop = pinchSlop;
        this.dragSlop = dragSlop;
    }

    public Kind kind() {
        return kind;
    }

    public void clear() {
        kind = Kind.NONE;
    }

    public void begin(float x0, float y0, float x1, float y1) {
        kind = Kind.UNDECIDED;
        startSpan = span(x0, y0, x1, y1);
        startX = (x0 + x1) / 2;
        startY = (y0 + y1) / 2;
    }

    public void resume(float x0, float y0, float x1, float y1) {
        kind = Kind.VIEW;
        remember(x0, y0, x1, y1);
    }

    public Kind move(float x0, float y0, float x1, float y1, boolean dragMovesView) {
        if (kind == Kind.UNDECIDED) {
            float spread = Math.abs(span(x0, y0, x1, y1) - startSpan);
            float moved = (float) Math.hypot((x0 + x1) / 2 - startX, (y0 + y1) / 2 - startY);
            if (spread > pinchSlop || (dragMovesView && moved > dragSlop)) {
                kind = Kind.VIEW;
                remember(x0, y0, x1, y1);
            } else if (moved > dragSlop && spread < moved) {
                kind = Kind.SCROLL;
            }
        } else if (kind == Kind.VIEW) {
            float previousSpan = lastSpan;
            float previousX = lastX;
            float previousY = lastY;
            remember(x0, y0, x1, y1);
            ratio = lastSpan / previousSpan;
            dx = lastX - previousX;
            dy = lastY - previousY;
            return kind;
        }
        ratio = 1f;
        dx = 0;
        dy = 0;
        return kind;
    }

    public float ratio() {
        return ratio;
    }

    public float focusX() {
        return lastX - dx;
    }

    public float focusY() {
        return lastY - dy;
    }

    public float dx() {
        return dx;
    }

    public float dy() {
        return dy;
    }

    private void remember(float x0, float y0, float x1, float y1) {
        lastSpan = span(x0, y0, x1, y1);
        lastX = (x0 + x1) / 2;
        lastY = (y0 + y1) / 2;
    }

    private static float span(float x0, float y0, float x1, float y1) {
        return Math.max(1f, (float) Math.hypot(x1 - x0, y1 - y0));
    }
}
