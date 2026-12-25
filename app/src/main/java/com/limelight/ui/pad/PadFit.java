package com.limelight.ui.pad;

import java.util.List;

final class PadFit {
    static final float MIN_SCALE = 0.5f;
    private static final float COMFORT_SCALE = 0.8f;
    private static final float GAP = 4;
    private static final float SEARCH_STEP = 8;
    private static final float GRID = 4;
    private static final float MAGNET = 4;
    private static final float KEYS_BUTTON = 48;
    private static final float KEYS_BUTTON_EDGE = 4;
    private static final float KEYS_BUTTON_Y = 0.35f;

    private final PadLayout layout;
    private final float width;
    private final float height;
    final float[] x;
    final float[] y;
    float scale = 1;

    PadFit(PadLayout layout, float width, float height) {
        this.layout = layout;
        this.width = width;
        this.height = height;
        int n = layout.controls.size();
        x = new float[n];
        y = new float[n];
        solve();
    }

    private void solve() {
        if (layout.isReference(width, height)) {
            scale = layout.refScale;
            placeAll(scale);
            clampAll(scale);
            return;
        }
        for (int step = 0; step <= 8; step++) {
            scale = 1 - step * (1 - COMFORT_SCALE) / 8;
            placeAll(scale);
            if (fits(scale)) {
                return;
            }
        }
        for (scale = COMFORT_SCALE; scale > MIN_SCALE - 0.01f; scale -= 0.1f) {
            if (rearrange(scale)) {
                return;
            }
        }
        scale = MIN_SCALE;
        placeAll(scale);
        clampAll(scale);
    }

    private float radius(int i, float s) {
        return layout.controls.get(i).size * s / 2;
    }

    private void placeAll(float s) {
        for (int i = 0; i < x.length; i++) {
            PadControl c = layout.controls.get(i);
            x[i] = c.right ? width - c.x * s : c.x * s;
            y[i] = c.bottom ? height - c.y * s : c.y * s;
        }
    }

    private void clampAll(float s) {
        for (int i = 0; i < x.length; i++) {
            float r = radius(i, s);
            x[i] = clamp(x[i], r, width);
            y[i] = clamp(y[i], r, height);
        }
    }

    static float clamp(float v, float r, float total) {
        return Math.max(r, Math.min(v, Math.max(r, total - r)));
    }

    private boolean fits(float s) {
        for (int i = 0; i < x.length; i++) {
            float r = radius(i, s);
            if (x[i] < r || y[i] < r || x[i] > width - r || y[i] > height - r || underKeysButton(x[i], y[i], r)) {
                return false;
            }
            PadControl a = layout.controls.get(i);
            for (int j = 0; j < i; j++) {
                PadControl b = layout.controls.get(j);
                if ((a.right != b.right || a.bottom != b.bottom)
                        && touching(x[i], y[i], r, x[j], y[j], radius(j, s))
                        && !touchingAtReference(a, b)) {
                    return false;
                }
            }
        }
        return true;
    }

    private boolean touchingAtReference(PadControl a, PadControl b) {
        if (layout.refWidth <= 0) {
            return false;
        }
        float s = layout.refScale;
        float w = layout.refWidth;
        float h = layout.refHeight;
        return touching(a.right ? w - a.x * s : a.x * s, a.bottom ? h - a.y * s : a.y * s, a.size * s / 2,
                b.right ? w - b.x * s : b.x * s, b.bottom ? h - b.y * s : b.y * s, b.size * s / 2);
    }

    private boolean underKeysButton(float cx, float cy, float r) {
        float top = KEYS_BUTTON_Y * (height - KEYS_BUTTON);
        float dx = Math.max(0, width - KEYS_BUTTON_EDGE - KEYS_BUTTON - cx);
        float dy = Math.max(0, Math.max(top - cy, cy - top - KEYS_BUTTON));
        return dx * dx + dy * dy < r * r;
    }

    private static boolean touching(float ax, float ay, float ar, float bx, float by, float br) {
        float dx = ax - bx;
        float dy = ay - by;
        float d = ar + br + GAP;
        return dx * dx + dy * dy < d * d;
    }

    private boolean rearrange(float s) {
        placeAll(s);
        clampAll(s);
        int n = x.length;
        boolean[] done = new boolean[n];
        for (int round = 0; round < n; round++) {
            int pick = -1;
            for (int i = 0; i < n; i++) {
                if (!done[i] && (pick < 0 || layout.controls.get(i).size > layout.controls.get(pick).size)) {
                    pick = i;
                }
            }
            if (!settle(pick, done, s)) {
                return false;
            }
            done[pick] = true;
        }
        return true;
    }

    private boolean settle(int i, boolean[] done, float s) {
        float r = radius(i, s);
        if (free(i, x[i], y[i], r, done, s)) {
            return true;
        }
        float bestX = 0;
        float bestY = 0;
        float best = Float.MAX_VALUE;
        for (float cy = r + GAP; cy <= height - r - GAP; cy += SEARCH_STEP) {
            for (float cx = r + GAP; cx <= width - r - GAP; cx += SEARCH_STEP) {
                float d = (cx - x[i]) * (cx - x[i]) + (cy - y[i]) * (cy - y[i]);
                if (d < best && free(i, cx, cy, r, done, s)) {
                    best = d;
                    bestX = cx;
                    bestY = cy;
                }
            }
        }
        if (best == Float.MAX_VALUE) {
            return false;
        }
        x[i] = bestX;
        y[i] = bestY;
        return true;
    }

    private boolean free(int i, float cx, float cy, float r, boolean[] done, float s) {
        if (underKeysButton(cx, cy, r)) {
            return false;
        }
        for (int j = 0; j < x.length; j++) {
            if (j != i && done[j] && touching(cx, cy, r, x[j], y[j], radius(j, s))) {
                return false;
            }
        }
        return true;
    }

    boolean moveToFreeSpot(int i) {
        boolean[] others = new boolean[x.length];
        for (int j = 0; j < others.length; j++) {
            others[j] = j != i;
        }
        return settle(i, others, scale);
    }

    void moveTo(int i, float cx, float cy) {
        float r = radius(i, scale);
        x[i] = clamp(snap(cx, width, x, i), r, width);
        y[i] = clamp(snap(cy, height, y, i), r, height);
    }

    private static float snap(float v, float total, float[] others, int self) {
        float best = MAGNET;
        float result = v < total / 2 ? Math.round(v / GRID) * GRID : total - Math.round((total - v) / GRID) * GRID;
        for (int j = 0; j < others.length; j++) {
            float d = Math.abs(others[j] - v);
            if (j != self && d < best) {
                best = d;
                result = others[j];
            }
        }
        return result;
    }

    void commit() {
        List<PadControl> controls = layout.controls;
        for (int i = 0; i < x.length; i++) {
            PadControl c = controls.get(i);
            float wasX = c.right ? width - c.x * scale : c.x * scale;
            float wasY = c.bottom ? height - c.y * scale : c.y * scale;
            if (Math.abs(wasX - x[i]) > 0.5f) {
                c.right = x[i] > width / 2;
                c.x = (c.right ? width - x[i] : x[i]) / scale;
            }
            if (Math.abs(wasY - y[i]) > 0.5f) {
                c.bottom = y[i] > height / 2;
                c.y = (c.bottom ? height - y[i] : y[i]) / scale;
            }
        }
        layout.refWidth = width;
        layout.refHeight = height;
        layout.refScale = scale;
    }
}
