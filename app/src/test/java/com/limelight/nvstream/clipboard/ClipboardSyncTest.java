package com.limelight.nvstream.clipboard;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

public class ClipboardSyncTest {
    private static final long ALL = ClipboardSync.PERMISSION_SET | ClipboardSync.PERMISSION_READ;
    private static final String XML = "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n"
            + "<root status_code=\"401\" query=\"\" status_message=\"The client is not authorized.\"/>";

    private final ManualClock clock = new ManualClock();
    private final Host host = new Host();
    private final Local local = new Local();
    private final List<String> notices = new ArrayList<>();
    private final Gate gate = new Gate();
    private ClipboardSync sync = create(ALL);

    private final class Host implements ClipboardSync.Transport {
        final List<String> posts = new ArrayList<>();
        final List<Long> getTimes = new ArrayList<>();
        final List<Long> postTimes = new ArrayList<>();
        String text = "pc";
        String kind = "text";
        int sequence = 1;
        int status;
        boolean stock;
        boolean down;
        String raw;
        Runnable duringPost;
        Runnable duringGet;

        void copy(String value) {
            text = value;
            kind = "text";
            sequence++;
        }

        void copyImage() {
            text = "";
            kind = "none";
            sequence++;
        }

        private ClipboardSync.Reply reply(int code, String state, boolean withToken, String body) {
            return new ClipboardSync.Reply(code, !stock, stock ? null : state,
                    withToken && !stock ? "e-" + sequence : null,
                    body != null ? body.getBytes(StandardCharsets.UTF_8) : null, false);
        }

        @Override
        public ClipboardSync.Reply get(String since) throws IOException {
            getTimes.add(clock.now());
            if (duringGet != null) {
                Runnable action = duringGet;
                duringGet = null;
                action.run();
            }
            if (down) {
                throw new IOException("down");
            }
            if (raw != null) {
                return new ClipboardSync.Reply(200, false, null, null, raw.getBytes(StandardCharsets.UTF_8), false);
            }
            if (status != 0) {
                return reply(status, null, false, null);
            }
            if (stock) {
                return reply(200, null, false, text);
            }
            if (("e-" + sequence).equals(since)) {
                return reply(204, "unchanged", true, null);
            }
            return kind.equals("text") ? reply(200, null, true, text) : reply(204, kind, true, null);
        }

        @Override
        public ClipboardSync.Reply post(byte[] body) throws IOException {
            postTimes.add(clock.now());
            if (down) {
                throw new IOException("down");
            }
            if (raw != null) {
                return new ClipboardSync.Reply(200, false, null, null, raw.getBytes(StandardCharsets.UTF_8), false);
            }
            if (status != 0) {
                return reply(status, null, false, null);
            }
            String value = new String(body, StandardCharsets.UTF_8);
            posts.add(value);
            copy(value);
            if (duringPost != null) {
                Runnable action = duringPost;
                duringPost = null;
                action.run();
            }
            return reply(200, "stored", true, null);
        }

        @Override
        public void close() {
        }
    }

    private final class Local implements ClipboardSync.LocalClipboard {
        final List<String> writes = new ArrayList<>();
        final List<Long> marks = new ArrayList<>();
        boolean broken;
        int attempts;

        @Override
        public boolean write(String text) {
            attempts++;
            if (!broken) {
                writes.add(text);
            }
            return !broken;
        }

        @Override
        public void synced(long mark) {
            marks.add(mark);
        }
    }

    private static final class Gate implements ClipboardSync.Gate {
        final List<Long> released = new ArrayList<>();
        long pasteAt;

        @Override
        public void release(long generation) {
            released.add(generation);
        }

        @Override
        public void allowNextPaste() {
        }

        @Override
        public long lastPasteAt() {
            return pasteAt;
        }
    }

    private ClipboardSync create(long permissions) {
        return new ClipboardSync(host, local, new ClipboardSync.Listener() {
            @Override
            public void onClipboardPermissionMissing() {
                notices.add("permission");
            }

            @Override
            public void onPrivateClipSkipped() {
                notices.add("private");
            }

            @Override
            public void onClipTooLarge() {
                notices.add("large");
            }
        }, gate, clock, permissions);
    }

    private void copyOnPhone(String text) {
        sync.localChanged(sync.beginLocalChange(), text, clock.now());
    }

    private void begin() {
        sync.start();
        sync.localEmpty();
        clock.advance(100);
    }

    private static List<String> list(String... items) {
        return Arrays.asList(items);
    }

