package com.limelight.ui.keys;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.limelight.nvstream.input.KeyboardPacket;

import org.junit.After;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

public class KeySenderTest {
    private final Fakes.Host host = new Fakes.Host();
    private final Fakes.Scheduler scheduler = new Fakes.Scheduler();
    private final KeySender sender = new KeySender(host, scheduler);

    @After
    public void stop() {
        sender.shutdown(1000);
    }

    private List<String> sent() {
        assertTrue(sender.awaitIdle(20000));
        return new ArrayList<>(host.sent);
    }

    private static List<String> list(String... items) {
        return Arrays.asList(items);
    }

    @Test
    public void mixedTextGoesAsOneEventPerRun() {
        sender.typeText("h\u00e9llo \uD83D\uDE00 w\u00f6rld\r\nx\ty");
        assertEquals(list("'h\u00e9llo \uD83D\uDE00 w\u00f6rld'", "+d/0", "-d/0", "'x'", "+9/0", "-9/0", "'y'"), sent());
    }

    @Test
    public void singleCharactersUseKeysUnlessSetToText() {
        sender.typeText("a");
        sender.setUnicodeChars(true);
        sender.typeText("a");
        sender.typeText("\n");
        assertEquals(list("+41/0", "-41/0", "'a'", "+d/0", "-d/0"), sent());
    }

    @Test
    public void shiftEnterSettingLeavesLoneNewlineAsEnter() {
        sender.setShiftEnterNewline(true);
        sender.typeText("\n");
        sender.typeText("ab\n");
        assertEquals(list("+d/0", "-d/0", "'ab'", "+a0/1", "+d/1", "-d/1", "-a0/0"), sent());
    }

