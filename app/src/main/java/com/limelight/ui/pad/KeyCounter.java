package com.limelight.ui.pad;

final class KeyCounter {
    interface Sink {
        void onKeyChanged(int code, boolean down);
    }

    private final int[] counts;
    private final Sink sink;

    KeyCounter(int size, Sink sink) {
        this.counts = new int[size];
        this.sink = sink;
    }

    void press(int code) {
        if (counts[code]++ == 0) {
            sink.onKeyChanged(code, true);
        }
    }

    void release(int code) {
        if (counts[code] == 0) {
            return;
        }
        if (--counts[code] == 0) {
            sink.onKeyChanged(code, false);
        }
    }

    void releaseAll() {
        for (int i = 0; i < counts.length; i++) {
            if (counts[i] > 0) {
                counts[i] = 0;
                sink.onKeyChanged(i, false);
            }
        }
    }

    boolean isDown(int code) {
        return counts[code] > 0;
    }
}