    @Test
    public void startAppliesPcTextWhenThePhoneHasNothingNew() {
        begin();
        assertEquals(list("pc"), local.writes);
        clock.advance(10000);
        assertEquals(list("pc"), local.writes);
        assertEquals(0, host.posts.size());
        assertEquals(11, host.getTimes.size(), 1);
    }

    @Test
    public void startPushesANewPhoneClip() {
        sync.start();
        copyOnPhone("phone");
        clock.advance(5000);
        assertEquals(list("phone"), host.posts);
        assertEquals(0, local.writes.size());
        assertEquals(1, local.marks.size());
        assertEquals(0, sync.generation());
    }

    @Test
    public void nothingIsWrittenWhileThePhoneClipIsUnknown() {
        sync.start();
        clock.advance(10000);
        assertEquals(0, local.writes.size());
        assertTrue(host.getTimes.size() >= 3 && host.getTimes.size() <= 5);
        copyOnPhone("fresh");
        clock.advance(3000);
        assertEquals(0, local.writes.size());
        assertEquals(list("fresh"), host.posts);
    }

    @Test
    public void discardedPcTextIsFetchedAgain() {
        sync.start();
        clock.advance(100);
        sync.localAlreadySynced("old");
        clock.advance(3000);
        assertEquals(list("pc"), local.writes);
    }

    @Test
    public void sameTextIsPushedAgainAfterThePcClipboardBecameAnImage() {
        begin();
        copyOnPhone("A");
        clock.advance(2000);
        host.copyImage();
        clock.advance(2000);
        copyOnPhone("A");
        clock.advance(2000);
        assertEquals(list("A", "A"), host.posts);
    }

    @Test
    public void aCopyDuringAnUploadIsSentNextAndInOrder() {
        begin();
        host.duringPost = new Runnable() {
            @Override
            public void run() {
                copyOnPhone("second");
            }
        };
        copyOnPhone("first");
        clock.advance(3000);
        assertEquals(list("first", "second"), host.posts);
        assertEquals(list("pc"), local.writes);
        assertEquals(0, sync.generation());
    }

    @Test
    public void aCopyDuringADownloadWins() {
        begin();
        host.copy("pc two");
        host.duringGet = new Runnable() {
            @Override
            public void run() {
                copyOnPhone("phone");
            }
        };
        clock.advance(3000);
        assertEquals(list("phone"), host.posts);
        assertEquals(list("pc"), local.writes);
    }

    @Test
    public void anUnusableClipReleasesTheGateAndKeepsAnEarlierPush() {
        begin();
        host.status = 503;
        copyOnPhone("text");
        clock.advance(10);
        long image = sync.beginLocalChange();
        assertEquals(image, sync.generation());
        sync.localUnusable(image);
        clock.advance(10);
        assertTrue(gate.released.contains(image));
        assertEquals(image - 1, sync.generation());
        host.status = 0;
        clock.advance(1000);
        assertEquals(list("text"), host.posts);
        assertEquals(0, sync.generation());
    }

    @Test
    public void aNewPhoneClipThatCannotBeSentIsNotOverwrittenAtStart() {
        sync.start();
        sync.localUnusable(sync.beginLocalChange());
        clock.advance(3000);
        assertEquals(0, local.writes.size());
        host.copy("newer");
        clock.advance(1500);
        assertEquals(list("newer"), local.writes);
    }

    @Test
    public void aStalePushIsDroppedAfterThirtySeconds() {
        begin();
        host.down = true;
        copyOnPhone("late");
        clock.advance(ClipboardSync.CLIP_LIFETIME_MS + 100);
        assertEquals(0, sync.generation());
        host.down = false;
        host.copy("newer on pc");
        clock.advance(20000);
        assertEquals(0, host.posts.size());
        assertEquals("newer on pc", local.writes.get(local.writes.size() - 1));
    }

    @Test
    public void networkFailuresBackOffAndRecover() {
        begin();
        host.getTimes.clear();
        host.down = true;
        clock.advance(61000);
        List<Long> gaps = new ArrayList<>();
        for (int i = 1; i < host.getTimes.size(); i++) {
            gaps.add(host.getTimes.get(i) - host.getTimes.get(i - 1));
        }
        assertEquals(Arrays.asList(1000L, 2000L, 4000L, 8000L, 15000L, 15000L, 15000L), gaps);
        host.down = false;
        host.copy("back");
        clock.advance(16000);
        assertEquals(list("pc", "back"), local.writes);
    }

