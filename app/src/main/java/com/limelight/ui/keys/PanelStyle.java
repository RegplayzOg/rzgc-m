package com.limelight.ui.keys;

import android.content.Context;
import android.util.TypedValue;

final class PanelStyle {
    static final int CARD = 0xE6171B22;
    static final int CARD_EDGE = 0xFF2C333D;
    static final int KEY = 0xFF3A404A;
    static final int KEY_SOFT = 0xFF2A3039;
    static final int ROW = 0xFF272E37;
    static final int FIELD = 0xFF0E1116;
    static final int FIELD_EDGE = 0xFF555C68;
    static final int ON = 0xFF2F7DE1;
    static final int ON_DARK = 0xFF174A8C;
    static final int LOCKED = 0xFFD9822B;
    static final int PRIMARY = 0xFFE6E9EE;
    static final int TEXT = 0xFFF2F4F7;
    static final int TEXT_DIM = 0xFFA9B1BE;
    static final int TEXT_DARK = 0xFF14181E;
    static final int GAP_DP = 4;

    private PanelStyle() {
    }

    static float density(Context context) {
        return context.getResources().getDisplayMetrics().density;
    }

    static int dp(Context context, float value) {
        return Math.round(value * density(context));
    }

    static float sp(Context context, float value) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, value,
                context.getResources().getDisplayMetrics());
    }

    static int blend(int from, int to, float amount) {
        int out = 0;
        for (int shift = 0; shift < 32; shift += 8) {
            int a = (from >>> shift) & 0xFF;
            int b = (to >>> shift) & 0xFF;
            out |= Math.round(a + (b - a) * amount) << shift;
        }
        return out;
    }
}
