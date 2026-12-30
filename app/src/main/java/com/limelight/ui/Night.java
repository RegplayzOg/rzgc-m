package com.limelight.ui;

public final class Night {
    public static final int BASE = 0xFF0A1024;
    public static final int DEEP = 0xFF060A18;
    public static final int CARD = 0xFF121B38;
    public static final int RAISED = 0xFF1E2950;
    public static final int LINE = 0xFF2A3763;
    public static final int TEXT = 0xFFEEF2FD;
    public static final int DIM = 0xFFA3B0D6;
    public static final int BEAM = 0xFF3F7FEA;
    public static final int GLOW = 0xFF9CC0FF;
    public static final int MOON = 0xFFF4E4BC;
    public static final int MOON_SHADE = 0xFFDCC792;
    public static final int INK = 0xFF0B1228;
    public static final int WARN = 0xFFFFA487;

    private Night() {
    }

    public static int alpha(int color, int alpha) {
        return color & 0x00FFFFFF | alpha << 24;
    }
}