    @Test
    public void forbiddenIsRetriedAfterHalfOneTwoThenEveryTenSeconds() {
        host.status = 403;
        begin();
        clock.advance(24000);
        long first = host.getTimes.get(0);
        List<Long> at = new ArrayList<>();
        for (long time : host.getTimes) {
            at.add(time - first);
        }
        assertEquals(Arrays.asList(0L, 500L, 1500L, 3500L, 13500L, 23500L), at);
    }

    @Test
    public void busyIsRetriedThreeTimesThenPolledNormally() {
        begin();
        host.status = 503;
        host.getTimes.clear();
        clock.advance(2500);
        long first = host.getTimes.get(0);
        List<Long> at = new ArrayList<>();
        for (long time : host.getTimes) {
            at.add(time - first);
        }
        assertEquals(Arrays.asList(0L, 200L, 400L, 600L, 1600L), at.subList(0, 5));
    }

    @Test
    public void missingPermissionShowsOneNoticeAndRecoversAfterAGrant() {
        sync = create(0);
        host.status = 401;
        begin();
        copyOnPhone("blocked");
        clock.advance(1000);
        assertEquals(list("permission"), notices);
        assertEquals(0, sync.generation());
        assertEquals(0, host.postTimes.size());
        int gets = host.getTimes.size();
        clock.advance(20000);
        sync.focusGained();
        clock.advance(5000);
        assertEquals(gets, host.getTimes.size());
        host.status = 0;
        clock.advance(10000);
        sync.focusGained();
        copyOnPhone("allowed");
        clock.advance(1000);
        assertEquals(list("allowed"), host.posts);
        host.copy("from pc");
        clock.advance(1500);
        assertEquals(list("from pc"), local.writes);
        assertEquals(list("permission"), notices);
    }

    @Test
    public void aRevokedPermissionPausesOnlyThatDirection() {
        begin();
        host.status = 401;
        copyOnPhone("x");
        clock.advance(10);
        assertEquals(list("permission"), notices);
        assertEquals(0, sync.generation());
        host.status = 0;
        host.copy("pc still works");
        clock.advance(1500);
        assertEquals("pc still works", local.writes.get(local.writes.size() - 1));
    }

    @Test
    public void unauthorizedXmlNeverReachesTheClipboard() {
        host.raw = XML;
        begin();
        clock.advance(20000);
        assertEquals(0, local.writes.size());
        assertEquals(1, host.getTimes.size());
        assertEquals(0, sync.beginLocalChange());
        assertFalse(sync.paste("x"));
    }

    @Test
    public void unauthorizedXmlInTheMiddleOfAVersionOneSessionIsAnError() {
        begin();
        host.raw = XML;
        copyOnPhone("phone");
        clock.advance(5000);
        assertEquals(list("pc"), local.writes);
        assertTrue(sync.generation() != 0);
        host.raw = null;
        clock.advance(10000);
        assertEquals(list("phone"), host.posts);
    }

    @Test
    public void stockHostIsPolledSlowerAndEmptyBodiesAreIgnored() {
        host.stock = true;
        begin();
        assertEquals(list("pc"), local.writes);
        host.getTimes.clear();
        host.text = "";
        clock.advance(9000);
        assertEquals(3, host.getTimes.size());
        assertEquals(list("pc"), local.writes);
        host.text = "next\r\nline";
        clock.advance(3000);
        assertEquals(list("pc", "next\nline"), local.writes);
        char[] large = new char[40000];
        Arrays.fill(large, 'x');
        host.text = new String(large);
        clock.advance(3000);
        host.getTimes.clear();
        clock.advance(19000);
        assertEquals(0, host.getTimes.size());
        clock.advance(1100);
        assertEquals(1, host.getTimes.size());
    }

    @Test
    public void stockHostTextWithNonEmptyPostReplyIsNotStored() {
        host.stock = true;
        begin();
        host.raw = "not empty";
        copyOnPhone("phone");
        clock.advance(100);
        assertTrue(sync.generation() != 0);
        assertEquals(0, local.marks.size());
    }

    @Test
    public void aFailedPhoneWriteIsRetriedAndThenGivenUp() {
        local.broken = true;
        begin();
        clock.advance(10000);
        assertEquals(3, local.attempts);
        local.broken = false;
        host.copy("later");
        clock.advance(1500);
        assertEquals(list("later"), local.writes);
    }

    @Test
    public void keyHintsPollSoonAfterACopy() {
        begin();
        clock.advance(1000);
        host.getTimes.clear();
        long pressed = clock.now();
        sync.copyKeySent();
        clock.advance(500);
        assertEquals(Arrays.asList(pressed + 150, pressed + 400), host.getTimes);
    }

