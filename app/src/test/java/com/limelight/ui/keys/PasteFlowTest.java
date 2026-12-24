package com.limelight.ui.keys;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.limelight.nvstream.clipboard.ClipboardSync;
import com.limelight.nvstream.clipboard.PasteGate;
import com.limelight.nvstream.clipboard.WorkerClock;
import com.limelight.nvstream.input.KeyboardPacket;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

public class PasteFlowTest {
    private final Fakes.Host wire = new Fakes.Host();
    private final WorkerClock gateClock = new WorkerClock("test-gate");
    private final PasteGate gate = new PasteGate(new PasteGate.Sink() {
        @Override
        public int sendMouseButton(byte direction, byte button) {
            return 0;
        }

        @Override
        public int sendKey(short keyMap, byte direction, byte modifiers, byte flags) {
            int result = wire.sendKey(keyMap, direction, modifiers);
            if (result == 0 && direction == KeyboardPacket.KEY_DOWN && (keyMap & 0xFF) == 0x56) {
                pasted.add(pcClipboard);
            }
            return result;
        }

        @Override
        public int sendText(String text) {
            return wire.sendText(text);
        }
    }, gateClock);
    private final KeySender sender = new KeySender(new KeySender.Host() {
        @Override
        public boolean isReady() {
            return true;
        }

        @Override
        public int sendKey(short keyMap, byte direction, byte modifiers) {
            return gate.key(keyMap, direction, modifiers, (byte) 0, true);
        }

        @Override
        public int sendText(String text) {
            return gate.text(text, true);
        }
    }, new Fakes.Scheduler());
    private final List<String> pasted = new ArrayList<>();
    private volatile String pcClipboard = "old";
    private volatile long uploadMs;
    private volatile int postStatus = 200;
    private volatile CountDownLatch stuck;
    private volatile int posts;

    private final ClipboardSync sync = new ClipboardSync(new ClipboardSync.Transport() {
        @Override
        public ClipboardSync.Reply get(String since) {
            return new ClipboardSync.Reply(204, true, "unchanged", "t", null, false);
        }

        @Override
        public ClipboardSync.Reply post(byte[] body) throws IOException {
            posts++;
            try {
                if (stuck != null) {
                    stuck.await(20, TimeUnit.SECONDS);
                }
                Thread.sleep(uploadMs);
            } catch (InterruptedException e) {
                throw new IOException(e);
            }
            if (postStatus == 200) {
                pcClipboard = new String(body, StandardCharsets.UTF_8);
            }
            return new ClipboardSync.Reply(postStatus, true, "stored", "t", null, false);
        }

        @Override
        public void close() {
        }
    }, new ClipboardSync.LocalClipboard() {
        @Override
        public boolean write(String text) {
            return true;
        }

        @Override
        public void synced(long mark) {
        }
    }, new ClipboardSync.Listener() {
        @Override
        public void onClipboardPermissionMissing() {
        }

        @Override
        public void onPrivateClipSkipped() {
        }

        @Override
        public void onClipTooLarge() {
        }
    }, gate, new WorkerClock("test-sync"), ClipboardSync.PERMISSION_READ | ClipboardSync.PERMISSION_SET);

    @Before
    public void start() {
        gate.attach(sync);
        sender.setClipboardPaster(new KeySender.ClipboardPaster() {
            @Override
            public boolean setHostClipboard(String text) {
                return sync.paste(text);
            }

            @Override
            public void cancel() {
                sync.cancelPaste();
            }
        });
        sync.start();
        sync.localEmpty();
    }

    @After
    public void stop() {
        if (stuck != null) {
            stuck.countDown();
        }
        sender.shutdown(300);
        sync.stop();
        gate.close();
        gateClock.shutdown();
    }

    private List<String> sent() throws InterruptedException {
        assertTrue(sender.awaitIdle(20000));
        gate.release(Long.MAX_VALUE);
        Thread.sleep(20);
        return new ArrayList<>(wire.sent);
    }

