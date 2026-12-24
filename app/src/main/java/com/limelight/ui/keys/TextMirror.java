package com.limelight.ui.keys;

final class TextMirror {
    interface Sink {
        void erase(int count, boolean pureDelete);

        void type(String text);

        void forwardDelete(int count);
    }

    static final int MAX_LENGTH = 2000;

    private final Sink sink;
    private final StringBuilder text = new StringBuilder();
    private int composingStart = -1;
    private int composingEnd = -1;

    TextMirror(Sink sink) {
        this.sink = sink;
    }

    String text() {
        return text.toString();
    }

    int length() {
        return text.length();
    }

    int composingStart() {
        return composingStart;
    }

    int composingEnd() {
        return composingEnd;
    }

    boolean isEmpty() {
        return text.length() == 0;
    }

    void reset() {
        text.setLength(0);
        finishComposing();
    }

    void finishComposing() {
        composingStart = composingEnd = -1;
    }

    void setComposingRegion(int start, int end) {
        int a = Math.max(0, Math.min(Math.min(start, end), text.length()));
        int b = Math.max(0, Math.min(Math.max(start, end), text.length()));
        if (a == b) {
            finishComposing();
        } else {
            composingStart = a;
            composingEnd = b;
        }
    }

    void setComposingText(String value) {
        boolean composing = composingStart >= 0;
        int start = composing ? composingStart : text.length();
        replaceRange(start, composing ? composingEnd : text.length(), value);
        if (value.isEmpty()) {
            finishComposing();
        } else {
            composingStart = start;
            composingEnd = start + value.length();
        }
        settle();
    }

    void commit(String value) {
        boolean composing = composingStart >= 0;
        int start = composing ? composingStart : text.length();
        int end = composing ? composingEnd : text.length();
        finishComposing();
        replaceRange(start, end, value);
        settle();
    }

    void replace(int start, int end, String value) {
        int a = Math.max(0, Math.min(Math.min(start, end), text.length()));
        int b = Math.max(0, Math.min(Math.max(start, end), text.length()));
        finishComposing();
        replaceRange(a, b, value);
        settle();
    }

    void append(String value) {
        finishComposing();
        text.append(value);
        settle();
    }

    void removeLast() {
        if (text.length() > 0) {
            int cut = text.length() - Character.charCount(text.codePointBefore(text.length()));
            text.setLength(cut);
            clampComposing();
        }
    }

    void deleteSurrounding(int before, int after) {
        delete(Math.max(0, before), after);
    }

    void deleteSurroundingCodePoints(int before, int after) {
        int anchor = anchor();
        int index = anchor;
        int counted = 0;
        while (counted < before && index > 0) {
            index -= Character.charCount(text.codePointBefore(index));
            counted++;
        }
        delete(anchor - index + Math.min(MAX_LENGTH, Math.max(0, before - counted)), after);
    }

    private int anchor() {
        return composingStart >= 0 && composingEnd == text.length() ? composingStart : text.length();
    }

    private void delete(int before, int after) {
        if (before > 0) {
            int anchor = anchor();
            before = Math.min(before, Math.max(anchor, MAX_LENGTH));
            int start = Math.max(0, anchor - before);
            if (splitsPair(text, start)) {
                start--;
            }
            int unknown = Math.max(0, before - anchor);
            int removed = anchor - start;
            String next = text.substring(0, start) + text.substring(anchor);
            if (composingStart >= anchor) {
                composingStart -= removed;
                composingEnd -= removed;
            } else if (composingStart >= 0) {
                composingStart = Math.min(composingStart, start);
                composingEnd = Math.min(composingEnd, start);
            }
            if (unknown > 0) {
                sink.erase(text.codePointCount(0, text.length()) + unknown, next.isEmpty());
                if (!next.isEmpty()) {
                    sink.type(next);
                }
                text.setLength(0);
                text.append(next);
            } else {
                apply(next);
            }
            if (composingStart == composingEnd) {
                finishComposing();
            }
        }
        if (after > 0) {
            sink.forwardDelete(Math.min(after, MAX_LENGTH));
        }
    }

    private static boolean splitsPair(CharSequence s, int index) {
        return index > 0 && index < s.length()
                && Character.isHighSurrogate(s.charAt(index - 1))
                && Character.isLowSurrogate(s.charAt(index));
    }

    private void replaceRange(int start, int end, String value) {
        apply(text.substring(0, start) + value + text.substring(end));
    }

    private void apply(String next) {
        int common = 0;
        int max = Math.min(text.length(), next.length());
        while (common < max && text.charAt(common) == next.charAt(common)) {
            common++;
        }
        if (splitsPair(text, common) || splitsPair(next, common)) {
            common--;
        }
        int removed = text.codePointCount(common, text.length());
        String added = next.substring(common);
        if (removed > 0) {
            sink.erase(removed, added.isEmpty());
        }
        if (!added.isEmpty()) {
            sink.type(added);
        }
        text.setLength(0);
        text.append(next);
    }

    private void settle() {
        int cut = Math.max(text.lastIndexOf("\n"), text.lastIndexOf("\t")) + 1;
        if (cut == 0 && text.length() > MAX_LENGTH) {
            cut = text.length() - MAX_LENGTH / 2;
            if (splitsPair(text, cut)) {
                cut++;
            }
        }
        if (cut > 0) {
            text.delete(0, cut);
            if (composingStart >= cut) {
                composingStart -= cut;
                composingEnd -= cut;
            } else {
                finishComposing();
            }
        }
        clampComposing();
    }

    private void clampComposing() {
        if (composingStart >= 0) {
            composingEnd = Math.min(composingEnd, text.length());
            if (composingStart >= composingEnd) {
                finishComposing();
            }
        }
    }
}