    @Test
    public void largeTextIsSkippedWithOneNotice() {
        begin();
        char[] large = new char[ClipText.MAX_BYTES + 1];
        Arrays.fill(large, 'x');
        copyOnPhone(new String(large));
        host.status = 413;
        clock.advance(3000);
        assertEquals(0, host.posts.size());
        assertEquals(list("large"), notices);
        assertEquals(0, sync.generation());
    }

    @Test
    public void privatePcClipIsSkippedWithOneNotice() {
        begin();
        host.copyImage();
        host.kind = "private";
        clock.advance(3000);
        host.sequence++;
        clock.advance(3000);
        assertEquals(list("private"), notices);
        assertEquals(list("pc"), local.writes);
    }

    @Test
    public void rechecksOnlyPushChangedText() {
        begin();
        sync.localRechecked("old android");
        clock.advance(100);
        sync.localRechecked("old android");
        clock.advance(100);
        sync.localRechecked("changed");
        clock.advance(100);
        assertEquals(list("old android", "changed"), host.posts);
    }

    @Test
    public void aPushWaitsUntilTheLastPasteHasLanded() {
        begin();
        gate.pasteAt = clock.now();
        copyOnPhone("next");
        clock.advance(240);
        assertEquals(0, host.posts.size());
        clock.advance(20);
        assertEquals(list("next"), host.posts);
    }

    @Test
    public void theFinalPullIsSkippedOnlyWhenThePausePullJustFinished() throws Exception {
        begin();
        host.copy("copied just before closing");
        finalPull();
        assertEquals("copied just before closing", local.writes.get(local.writes.size() - 1));
        sync.pullNow();
        clock.advance(100);
        int gets = host.getTimes.size();
        finalPull();
        assertEquals(gets, host.getTimes.size());
        clock.advance(300);
        finalPull();
        assertEquals(gets + 1, host.getTimes.size());
    }

    private void finalPull() throws InterruptedException {
        Thread caller = new Thread() {
            @Override
            public void run() {
                sync.finalPull(5000);
            }
        };
        int tasks = clock.pending();
        caller.start();
        while (clock.pending() == tasks) {
            Thread.sleep(1);
        }
        clock.advance(0);
        caller.join(5000);
        assertFalse(caller.isAlive());
    }

    @Test
    public void nothingHappensAfterStop() {
        begin();
        int gets = host.getTimes.size();
        sync.stop();
        copyOnPhone("x");
        sync.pullNow();
        clock.advance(10000);
        assertEquals(gets, host.getTimes.size());
        assertEquals(0, sync.generation());
        assertFalse(sync.paste("x"));
    }

    @Test
    public void logsHoldNoClipboardText() {
        final StringBuilder log = new StringBuilder();
        Handler handler = new Handler() {
            @Override
            public void publish(LogRecord record) {
                log.append(record.getMessage()).append('\n');
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        };
        Logger logger = Logger.getLogger("com.limelight.LimeLog");
        logger.addHandler(handler);
        try {
            host.text = "SECRETPC";
            begin();
            copyOnPhone("SECRETPHONE");
            clock.advance(2000);
            host.down = true;
            copyOnPhone("SECRETLOST");
            clock.advance(5000);
        } finally {
            logger.removeHandler(handler);
        }
        assertTrue(log.length() > 0);
        assertFalse(log.toString().contains("SECRET"));
        assertFalse(log.toString().contains("e-"));
        assertFalse(log.toString().contains(ClipText.of("SECRETPHONE").hash));
        assertNull(host.raw);
    }

    @Test
    public void anEmptyStockReplyDoesNotBringOldTextBackOverAnImage() {
        host.stock = true;
        begin();
        assertEquals(list("pc"), local.writes);
        sync.localUnusable(sync.beginLocalChange());
        host.text = "";
        clock.advance(4000);
        host.text = "pc";
        clock.advance(8000);
        assertEquals(list("pc"), local.writes);
        host.text = "newer";
        clock.advance(4000);
        assertEquals(list("pc", "newer"), local.writes);
    }

    @Test
    public void textPastedFromThePanelCanLaterBeCopiedBack() throws Exception {
        begin();
        Thread paster = new Thread(() -> sync.paste("one\ntwo"));
        paster.start();
        for (int i = 0; i < 200 && host.posts.isEmpty(); i++) {
            Thread.sleep(5);
            clock.advance(5);
        }
        paster.join(5000);
        assertEquals(list("one\ntwo"), host.posts);
        clock.advance(5000);
        assertEquals(list("pc"), local.writes);
        host.copy("one\ntwo");
        clock.advance(3000);
        assertEquals(list("pc", "one\ntwo"), local.writes);
    }
}
