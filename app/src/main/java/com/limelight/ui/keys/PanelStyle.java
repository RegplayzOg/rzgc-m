package com.limelight.ui.keys;

import android.content.Context;
import android.util.TypedValue;

public final class PanelStyle {
    public static final int CARD = 0xF2101010;
    public static final int KEY = 0xFF2C2C2C;
    public static final int KEY_SOFT = 0xFF1E1E1E;
    public static final int ROW = 0xFF161616;
    public static final int FIELD = 0xFF050505;
    public static final int FIELD_EDGE = 0xFF5C5C5C;
    public static final int TRACK = 0xFF3A3A3A;
    public static final int ON = 0xFF6E6E6E;
    public static final int LIGHT = 0xFFEDEDED;
    public static final int TEXT = 0xFFF2F2F2;
    public static final int TEXT_DIM = 0xFFA6A6A6;
    public static final int TEXT_HINT = 0xFF8C8C8C;
    public static final int TEXT_DARK = 0xFF111111;
    public static final int WARN = 0xFFFFA487;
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
