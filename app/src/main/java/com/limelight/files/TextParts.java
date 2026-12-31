package com.limelight.files;

import java.util.ArrayList;
import java.util.List;

public final class TextParts {
    public static final class Match {
        public final int part;
        public final int start;

        Match(int part, int start) {
            this.part = part;
            this.start = start;
        }
    }

    private static final int SIZE = 2400;
    private static final int LONGEST = 6000;

    private final List<String> parts = new ArrayList<>();

    public void add(String text) {
        String clean = text.replace("\r\n", "\n").replace('\r', '\n');
        int at = 0;
        while (at < clean.length()) {
            int end = Math.min(clean.length(), at + SIZE);
            if (end < clean.length()) {
                int line = clean.indexOf('\n', end);
                end = line >= 0 && line - at <= LONGEST ? line + 1 : cut(clean, at);
            }
            String part = clean.substring(at, end);
            parts.add(part.endsWith("\n") ? part.substring(0, part.length() - 1) : part);
            at = end;
        }
    }

    private static int cut(String text, int from) {
        int end = Math.min(text.length(), from + LONGEST);
        if (end == text.length()) {
            return end;
        }
        int line = text.lastIndexOf('\n', end - 1);
        if (line > from) {
            return line + 1;
        }
        int space = text.lastIndexOf(' ', end - 1);
        end = space > from ? space + 1 : end;
        return Character.isLowSurrogate(text.charAt(end)) ? end - 1 : end;
    }

    public int count() {
        return parts.size();
    }

    public String get(int number) {
        return parts.get(number);
    }

    public static int find(String text, String wanted, int from) {
        for (int i = from; i + wanted.length() <= text.length(); i++) {
            if (text.regionMatches(true, i, wanted, 0, wanted.length())) {
                return i;
            }
        }
        return -1;
    }

    public List<Match> matches(String wanted, int most) {
        List<Match> out = new ArrayList<>();
        if (wanted.isEmpty()) {
            return out;
        }
        for (int i = 0; i < parts.size(); i++) {
            int at = -1;
            while ((at = find(parts.get(i), wanted, at < 0 ? 0 : at + wanted.length())) >= 0) {
                out.add(new Match(i, at));
                if (out.size() >= most) {
                    return out;
                }
            }
        }
        return out;
    }
}
