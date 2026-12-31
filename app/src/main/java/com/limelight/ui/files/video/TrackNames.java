package com.limelight.ui.files.video;

import java.util.Locale;

public final class TrackNames {
    private TrackNames() {
    }

    public static String of(String language, String label, int channels, int number, String what) {
        String name = language == null || language.isEmpty() || language.equals("und") ? "" : display(language);
        String extra = label == null ? "" : label.trim();
        if (extra.toLowerCase(Locale.ROOT).contains(name.toLowerCase(Locale.ROOT)) && !extra.isEmpty()) {
            name = extra;
        } else if (!extra.isEmpty()) {
            name += " (" + extra + ")";
        }
        if (name.isEmpty()) {
            name = what + " " + number;
        }
        return channels >= 6 ? name + "  ·  Surround" : name;
    }

    private static String display(String language) {
        String name = Locale.forLanguageTag(language).getDisplayLanguage(Locale.ENGLISH);
        return name.isEmpty() ? language : name;
    }
}
