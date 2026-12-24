package com.limelight.nvstream.clipboard;

public interface PendingClip {
    long generation();

    long holdMs();

    void hurry();
}
