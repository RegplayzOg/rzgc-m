package com.limelight.nvstream;

import com.limelight.nvstream.jni.MoonBridge;

public final class DropRules {
    public static final long RETRY_MS = 60000;
    public static final long STEADY_MS = 10000;
    public static final long STALL_MS = 1500;
    private static final int MAX_QUICK_DROPS = 4;

    private DropRules() {
    }

    public static boolean isDrop(int errorCode, boolean retrying) {
        switch (errorCode) {
            case MoonBridge.ML_ERROR_GRACEFUL_TERMINATION:
            case MoonBridge.ML_ERROR_NO_VIDEO_FRAME:
            case MoonBridge.ML_ERROR_UNEXPECTED_EARLY_TERMINATION:
            case MoonBridge.ML_ERROR_PROTECTED_CONTENT:
            case MoonBridge.ML_ERROR_FRAME_CONVERSION:
                return false;
            case MoonBridge.ML_ERROR_NO_VIDEO_TRAFFIC:
                return retrying;
            default:
                return true;
        }
    }

    public static int countQuickDrops(int before, long streamedMs) {
        return streamedMs >= STEADY_MS ? 0 : before + 1;
    }

    public static boolean isHopeless(int quickDrops) {
        return quickDrops > MAX_QUICK_DROPS;
    }
}
