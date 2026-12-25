package com.limelight.ui.pad;

final class StickLogic {
    static final int W = 1;
    static final int A = 2;
    static final int S = 4;
    static final int D = 8;
    static final int NONE = -1;

    private static final float ENTER = 0.26f;
    private static final float LEAVE = 0.18f;
    private static final double HALF_SECTOR = 22.5;
    private static final double STICKY = 7;
    private static final int[] MASKS = {D, S | D, S, S | A, A, W | A, W, W | D};

    private StickLogic() {
    }

    static int sector(float dx, float dy, float radius, int previous) {
        float limit = radius * (previous == NONE ? ENTER : LEAVE);
        if (dx * dx + dy * dy < limit * limit) {
            return NONE;
        }
        double angle = Math.toDegrees(Math.atan2(dy, dx));
        if (angle < 0) {
            angle += 360;
        }
        if (previous != NONE) {
            double off = Math.abs(angle - previous * 45);
            if (off > 180) {
                off = 360 - off;
            }
            if (off <= HALF_SECTOR + STICKY) {
                return previous;
            }
        }
        return (int) Math.floor((angle + HALF_SECTOR) / 45) % 8;
    }

    static int mask(int sector) {
        return sector == NONE ? 0 : MASKS[sector];
    }
}
