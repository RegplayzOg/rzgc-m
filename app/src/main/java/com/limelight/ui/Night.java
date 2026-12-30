package com.limelight.ui;

public final class Night {
    public static final int BASE = 0xFF0A0A0A;
    public static final int DEEP = 0xFF000000;
    public static final int RAISED = 0xFF262626;
    public static final int RING = 0xFF4A4A4A;
    public static final int TEXT = 0xFFF2F2F2;
    public static final int DIM = 0xFFA6A6A6;
    public static final int LIGHT = 0xFFEDEDED;
    public static final int INK = 0xFF111111;

    private Night() {
    }

    public static int alpha(int color, int alpha) {
        return color & 0x00FFFFFF | alpha << 24;
    }
}
