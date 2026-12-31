package com.limelight.files;

final class LaneTuner {
    private static final long SETTLE_MS = 500;
    private static final long WINDOW_MS = 1200;
    private static final long AGAIN_MS = 20000;
    private static final double BETTER = 1.12;

    private final int most;
    private int lanes;
    private long since = -1;
    private long movedThen;
    private boolean measuring;
    private boolean trying;
    private double best;
    private long lastTry = Long.MIN_VALUE / 2;

    LaneTuner(int start, int most) {
        lanes = start;
        this.most = most;
    }

    int lanes() {
        return lanes;
    }

    int next(long now, long moved) {
        if (since < 0) {
            since = now;
        }
        if (!measuring) {
            if (now - since >= SETTLE_MS) {
                measuring = true;
                since = now;
                movedThen = moved;
            }
            return lanes;
        }
        if (now - since < WINDOW_MS) {
            return lanes;
        }
        double speed = (moved - movedThen) / (double) (now - since);
        if (trying && speed < best * BETTER) {
            trying = false;
            change(lanes - 1, now);
        } else if (lanes < most && (trying || now - lastTry >= AGAIN_MS)) {
            trying = true;
            best = speed;
            lastTry = now;
            change(lanes + 1, now);
        } else {
            trying = false;
            since = now;
            movedThen = moved;
        }
        return lanes;
    }

    private void change(int wanted, long now) {
        lanes = wanted;
        measuring = false;
        since = now;
    }
}
