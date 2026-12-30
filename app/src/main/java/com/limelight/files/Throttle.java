package com.limelight.files;

final class Throttle {
    private static final long BURST_US = 250_000;

    private long freeAtUs;

    synchronized long delay(int bytes, long bytesPerSecond, long nowMs) {
        if (bytesPerSecond <= 0) {
            freeAtUs = 0;
            return 0;
        }
        long nowUs = nowMs * 1000;
        freeAtUs = Math.max(freeAtUs, nowUs - BURST_US) + bytes * 1_000_000L / bytesPerSecond;
        return Math.max(0, (freeAtUs - nowUs) / 1000);
    }
}
