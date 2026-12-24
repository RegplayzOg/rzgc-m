package com.limelight.ui.keys;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class TextMirrorTest {
    private final StringBuilder host = new StringBuilder();
    private final StringBuilder log = new StringBuilder();

    private final TextMirror mirror = new TextMirror(new TextMirror.Sink() {
        @Override
        public void erase(int count, boolean pureDelete) {
            log.append("<").append(count);
            for (int i = 0; i < count && host.length() > 0; i++) {
                host.setLength(host.length() - Character.charCount(host.codePointBefore(host.length())));
            }
        }

        @Override
        public void type(String text) {
            log.append("[").append(text).append("]");
            host.append(text);
        }

        @Override
        public void forwardDelete(int count) {
            log.append(">").append(count);
        }
    });

    @Test
    public void composingOnlySendsTheDifference() {
        mirror.setComposingText("h");
        mirror.setComposingText("he");
        mirror.setComposingText("hex");
        mirror.setComposingText("hey");
        mirror.commit("hey ");
        assertEquals("[h][e][x]<1[y][ ]", log.toString());
        assertEquals("hey ", host.toString());
    }

    @Test
    public void recomposingACommittedWordDoesNotTypeItTwice() {
        mirror.commit("hello");
        mirror.setComposingRegion(0, 5);
        mirror.setComposingText("hellos");
        mirror.finishComposing();
        assertEquals("hellos", host.toString());
    }

    @Test
    public void emojiAreNeverSplit() {
        mirror.setComposingText("a\uD83D\uDE00");
        mirror.setComposingText("a\uD83D\uDE01");
        assertEquals("a\uD83D\uDE01", host.toString());
        assertEquals("[a\uD83D\uDE00]<1[\uD83D\uDE01]", log.toString());
    }

    @Test
    public void deleteCountsUtf16UnitsAsCodePoints() {
        mirror.commit("ab\uD83D\uDE00");
        log.setLength(0);
        mirror.deleteSurrounding(2, 0);
        assertEquals("<1", log.toString());
        assertEquals("ab", mirror.text());
        mirror.commit("\uD83D\uDE00");
        log.setLength(0);
        mirror.deleteSurrounding(1, 0);
        assertEquals("<1", log.toString());
        assertEquals("ab", host.toString());
    }

    @Test
    public void deleteInCodePointsHasItsOwnCount() {
        mirror.commit("a\uD83D\uDE00\uD83D\uDE00");
        log.setLength(0);
        mirror.deleteSurroundingCodePoints(2, 1);
        assertEquals("<2>1", log.toString());
        assertEquals("a", mirror.text());
    }

    @Test
    public void deleteLeavesComposingTextAlone() {
        mirror.commit("one ");
        mirror.setComposingText("two");
        mirror.deleteSurrounding(1, 0);
        assertEquals("onetwo", host.toString());
        assertEquals(3, mirror.composingStart());
        assertEquals(6, mirror.composingEnd());
    }

    @Test
    public void deletingBeyondKnownTextSendsPlainBackspaces() {
        mirror.deleteSurrounding(3, 0);
        assertEquals("<3", log.toString());
        mirror.commit("ab");
        log.setLength(0);
        mirror.deleteSurrounding(4, 0);
        assertEquals("<4", log.toString());
        assertEquals("", mirror.text());
    }

    @Test
    public void newlineStartsAFreshMirror() {
        mirror.commit("one\ntwo");
        assertEquals("two", mirror.text());
        mirror.commit("\n");
        assertEquals("", mirror.text());
        assertEquals("one\ntwo\n", host.toString());
    }

    @Test
    public void hugeDeleteCountsAreLimited() {
        mirror.commit("abc");
        mirror.deleteSurrounding(Integer.MAX_VALUE, Integer.MAX_VALUE);
        assertEquals("", host.toString());
        assertEquals("[abc]<2000>2000", log.toString());
    }
}