    @Test
    public void longPasteSurvivesFullQueue() {
        sender.modifierLongPress(KeyboardPacket.MODIFIER_SHIFT);
        host.rejectEvery = 3;
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < 300; i++) {
            text.append((char) ('a' + i % 26));
        }
        sender.paste(text);
        sender.tap(KeyCodes.ENTER, 0);
        List<String> out = sent();
        List<String> expected = new ArrayList<>();
        expected.add("+a0/1");
        for (int i = 0; i < 300; i++) {
            String vk = Integer.toHexString(0x41 + i % 26);
            expected.add("+" + vk + "/1");
            expected.add("-" + vk + "/1");
        }
        expected.add("+d/1");
        expected.add("-d/1");
        assertEquals(expected, out);
        assertTrue(host.rejected > 500);
    }

    @Test
    public void shutdownWithStuckPasteStillSendsReleases() throws Exception {
        sender.holdToggle(KeyCodes.SPACE);
        sent();
        host.full = true;
        sender.typeText("hello");
        sender.releaseAll();
        final Thread opener = new Thread() {
            @Override
            public void run() {
                try {
                    Thread.sleep(300);
                } catch (InterruptedException e) {
                    return;
                }
                host.full = false;
            }
        };
        opener.start();
        sender.shutdown(200);
        opener.join();
        List<String> out = new ArrayList<>(host.sent);
        assertEquals("+20/0", out.get(0));
        assertEquals("-20/0", out.get(out.size() - 1));
        for (String event : out.subList(1, out.size())) {
            assertTrue(event, event.startsWith("-"));
        }
    }

    @Test
    public void heldKeyIsReleasedBeforeTypingIt() {
        sender.holdToggle(KeyCodes.SPACE);
        sender.typeText("a b");
        assertFalse(sender.isHeld(KeyCodes.SPACE));
        assertEquals(list("+20/0", "+41/0", "-41/0", "-20/0", "+20/0", "-20/0", "'b'"), sent());
    }

    @Test
    public void textConsumesArmedModifier() {
        sender.modifierTap(KeyboardPacket.MODIFIER_CTRL);
        sender.typeText("\u00e9");
        assertEquals(0, sender.modifierState(KeyboardPacket.MODIFIER_CTRL));
        sender.typeText("w");
        assertEquals(list("'\u00e9'", "+57/0", "-57/0"), sent());
    }

    @Test
    public void armedModifierAppliesOnlyToTheFirstCharacterOfALongText() {
        sender.modifierTap(KeyboardPacket.MODIFIER_SHIFT);
        sender.typeText("hello w\u00f6rld\nx");
        assertEquals(0, sender.modifierState(KeyboardPacket.MODIFIER_SHIFT));
        assertEquals(list("+a0/1", "+48/1", "-48/1", "-a0/0", "'ello w\u00f6rld'", "+d/0", "-d/0", "'x'"), sent());
    }

    @Test
    public void fullQueueKeepsMixedInputCompleteAndInOrder() {
        host.rejectEvery = 4;
        List<String> expected = new ArrayList<>();
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < 200; i++) {
            text.append("line \uD83D\uDE00 ").append(i).append('\n');
            expected.add("'line \uD83D\uDE00 " + i + "'");
            expected.add("+d/0");
            expected.add("-d/0");
        }
        sender.paste(text);
        sender.typeText("a");
        sender.combo(KeyCodes.parseCombo("ctrl+c"));
        sender.holdToggle(KeyCodes.SPACE);
        sender.erase(2, true);
        sender.releaseAll();
        expected.addAll(list("+41/0", "-41/0", "+a2/2", "+43/2", "-43/2", "-a2/2",
                "+20/0", "+8/0", "-8/0", "+8/0", "-8/0", "-20/0"));
        assertEquals(expected, sent());
        assertTrue(host.rejected > 1000);
    }

    @Test
    public void comboKeepsLockedModifierDown() {
        sender.modifierLongPress(KeyboardPacket.MODIFIER_CTRL);
        sender.combo(KeyCodes.parseCombo("ctrl+c"));
        sender.tap(KeyCodes.ENTER, 0);
        assertEquals(list("+a2/2", "+43/2", "-43/2", "+d/2", "-d/2"), sent());
        sender.releaseAll();
        assertEquals("-a2/0", sent().get(5));
    }

    @Test
    public void comboHoldsArmedModifierUntilLastStep() {
        sender.modifierTap(KeyboardPacket.MODIFIER_SHIFT);
        sender.combo(KeyCodes.parseCombo("ctrl+c"));
        sender.tap(KeyCodes.ENTER, 0);
        assertEquals(list("+a0/1", "+a2/3", "+43/3", "-43/3", "-a2/3", "-a0/0", "+d/0", "-d/0"), sent());
    }

    @Test
    public void comboDoesNotReleaseHeldKey() {
        sender.holdToggle(0x72);
        sender.combo(KeyCodes.parseCombo("f3+b"));
        assertTrue(sender.isHeld(0x72));
        assertEquals(list("+72/0", "+42/0", "-42/0"), sent());
    }

    @Test
    public void repeatDoesNotReleaseModifierLockedMeanwhile() {
        sender.modifierTap(KeyboardPacket.MODIFIER_SHIFT);
        sender.repeatBegin(KeyCodes.LEFT);
        sender.modifierLongPress(KeyboardPacket.MODIFIER_SHIFT);
        sender.repeatEnd();
        assertEquals(list("+a0/1", "+25/1", "-25/1"), sent());
        assertTrue(scheduler.tasks.isEmpty());
    }

    @Test
    public void composingEditDoesNotSpendArmedModifierOnBackspace() {
        sender.modifierTap(KeyboardPacket.MODIFIER_CTRL);
        sender.erase(1, false);
        assertEquals(1, sender.modifierState(KeyboardPacket.MODIFIER_CTRL));
        sender.erase(1, true);
        assertEquals(list("+8/0", "-8/0", "+a2/2", "+8/2", "-8/2", "-a2/0"), sent());
    }

    @Test
    public void clipboardPasterSendsCtrlVOrFallsBackToTyping() {
        final boolean[] stored = {true};
        final List<String> clipboard = new ArrayList<>();
        sender.setClipboardPaster(new KeySender.ClipboardPaster() {
            @Override
            public boolean setHostClipboard(String text) {
                clipboard.add(text);
                return stored[0];
            }

            @Override
            public void cancel() {
            }
        });
        sender.paste("a1\r\nb2");
        sender.tap(KeyCodes.ENTER, 0);
        assertEquals(list("+a2/2", "+56/2", "-56/2", "-a2/0", "+d/0", "-d/0"), sent());
        host.sent.clear();
        stored[0] = false;
        sender.paste("a1\nb2");
        assertEquals(list("'a1'", "+d/0", "-d/0", "'b2'"), sent());
        assertEquals(list("a1\nb2", "a1\nb2"), clipboard);
    }

    @Test
    public void pasteButtonUsesTheClipboardForOneLineAndTypingDoesNot() {
        final List<String> clipboard = new ArrayList<>();
        sender.setClipboardPaster(new KeySender.ClipboardPaster() {
            @Override
            public boolean setHostClipboard(String text) {
                clipboard.add(text);
                return true;
            }

            @Override
            public void cancel() {
            }
        });
        sender.pasteClip("one line");
        sender.paste("typed line");
        assertEquals(list("+a2/2", "+56/2", "-56/2", "-a2/0", "'typed line'"), sent());
        host.sent.clear();
        sender.holdToggle(KeyCodes.SPACE);
        sender.pasteClip("xy");
        sent();
        assertEquals(list("one line"), clipboard);
    }

    @Test
    public void shutdownCancelsAWaitingPasteAndSendsNothingFromIt() throws Exception {
        final CountDownLatch waiting = new CountDownLatch(1);
        final CountDownLatch cancelled = new CountDownLatch(1);
        sender.setClipboardPaster(new KeySender.ClipboardPaster() {
            @Override
            public boolean setHostClipboard(String text) {
                waiting.countDown();
                try {
                    return !cancelled.await(20, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    return false;
                }
            }

            @Override
            public void cancel() {
                cancelled.countDown();
            }
        });
        sender.holdToggle(KeyCodes.ESC);
        sent();
        sender.releaseAll();
        sender.pasteClip("hello");
        assertTrue(waiting.await(5, TimeUnit.SECONDS));
        sender.holdToggle(KeyCodes.SPACE);
        sender.releaseAll();
        long before = System.nanoTime();
        sender.shutdown(200);
        assertTrue((System.nanoTime() - before) / 1000000 < 1000);
        assertEquals(list("+1b/0", "-1b/0", "-20/0"), host.sent);
    }
}
