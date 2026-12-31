package com.limelight.files;

final class SpeedLimit {
    static final long START = 8L << 20;
    static final long LEAST = 1L << 20;
    static final long MOST = 256L << 20;

    private static final long STEP_MS = 2000;
    private static final long REST_MS = 5000;
    private static final long AGAIN_MS = 1500;
    private static final long FORGET_MS = 60000;
    private static final long IDLE_MS = 30000;
    private static final int DELAY_ROOM_MS = 25;

    private long limit = START;
    private long ceiling = Long.MAX_VALUE;
    private long growAt;
    private long troubleAt = Long.MIN_VALUE / 2;
    private long usedAt = Long.MIN_VALUE / 2;
    private int calmDelay = Integer.MAX_VALUE;
    private boolean poor;

    synchronized long get(long now, long speed) {
        if (now - usedAt > IDLE_MS) {
            limit = START;
            ceiling = Long.MAX_VALUE;
            growAt = now + STEP_MS;
        }
        usedAt = now;
        if (poor) {
            trouble(now, speed);
        } else if (now >= growAt) {
            growAt = now + STEP_MS;
            if (now - troubleAt > FORGET_MS) {
                ceiling = Long.MAX_VALUE;
            }
            if (speed >= limit * 7 / 10) {
                limit = Math.min(MOST, limit >= ceiling / 10 * 8 ? limit + limit / 20 : limit + limit / 4);
            }
        }
        return limit;
    }

    synchronized void setPoor(boolean on) {
        poor = on;
    }

    synchronized void trouble(long now, long speed) {
        if (now - usedAt > STEP_MS || now - troubleAt < AGAIN_MS) {
            return;
        }
        ceiling = Math.max(LEAST, Math.min(limit, Math.max(speed, limit / 2)));
        limit = Math.max(LEAST, ceiling / 2);
        troubleAt = now;
        growAt = now + REST_MS;
    }

    synchronized void delay(long now, long speed, int ms) {
        if (ms <= 0) {
            return;
        }
        if (now - usedAt > STEP_MS) {
            calmDelay = calmDelay == Integer.MAX_VALUE ? ms : Math.min(ms, calmDelay + 1);
            return;
        }
        calmDelay = Math.min(calmDelay, ms);
        if (ms > calmDelay * 2 && ms > calmDelay + DELAY_ROOM_MS) {
            trouble(now, speed);
        }
    }
}
