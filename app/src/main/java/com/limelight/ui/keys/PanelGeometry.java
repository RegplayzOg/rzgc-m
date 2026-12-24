package com.limelight.ui.keys;

final class PanelGeometry {
    private PanelGeometry() {
    }

    static float clamp(float v, float min, float max) {
        return Math.max(min, Math.min(v, max));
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
}
