package com.limelight.ui.keys;

import android.content.Context;
import android.util.TypedValue;

public final class PanelStyle {
    public static final int CARD = 0xE60E1630;
    public static final int CARD_EDGE = 0xFF2A3763;
    public static final int KEY = 0xFF2C3A68;
    public static final int KEY_SOFT = 0xFF1E2950;
    public static final int ROW = 0xFF1A2447;
    public static final int FIELD = 0xFF070C1C;
    public static final int FIELD_EDGE = 0xFF4A5A91;
    public static final int ON = 0xFF3F7FEA;
    public static final int ON_DARK = 0xFF1D3F80;
    public static final int LOCKED = 0xFFD9822B;
    public static final int PRIMARY = 0xFFF4E4BC;
    public static final int TEXT = 0xFFEEF2FD;
    public static final int TEXT_DIM = 0xFFA3B0D6;
    public static final int TEXT_DARK = 0xFF0B1228;
    public static final int GAP_DP = 4;

    private PanelStyle() {
    }

    public static float density(Context context) {
        return context.getResources().getDisplayMetrics().density;
    }

    public static int dp(Context context, float value) {
        return Math.round(value * density(context));
    }

    public static float sp(Context context, float value) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, value,
                context.getResources().getDisplayMetrics());
    }

    public static int blend(int from, int to, float amount) {
        int out = 0;
        for (int shift = 0; shift < 32; shift += 8) {
            int a = (from >>> shift) & 0xFF;
            int b = (to >>> shift) & 0xFF;
            out |= Math.round(a + (b - a) * amount) << shift;
        }
        return out;
    }
}