    private static List<String> chordThen(String... rest) {
        List<String> out = new ArrayList<>(Arrays.asList("+a2/2", "+56/2", "-56/2", "-a2/0"));
        out.addAll(Arrays.asList(rest));
        return out;
    }

    @Test
    public void pasteButtonSetsTheClipboardBeforeTheChordAndKeepsLaterKeysBehindIt() throws Exception {
        uploadMs = 150;
        sender.pasteClip("line1\r\nline2");
        sender.tap(KeyCodes.ENTER, 0);
        sender.typeText("done");
        assertEquals(chordThen("+d/0", "-d/0", "'done'"), sent());
        assertEquals(Arrays.asList("line1\nline2"), pasted);
    }

    @Test
    public void ctrlVWaitsForAFreshCopyAndTypingStaysBehindIt() throws Exception {
        uploadMs = 200;
        sync.localChanged(sync.beginLocalChange(), "fresh", 1);
        sender.tap(0x56, KeyboardPacket.MODIFIER_CTRL);
        sender.typeText("after");
        assertTrue(sender.awaitIdle(20000));
        long end = System.nanoTime() + 5000000000L;
        while (pasted.isEmpty() && System.nanoTime() < end) {
            Thread.sleep(5);
        }
        Thread.sleep(20);
        assertEquals(chordThen("'after'"), wire.sent);
        assertEquals(Arrays.asList("fresh"), pasted);
    }

    @Test
    public void aStuckUploadDelaysCtrlVByOneSecondOnly() throws Exception {
        stuck = new CountDownLatch(1);
        sync.localChanged(sync.beginLocalChange(), "fresh", 1);
        long before = System.nanoTime();
        sender.tap(0x56, KeyboardPacket.MODIFIER_CTRL);
        while (pasted.isEmpty()) {
            Thread.sleep(5);
            assertTrue(System.nanoTime() - before < 5000000000L);
        }
        long waited = (System.nanoTime() - before) / 1000000;
        assertTrue("" + waited, waited >= 950 && waited < 1800);
        assertEquals(Arrays.asList("old"), pasted);
    }

    @Test
    public void copyThenPasteButtonUsesOneUpload() throws Exception {
        uploadMs = 100;
        sync.localChanged(sync.beginLocalChange(), "same", 1);
        sender.pasteClip("same");
        assertEquals(chordThen(), sent());
        assertEquals(Arrays.asList("same"), pasted);
        assertEquals(0, sync.generation());
        assertTrue("" + posts, posts <= 2);
    }

    @Test
    public void twoPastesInARowEachPasteTheirOwnText() throws Exception {
        long before = System.nanoTime();
        sender.pasteClip("one");
        sender.pasteClip("two");
        List<String> expected = chordThen();
        expected.addAll(chordThen());
        assertEquals(expected, sent());
        assertEquals(Arrays.asList("one", "two"), pasted);
        assertTrue((System.nanoTime() - before) / 1000000 >= 250);
    }

    @Test
    public void aRefusedUploadIsTypedInstead() throws Exception {
        postStatus = 401;
        sender.pasteClip("a\nb");
        sender.pasteClip("again");
        assertEquals(Arrays.asList("'a'", "+d/0", "-d/0", "'b'", "'again'"), sent());
        assertEquals(1, posts);
        assertEquals(0, pasted.size());
    }

    @Test
    public void closingDuringAStuckPasteIsQuick() throws Exception {
        stuck = new CountDownLatch(1);
        sender.pasteClip("never");
        long before = System.nanoTime();
        while (posts == 0) {
            Thread.sleep(5);
        }
        sender.shutdown(300);
        sync.finalPull(300);
        sync.stop();
        gate.close();
        assertTrue((System.nanoTime() - before) / 1000000 < 2000);
        assertEquals(0, pasted.size());
    }
}
