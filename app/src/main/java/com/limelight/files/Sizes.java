package com.limelight.files;

import java.util.Locale;

public final class Sizes {
    private static final String[] UNITS = {"B", "KB", "MB", "GB", "TB", "PB"};

    private Sizes() {
    }

    public static String size(long bytes) {
        double value = Math.max(0, bytes);
        int unit = 0;
        while (value >= 1023.5 && unit < UNITS.length - 1) {
            value /= 1024;
            unit++;
        }
        return String.format(Locale.US, unit == 0 || value >= 99.95 ? "%.0f %s" : "%.1f %s", value, UNITS[unit])
                .replace(".0 ", " ");
    }

    public static String count(int number, String one) {
        return number + " " + one + (number == 1 ? "" : "s");
    }

    public static String timeLeft(long seconds) {
        if (seconds < 60) {
            return Math.max(1, seconds) + " s left";
        }
        if (seconds < 3600) {
            return (seconds + 30) / 60 + " min left";
        }
        return seconds / 3600 + " h " + seconds % 3600 / 60 + " min left";
    }
}
