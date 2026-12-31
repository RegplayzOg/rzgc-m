package com.limelight.files;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class Subtitles {
    private static final String KINDS = " srt vtt ass ssa ";
    private static final String[] COMMON = {"en", "es", "fr", "de", "it", "pt", "nl", "ru", "uk", "pl", "tr", "ar", "he",
            "hi", "ta", "bn", "ms", "id", "th", "vi", "zh", "ja", "ko", "sv", "no", "da", "fi", "el", "cs", "hu", "ro"};

    public static final class Found {
        public final FileItem item;
        public final String label;
        public final String language;

        Found(FileItem item, String label, String language) {
            this.item = item;
            this.label = label;
            this.language = language;
        }
    }

    private Subtitles() {
    }

    public static boolean isSubtitle(String name) {
        String extension = RemotePath.extension(name);
        return !extension.isEmpty() && KINDS.contains(" " + extension + " ");
    }

    public static List<Found> match(String video, List<FileItem> folder) {
        String wanted = RemotePath.stem(video).toLowerCase(Locale.ROOT);
        List<Found> out = new ArrayList<>();
        for (FileItem item : folder) {
            if (item.isFolder || !isSubtitle(item.name)) {
                continue;
            }
            String stem = RemotePath.stem(item.name);
            String low = stem.toLowerCase(Locale.ROOT);
            if (low.equals(wanted)) {
                out.add(0, new Found(item, "Subtitles", null));
            } else if (low.startsWith(wanted) && ".-_ ([".indexOf(low.charAt(wanted.length())) >= 0) {
                out.add(describe(item, stem.substring(wanted.length())));
            }
        }
        return out;
    }

    private static Found describe(FileItem item, String rest) {
        String language = null;
        StringBuilder words = new StringBuilder();
        for (String word : rest.split("[.\\-_ ()\\[\\]]+")) {
            String code = language == null ? language(word) : null;
            if (code != null) {
                language = code;
                words.insert(0, new Locale(code).getDisplayLanguage(Locale.ENGLISH) + (words.length() == 0 ? "" : " "));
            } else if (!word.isEmpty()) {
                words.append(words.length() == 0 ? "" : " ").append(word);
            }
        }
        return new Found(item, words.length() == 0 ? "Subtitles" : words.toString(), language);
    }

    static String language(String word) {
        String low = word.toLowerCase(Locale.ROOT);
        for (String code : COMMON) {
            Locale locale = new Locale(code);
            if (low.equals(code) || low.equals(locale.getISO3Language())
                    || low.equals(locale.getDisplayLanguage(Locale.ENGLISH).toLowerCase(Locale.ROOT))) {
                return code;
            }
        }
        return null;
    }
}
