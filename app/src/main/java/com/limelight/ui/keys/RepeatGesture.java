package com.limelight.ui.keys;

final class RepeatGesture implements Runnable {
    interface Target {
        void begin();

        void end();

        void tap();
    }

    private static final int IDLE = 0;
    private static final int PENDING = 1;
    private static final int REPEATING = 2;

    private final KeySender.Scheduler scheduler;
    private final Target target;
    private final float slop;
    private final long delayMs;
    private int state = IDLE;
    private float downX;
    private float downY;

    RepeatGesture(KeySender.Scheduler scheduler, Target target, float slop, long delayMs) {
        this.scheduler = scheduler;
        this.target = target;
        this.slop = slop;
        this.delayMs = delayMs;
    }

    void down(float x, float y) {
        cancel();
        downX = x;
        downY = y;
        state = PENDING;
        scheduler.schedule(this, delayMs);
    }

    void move(float x, float y) {
        if (state == PENDING && Math.hypot(x - downX, y - downY) > slop) {
            cancel();
        }
    }

    void up() {
        if (state == PENDING) {
            scheduler.cancel(this);
            state = IDLE;
            target.tap();
        } else {
            cancel();
        }
    }

    void cancel() {
        int previous = state;
        state = IDLE;
        if (previous == PENDING) {
            scheduler.cancel(this);
        } else if (previous == REPEATING) {
            target.end();
        }
    }

    @Override
    public void run() {
        if (state == PENDING) {
            state = REPEATING;
            target.begin();
        }
    }
}
