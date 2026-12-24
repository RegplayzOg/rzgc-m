package com.limelight.nvstream.clipboard;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.limelight.nvstream.input.KeyboardPacket;
import com.limelight.nvstream.input.MouseButtonPacket;

import org.junit.Before;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class PasteGateTest {
    private static final byte DOWN = KeyboardPacket.KEY_DOWN;
    private static final byte UP = KeyboardPacket.KEY_UP;
    private static final byte CTRL = KeyboardPacket.MODIFIER_CTRL;

    private final ManualClock clock = new ManualClock();
    private final List<String> sent = new ArrayList<>();
    private boolean nativeFull;
    private long generation;
    private int hurried;

    private final PasteGate gate = new PasteGate(new PasteGate.Sink() {
        @Override
        public int sendKey(short keyMap, byte direction, byte modifiers, byte flags) {
            return record((direction == DOWN ? "+" : "-") + (char) keyMap);
        }

        @Override
        public int sendText(String text) {
            return record("'" + text + "'");
        }

        @Override
        public int sendMouseButton(byte direction, byte button) {
            return record((direction == MouseButtonPacket.PRESS_EVENT ? "*" : "/") + button);
        }

        private int record(String event) {
            if (nativeFull) {
                return PasteGate.QUEUE_FULL;
            }
            sent.add(event);
            return 0;
        }
    }, clock);

    @Before
    public void attach() {
        gate.attach(new PendingClip() {
            @Override
            public long generation() {
                return generation;
            }

            @Override
            public long holdMs() {
                return 1000;
            }

            @Override
            public void hurry() {
                hurried++;
            }
        });
    }

    private int key(char vk, byte direction, int modifiers) {
        return gate.key((short) vk, direction, (byte) modifiers, (byte) 0, false);
    }

    private void expect(String... events) {
        assertEquals(Arrays.asList(events), sent);
    }

    @Test
    public void aFullNativeQueueNeverLosesKeysOrButtons() {
        key('W', DOWN, 0);
        gate.mouseButton(MouseButtonPacket.PRESS_EVENT, (byte) 1);
        nativeFull = true;
        key('W', UP, 0);
        gate.mouseButton(MouseButtonPacket.RELEASE_EVENT, (byte) 1);
        gate.text("x", false);
        assertEquals(PasteGate.QUEUE_FULL, new PasteGate(fullSink(), clock).key((short) 'A', DOWN, (byte) 0, (byte) 0, true));
        clock.advance(20);
        expect("+W", "*1");
        nativeFull = false;
        clock.advance(20);
        expect("+W", "*1", "-W", "/1", "'x'");
    }

    @Test
    public void aButtonReleaseIsNotHeldBackByAPaste() {
        gate.mouseButton(MouseButtonPacket.PRESS_EVENT, (byte) 1);
        generation = 1;
        key('V', DOWN, CTRL);
        gate.mouseButton(MouseButtonPacket.RELEASE_EVENT, (byte) 1);
        expect("*1", "/1");
        gate.release(1);
        expect("*1", "/1", "+V");
    }

    private static PasteGate.Sink fullSink() {
        return new PasteGate.Sink() {
            @Override
            public int sendKey(short keyMap, byte direction, byte modifiers, byte flags) {
                return PasteGate.QUEUE_FULL;
            }

            @Override
            public int sendText(String text) {
                return PasteGate.QUEUE_FULL;
            }

            @Override
            public int sendMouseButton(byte direction, byte button) {
                return PasteGate.QUEUE_FULL;
            }
        };
    }

    @Test
    public void passesEverythingWithoutAPendingClip() {
        key('V', DOWN, CTRL);
        key('V', UP, CTRL);
        gate.text("x", false);
        expect("+V", "-V", "'x'");
        assertEquals(0, hurried);
    }

    @Test
    public void holdsThePasteAndEverythingAfterItInOrder() {
        generation = 1;
        key('A', DOWN, 0);
        key('V', DOWN, CTRL);
        key('V', UP, CTRL);
        gate.text("hi", false);
        key('B', DOWN, 0);
        expect("+A");
        assertEquals(1, hurried);
        gate.release(1);
        expect("+A", "+V", "-V", "'hi'", "+B");
        assertEquals(clock.now(), gate.lastPasteAt());
    }

    @Test
    public void mergesRepeatsOfAHeldKey() {
        generation = 1;
        key('V', DOWN, CTRL);
        key('V', DOWN, CTRL);
        key('V', DOWN, CTRL);
        key('V', UP, CTRL);
        key('V', DOWN, CTRL);
        gate.release(1);
        expect("+V", "-V", "+V");
    }

    @Test
    public void gatesEachClipOnce() {
        generation = 1;
        key('V', DOWN, CTRL);
        clock.advance(999);
        expect();
        clock.advance(1);
        expect("+V");
        key('V', UP, CTRL);
        key('V', DOWN, CTRL);
        expect("+V", "-V", "+V");
        generation = 2;
        key('V', UP, CTRL);
        key('V', DOWN, CTRL);
        expect("+V", "-V", "+V", "-V");
        gate.release(1);
        expect("+V", "-V", "+V", "-V");
        gate.release(2);
        expect("+V", "-V", "+V", "-V", "+V");
    }

    @Test
    public void recognisesOnlyPasteChords() {
        generation = 1;
        key('V', DOWN, 0);
        key('V', DOWN, CTRL | KeyboardPacket.MODIFIER_ALT);
        key('V', UP, CTRL);
        assertEquals(3, sent.size());
        key((char) 0x2D, DOWN, CTRL);
        assertEquals(4, sent.size());
        key((char) 0x2D, DOWN, KeyboardPacket.MODIFIER_SHIFT);
        assertEquals(4, sent.size());
        assertTrue(PasteGate.isCopy((short) 0x8043, DOWN, CTRL));
        assertTrue(PasteGate.isCopy((short) 0x802D, DOWN, CTRL));
    }

    @Test
    public void flushSendsAtOnceAndTheLateTimerDoesNothing() {
        generation = 1;
        key('V', DOWN, CTRL);
        gate.flush();
        expect("+V");
        generation = 2;
        key('V', UP, CTRL);
        clock.advance(500);
        key('V', DOWN, CTRL);
        clock.advance(600);
        expect("+V", "-V");
        clock.advance(400);
        expect("+V", "-V", "+V");
    }

    @Test
    public void fullQueueFlushesForKeysAndPushesBackForRetryingSenders() {
        generation = 1;
        key('V', DOWN, CTRL);
        for (int i = 1; i < PasteGate.MAX_QUEUED - 1; i++) {
            assertEquals(0, gate.text("t" + i, true));
        }
        assertEquals(0, gate.text("last", true));
        assertEquals(PasteGate.QUEUE_FULL, gate.text("again", true));
        expect();
        gate.text("key", false);
        assertEquals(PasteGate.MAX_QUEUED + 1, sent.size());
        assertEquals(0, gate.text("again", true));
        assertEquals("'again'", sent.get(sent.size() - 1));
    }

    @Test
    public void aFullNativeQueueDelaysButKeepsOrder() {
        generation = 1;
        key('V', DOWN, CTRL);
        gate.text("a", false);
        nativeFull = true;
        gate.release(1);
        gate.text("b", true);
        clock.advance(20);
        expect();
        nativeFull = false;
        clock.advance(2);
        expect("+V", "'a'", "'b'");
        gate.text("c", false);
        expect("+V", "'a'", "'b'", "'c'");
    }

    @Test
    public void explicitPasteIsNotHeldBehindANewerClip() {
        generation = 1;
        gate.allowNextPaste();
        key('V', DOWN, CTRL);
        expect("+V");
        key('V', UP, CTRL);
        key('V', DOWN, CTRL);
        expect("+V", "-V");
    }

    @Test
    public void closeFlushesThenPassesNothing() {
        generation = 1;
        key('V', DOWN, CTRL);
        key('V', UP, CTRL);
        gate.close();
        expect("+V", "-V");
        key('A', DOWN, 0);
        gate.text("x", true);
        gate.release(5);
        gate.flush();
        clock.advance(5000);
        expect("+V", "-V");
    }
}
