package com.limelight.nvstream.clipboard;

public interface Clock {
    long now();

    Runnable schedule(Runnable task, long delayMs);

    void shutdown();
}
