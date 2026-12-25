package com.limelight.ui.keys;

final class PanelGeometry {
    private static final int NARROW_DP = 480;

    private PanelGeometry() {
    }

    static float clamp(float v, float min, float max) {
        return Math.max(min, Math.min(v, max));
    }

    static boolean isNarrow(int widthPx, float density) {
        return widthPx < NARROW_DP * density;
    }

    static float within(float position, int size, int total, int leadInset, int trailInset, int margin) {
        float min = leadInset + margin;
        return clamp(position, min, Math.max(min, total - trailInset - margin - size));
    }

    static float panelY(float desiredY, int panelHeight, int overlayHeight, int topInset, int bottomInset,
                        int imeBottom, int imeMargin) {
        float max = Math.max(topInset, overlayHeight - bottomInset - panelHeight);
        float y = desiredY;
        if (imeBottom > 0) {
            y = Math.min(y, overlayHeight - imeBottom - imeMargin - panelHeight);
        }
        return clamp(y, topInset, max);
    }

    static float dockedY(boolean top, int panelHeight, int overlayHeight, int topInset, int bottomInset, int imeBottom) {
        return panelY(top ? topInset : overlayHeight, panelHeight, overlayHeight, topInset, bottomInset, imeBottom, 0);
    }

    static float besidePanel(float y, int size, boolean panelOnTop, float panelTop, float panelBottom,
                             int highest, int lowest, int margin) {
        if (y + size + margin <= panelTop || y - margin >= panelBottom) {
            return y;
        }
        if (panelOnTop) {
            float below = panelBottom + margin;
            return below + size <= lowest ? below : -1;
        }
        float above = panelTop - margin - size;
        return above >= highest ? above : -1;
    }
}
