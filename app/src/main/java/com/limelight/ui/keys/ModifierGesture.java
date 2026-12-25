package com.limelight.ui.keys;

final class ModifierGesture implements KeyButton.Gesture, Runnable {
    private final KeySender sender;
    private final KeySender.Scheduler scheduler;
    private final ModifierUse use;
    private final Runnable beforeChange;
    private final int bit;
    private final long longPressMs;
    private boolean down;
    private boolean chord;
    private boolean longDone;
    private int before;
    private int mark;

    ModifierGesture(KeySender sender, KeySender.Scheduler scheduler, ModifierUse use, int bit,
                    long longPressMs, Runnable beforeChange) {
        this.sender = sender;
        this.scheduler = scheduler;
        this.use = use;
        this.bit = bit;
        this.longPressMs = longPressMs;
        this.beforeChange = beforeChange;
    }

    @Override
    public void down(float x, float y) {
        cancel();
        beforeChange.run();
        before = sender.modifierState(bit);
        mark = use.count(bit);
        chord = false;
        longDone = false;
        if (before == 0) {
            sender.modifierTap(bit);
        }
        down = true;
        scheduler.schedule(this, longPressMs);
    }

    @Override
    public void run() {
        if (down && !chord && !longDone) {
            longDone = true;
            sender.modifierLongPress(bit);
        }
    }

    boolean engage() {
        if (!down) {
            return false;
        }
        chord = true;
        if (sender.modifierState(bit) != 2) {
            sender.modifierLongPress(bit);
        }
        return true;
    }

    void stateChanged() {
        if (down && !longDone && sender.modifierState(bit) == 0) {
            chord = true;
            sender.modifierTap(bit);
        }
    }

    @Override
    public void move(float x, float y, boolean inside) {
    }

    private boolean usedWhileDown() {
        return chord || use.count(bit) != mark;
    }

    private void switchOff() {
        if (sender.modifierState(bit) != 0) {
            sender.modifierTap(bit);
        }
    }

    @Override
    public void up() {
        if (!down) {
            return;
        }
        down = false;
        scheduler.cancel(this);
        if (usedWhileDown() || (!longDone && before != 0)) {
            switchOff();
        }
    }

    @Override
    public void cancel() {
        if (!down) {
            return;
        }
        down = false;
        scheduler.cancel(this);
        if (usedWhileDown() || (!longDone && before == 0)) {
            switchOff();
        }
    }
}
