package com.limelight.ui.keys;

final class HoldGesture implements KeyButton.Gesture, Runnable {
    interface Target {
        boolean chordDown();

        void chordUp();

        void tap();

        void longPress();
    }

    private static final int IDLE = 0;
    private static final int PENDING = 1;
    private static final int CHORD = 2;

    private final KeySender.Scheduler scheduler;
    private final long longPressMs;
    private final Target target;
    private int state = IDLE;

    HoldGesture(KeySender.Scheduler scheduler, long longPressMs, Target target) {
        this.scheduler = scheduler;
        this.longPressMs = longPressMs;
        this.target = target;
    }

    @Override
    public void down(float x, float y) {
        cancel();
        if (target.chordDown()) {
            state = CHORD;
        } else {
            state = PENDING;
            scheduler.schedule(this, longPressMs);
        }
    }

    @Override
    public void move(float x, float y, boolean inside) {
        if (!inside && state == PENDING) {
            cancel();
        }
    }

    @Override
    public void up() {
        if (state == PENDING) {
            cancel();
            target.tap();
        } else {
            cancel();
        }
    }

    @Override
    public void cancel() {
        int previous = state;
        state = IDLE;
        if (previous == PENDING) {
            scheduler.cancel(this);
        } else if (previous == CHORD) {
            target.chordUp();
        }
    }

    @Override
    public void run() {
        if (state == PENDING) {
            state = IDLE;
            target.longPress();
        }
    }
}
