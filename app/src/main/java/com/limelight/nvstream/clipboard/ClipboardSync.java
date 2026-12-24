package com.limelight.nvstream.clipboard;

import com.limelight.LimeLog;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.TreeSet;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

public final class ClipboardSync implements PendingClip {
    public static final long PERMISSION_SET = 0x10000;
    public static final long PERMISSION_READ = 0x20000;

    static final long CLIP_LIFETIME_MS = 30000;
    static final long PERMISSION_RETRY_MS = 30000;

    private static final long V1_INTERVAL_MS = 1000;
    private static final long STOCK_INTERVAL_MS = 3000;
    private static final long STOCK_LARGE_INTERVAL_MS = 20000;
    private static final long WARM_INTERVAL_MS = 3000;
    private static final int LARGE_BYTES = 32768;
    private static final long PASTE_SETTLE_MS = 250;
    private static final long PASTE_CHORD_MS = 1000;
    private static final long PASTE_WAIT_MS = 2500;
    private static final long PASTE_WAIT_LARGE_MS = 5000;
    private static final long FINAL_PULL_AGE_MS = 300;
    private static final int MAX_WRITE_FAILURES = 3;
    private static final int XML_GUARD_CHARS = 512;

    public interface Transport {
        Reply get(String since) throws IOException;

        Reply post(byte[] body) throws IOException;

        void close();
    }

    public interface LocalClipboard {
        boolean write(String text);

        void synced(long mark);
    }

    public interface Listener {
        void onClipboardPermissionMissing();

        void onPrivateClipSkipped();

        void onClipTooLarge();
    }

    public interface Gate {
        void release(long generation);

        void allowNextPaste();

        long lastPasteAt();
    }

    public static final class Reply {
        public final int status;
        public final boolean versioned;
        public final String state;
        public final String token;
        public final byte[] body;
        public final boolean overflow;

        public Reply(int status, boolean versioned, String state, String token, byte[] body, boolean overflow) {
            this.status = status;
            this.versioned = versioned;
            this.state = state;
            this.token = token;
            this.body = body != null ? body : new byte[0];
            this.overflow = overflow;
        }
    }

    private enum Mode {
        UNDECIDED, V1, STOCK
    }

    private enum Outcome {
        STORED, REJECTED, RETRY, FAILED, DENIED
    }

    private static final class Lane {
        private static final long[] FORBIDDEN_MS = {500, 1000, 2000, 10000};
        private static final long[] FAILURE_MS = {1000, 2000, 4000, 8000, 15000};
        private static final long BUSY_MS = 200;
        private static final int BUSY_LIMIT = 3;

        private long retryAt;
        private int busy;
        private int forbidden;
        private int failures;
        private boolean paused;
        private long pausedAt;

        void succeed() {
            busy = forbidden = failures = 0;
            retryAt = 0;
        }

        void fail(long now) {
            retryAt = now + FAILURE_MS[Math.min(failures, FAILURE_MS.length - 1)];
            failures++;
        }

        void forbid(long now) {
            retryAt = now + FORBIDDEN_MS[Math.min(forbidden, FORBIDDEN_MS.length - 1)];
            forbidden++;
        }

        boolean busy(long now) {
            if (busy >= BUSY_LIMIT) {
                busy = 0;
                return false;
            }
            busy++;
            retryAt = now + BUSY_MS;
            return true;
        }

        void pause(long now) {
            paused = true;
            pausedAt = now;
        }

        boolean mayProbe(long now) {
            return now - pausedAt >= PERMISSION_RETRY_MS;
        }
    }

    private static final class Clip {
        private final ClipText content;
        private final long generation;
        private final long mark;
        private final long copiedAt;

        Clip(ClipText content, long generation, long mark, long copiedAt) {
            this.content = content;
            this.generation = generation;
            this.mark = mark;
            this.copiedAt = copiedAt;
        }

        boolean isExpired(long now) {
            return now - copiedAt >= CLIP_LIFETIME_MS;
        }
    }

    private static final class Paste {
        private final ClipText content;
        private final CountDownLatch done = new CountDownLatch(1);
        private boolean finished;
        private boolean stored;

        Paste(ClipText content) {
            this.content = content;
        }

        synchronized void finish(boolean result) {
            if (!finished) {
                finished = true;
                stored = result;
                done.countDown();
            }
        }

        synchronized boolean isFinished() {
            return finished;
        }

        synchronized boolean isStored() {
            return stored;
        }
    }

    private final Transport transport;
    private final LocalClipboard local;
    private final Listener listener;
    private final Gate gate;
    private final Clock clock;
    private final long permissions;

    private final AtomicLong generations = new AtomicLong();
    private final AtomicLong pendingGeneration = new AtomicLong();
    private volatile boolean started;
    private volatile boolean stopped;
    private volatile boolean off;
    private volatile boolean pushPaused;
    private volatile boolean largeClip;
    private volatile Paste waitingPaste;

    private final Lane push = new Lane();
    private final Lane pull = new Lane();
    private final TreeSet<Long> hints = new TreeSet<>();
    private Mode mode = Mode.UNDECIDED;
    private Clip clip;
    private Paste paste;
    private long pasteStoredAt;
    private String token;
    private String hostHash;
    private String stockHash;
    private boolean storedWithToken;
    private boolean hostKnown;
    private String localSeen;
    private boolean localKnown;
    private boolean localUnsent;
    private String pastedOnly;
    private int writeFailures;
    private long lastPullAt;
    private long lastPullDoneAt;
    private long pullRequestedAt;
    private long lastMouseHintAt;
    private boolean largeBody;
    private boolean permissionNoticeShown;
    private boolean privateNoticeShown;
    private boolean sizeNoticeShown;
    private Runnable cancelWake;

    public ClipboardSync(Transport transport, LocalClipboard local, Listener listener, Gate gate, Clock clock,
                         long permissions) {
        this.transport = transport;
        this.local = local;
        this.listener = listener;
        this.gate = gate;
        this.clock = clock;
        this.permissions = permissions;
    }

    public void start() {
        if (started || stopped) {
            return;
        }
        started = true;
        post(new Runnable() {
            @Override
            public void run() {
                long now = clock.now();
                if ((permissions & PERMISSION_SET) == 0) {
                    pausePush(now);
                }
                if ((permissions & PERMISSION_READ) == 0) {
                    pull.pause(now);
                }
                if (push.paused || pull.paused) {
                    noticePermission();
                }
                hints.add(now);
            }
        });
    }

    public void stop() {
        stopped = true;
        cancelPaste();
        transport.close();
        clock.shutdown();
    }

    public void finalPull(long timeoutMs) {
        if (!isActive()) {
            return;
        }
        final CountDownLatch done = new CountDownLatch(1);
        post(new Runnable() {
            @Override
            public void run() {
                try {
                    long now = clock.now();
                    boolean pulledOnPause = pullRequestedAt != 0 && lastPullAt >= pullRequestedAt
                            && now - lastPullDoneAt <= FINAL_PULL_AGE_MS;
                    if (canPull() && now >= pull.retryAt && !pulledOnPause) {
                        pull();
                    }
                } finally {
                    done.countDown();
                }
            }
        });
        try {
            done.await(timeoutMs, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private boolean isActive() {
        return started && !stopped && !off;
    }

    private void post(final Runnable event) {
        if (!isActive()) {
            return;
        }
        clock.schedule(new Runnable() {
            @Override
            public void run() {
                guarded(event);
            }
        }, 0);
    }

    private void guarded(Runnable event) {
        if (!isActive()) {
            return;
        }
        try {
            event.run();
        } catch (RuntimeException e) {
            LimeLog.warning("Clipboard sync error: " + e.getClass().getName());
            push.fail(clock.now());
            pull.fail(clock.now());
        }
        if (isActive()) {
            arm();
        }
    }

    @Override
    public long generation() {
        return isActive() && !pushPaused ? pendingGeneration.get() : 0;
    }

    @Override
    public long holdMs() {
        return largeClip ? 2000 : 1000;
    }

    @Override
    public void hurry() {
        post(new Runnable() {
            @Override
            public void run() {
                push.retryAt = 0;
            }
        });
    }

    public long beginLocalChange() {
        if (!isActive()) {
            return 0;
        }
        long generation = generations.incrementAndGet();
        largeClip = false;
        pendingGeneration.set(generation);
        return generation;
    }

    public void localChanged(final long generation, CharSequence text, final long mark) {
        if (!isActive()) {
            return;
        }
        final ClipText content = ClipText.of(text);
        largeClip = content.bytes.length > LARGE_BYTES;
        post(new Runnable() {
            @Override
            public void run() {
                acceptLocal(content, generation, mark);
            }
        });
    }

    public void localRechecked(CharSequence text) {
        if (!isActive()) {
            return;
        }
        final ClipText content = ClipText.of(text);
        post(new Runnable() {
            @Override
            public void run() {
                if (!localKnown || !content.hash.equals(localSeen)) {
                    largeClip = content.bytes.length > LARGE_BYTES;
                    long generation = generations.incrementAndGet();
                    pendingGeneration.set(generation);
                    acceptLocal(content, generation, 0);
                }
            }
        });
    }

    public void localAlreadySynced(CharSequence text) {
        final ClipText content = ClipText.of(text);
        post(new Runnable() {
            @Override
            public void run() {
                localKnown = true;
                localSeen = content.hash;
            }
        });
    }

    public void localUnusable(final long generation) {
        post(new Runnable() {
            @Override
            public void run() {
                localKnown = true;
                localSeen = null;
                localUnsent = true;
                abandon(generation);
            }
        });
    }

    public void localEmpty() {
        post(new Runnable() {
            @Override
            public void run() {
                localKnown = true;
                localSeen = null;
            }
        });
    }

    public void localUnread(final long generation) {
        post(new Runnable() {
            @Override
            public void run() {
                abandon(generation);
            }
        });
    }

    private void abandon(long generation) {
        if (generation != 0) {
            pendingGeneration.compareAndSet(generation, clip != null ? clip.generation : 0);
            gate.release(generation);
        }
    }

    private void acceptLocal(ClipText content, long generation, long mark) {
        long now = clock.now();
        localKnown = true;
        if (content.isEmpty() || content.isTooLarge()) {
            localSeen = null;
            localUnsent = true;
            clip = null;
            settle(generation);
            if (content.isTooLarge()) {
                noticeSize();
            }
            return;
        }
        localSeen = content.hash;
        if (content.hash.equals(hostHash)) {
            clip = null;
            localUnsent = false;
            settle(generation);
            local.synced(mark);
            return;
        }
        localUnsent = true;
        clip = new Clip(content, generation, mark, now);
        push.retryAt = 0;
        if (push.paused) {
            dropClip();
        }
    }

    private void dropClip() {
        long generation = clip.generation;
        clip = null;
        settle(generation);
    }

    private void settle(long generation) {
        pendingGeneration.compareAndSet(generation, 0);
        gate.release(generation);
    }

    public void focusGained() {
        post(new Runnable() {
            @Override
            public void run() {
                long now = clock.now();
                if (push.paused && push.mayProbe(now)) {
                    resumePush();
                }
                if (pull.paused && pull.mayProbe(now)) {
                    pull.paused = false;
                    pull.retryAt = 0;
                    hints.add(now);
                }
            }
        });
    }

    public void pullNow() {
        post(new Runnable() {
            @Override
            public void run() {
                pullRequestedAt = clock.now();
                hints.add(pullRequestedAt);
            }
        });
    }

    public void copyKeySent() {
        post(new Runnable() {
            @Override
            public void run() {
                long now = clock.now();
                hints.add(now + 400);
                if (mode != Mode.STOCK) {
                    hints.add(now + 150);
                    hints.add(now + 900);
                }
            }
        });
    }

    public void mouseReleased() {
        post(new Runnable() {
            @Override
            public void run() {
                long now = clock.now();
                if (mode == Mode.STOCK && now - lastMouseHintAt < STOCK_INTERVAL_MS) {
                    return;
                }
                lastMouseHintAt = now;
                hints.add(now + 400);
            }
        });
    }

    public boolean paste(CharSequence text) {
        if (!isActive()) {
            return false;
        }
        final Paste request = new Paste(ClipText.of(text));
        if (request.content.isEmpty() || request.content.isTooLarge()) {
            return false;
        }
        waitingPaste = request;
        if (!isActive()) {
            waitingPaste = null;
            return false;
        }
        post(new Runnable() {
            @Override
            public void run() {
                acceptPaste(request);
            }
        });
        try {
            request.done.await(request.content.bytes.length > LARGE_BYTES ? PASTE_WAIT_LARGE_MS : PASTE_WAIT_MS,
                    TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        request.finish(false);
        waitingPaste = null;
        return request.isStored();
    }

    public void cancelPaste() {
        Paste request = waitingPaste;
        if (request != null) {
            request.finish(false);
        }
    }

    private void acceptPaste(Paste request) {
        if (push.paused) {
            if (!push.mayProbe(clock.now())) {
                request.finish(false);
                return;
            }
            resumePush();
        }
        push.retryAt = 0;
        paste = request;
    }

    private void step() {
        long now = clock.now();
        if (clip != null && clip.isExpired(now)) {
            dropClip();
        }
        if (paste != null && paste.isFinished()) {
            paste = null;
        }
        if (mode != Mode.UNDECIDED && now >= pushAt()) {
            if (paste != null) {
                sendPaste();
            } else {
                sendClip();
            }
        } else if (now >= pullAt()) {
            pull();
        }
    }

    private long pushAt() {
        if ((clip == null && paste == null) || push.paused) {
            return Long.MAX_VALUE;
        }
        return Math.max(push.retryAt, clearToPostAt());
    }

    private long clearToPostAt() {
        long pastedAt = gate.lastPasteAt();
        if (pasteStoredAt > pastedAt) {
            return pasteStoredAt + PASTE_CHORD_MS;
        }
        return pastedAt == 0 ? 0 : pastedAt + PASTE_SETTLE_MS;
    }

    private boolean canPull() {
        if (mode == Mode.UNDECIDED) {
            return true;
        }
        return !pull.paused && (!localKnown || pendingGeneration.get() == 0);
    }

    private long pullAt() {
        if (!canPull()) {
            return Long.MAX_VALUE;
        }
        if (pull.retryAt != 0) {
            return pull.retryAt;
        }
        long interval;
        if (!localKnown) {
            interval = WARM_INTERVAL_MS;
        } else if (mode == Mode.STOCK) {
            interval = largeBody ? STOCK_LARGE_INTERVAL_MS : STOCK_INTERVAL_MS;
        } else {
            interval = V1_INTERVAL_MS;
        }
        long at = lastPullAt + interval;
        return hints.isEmpty() ? at : Math.min(at, hints.first());
    }

    private void arm() {
        if (cancelWake != null) {
            cancelWake.run();
        }
        long now = clock.now();
        long at = pullAt();
        if (mode != Mode.UNDECIDED) {
            at = Math.min(at, pushAt());
        }
        if (clip != null) {
            at = Math.min(at, clip.copiedAt + CLIP_LIFETIME_MS);
        }
        if (at == Long.MAX_VALUE) {
            cancelWake = null;
            return;
        }
        cancelWake = clock.schedule(new Runnable() {
            @Override
            public void run() {
                guarded(new Runnable() {
                    @Override
                    public void run() {
                        step();
                    }
                });
            }
        }, Math.max(0, at - now));
    }

    private void sendClip() {
        Clip sent = clip;
        switch (send(sent.content)) {
            case STORED:
                clipStored(sent);
                break;
            case REJECTED:
                dropClip();
                break;
            case FAILED:
                gate.release(sent.generation);
                break;
            case DENIED:
                if (clip != null) {
                    dropClip();
                }
                break;
            default:
                break;
        }
    }

    private void clipStored(Clip sent) {
        clip = null;
        localUnsent = false;
        settle(sent.generation);
        local.synced(sent.mark);
    }

    private void sendPaste() {
        Paste request = paste;
        Outcome outcome = send(request.content);
        if (outcome == Outcome.RETRY) {
            return;
        }
        paste = null;
        if (outcome == Outcome.STORED) {
            pastedOnly = storedWithToken || request.content.hash.equals(localSeen) ? null : request.content.hash;
            pasteStoredAt = clock.now();
            if (clip != null && clip.content.hash.equals(request.content.hash)) {
                clipStored(clip);
            }
            gate.allowNextPaste();
        }
        request.finish(outcome == Outcome.STORED);
        if (outcome == Outcome.DENIED && clip != null) {
            dropClip();
        }
    }

    private Outcome send(ClipText content) {
        Reply reply;
        try {
            reply = transport.post(content.bytes);
        } catch (IOException e) {
            LimeLog.warning("Clipboard send failed: " + e.getClass().getSimpleName());
            push.fail(clock.now());
            return Outcome.FAILED;
        }
        long now = clock.now();
        LimeLog.info("Clipboard send: " + reply.status + ", " + content.bytes.length + " bytes");
        if (reply.versioned) {
            mode = Mode.V1;
        }
        switch (reply.status) {
            case 200:
                if (!reply.versioned && (mode == Mode.V1 || reply.body.length > 0)) {
                    if (mode != Mode.V1 && isUnauthorizedXml(reply.body)) {
                        turnOff();
                        return Outcome.DENIED;
                    }
                    push.fail(now);
                    return Outcome.FAILED;
                }
                push.succeed();
                hostKnown = true;
                hostHash = content.hash;
                stockHash = content.hash;
                pastedOnly = null;
                storedWithToken = reply.token != null;
                if (reply.token != null) {
                    token = reply.token;
                }
                return Outcome.STORED;
            case 400:
            case 413:
                push.succeed();
                return Outcome.REJECTED;
            case 401:
                pausePush(now);
                noticePermission();
                return Outcome.DENIED;
            case 403:
                push.forbid(now);
                return Outcome.RETRY;
            case 404:
                turnOff();
                return Outcome.DENIED;
            case 503:
                if (push.busy(now)) {
                    return Outcome.RETRY;
                }
                push.fail(now);
                return Outcome.FAILED;
            default:
                push.fail(now);
                return Outcome.FAILED;
        }
    }

    private void pull() {
        lastPullAt = clock.now();
        hints.headSet(lastPullAt, true).clear();
        Reply reply;
        try {
            reply = transport.get(token);
        } catch (IOException e) {
            if (!stopped) {
                LimeLog.warning("Clipboard receive failed: " + e.getClass().getSimpleName());
            }
            pull.fail(clock.now());
            return;
        }
        if (stopped) {
            return;
        }
        long now = clock.now();
        if (reply.versioned) {
            mode = Mode.V1;
        }
        switch (reply.status) {
            case 200:
                receive(reply, now);
                break;
            case 204:
                if (!reply.versioned) {
                    pull.fail(now);
                    break;
                }
                pulled(now);
                if (!"unchanged".equals(reply.state) && noText(reply.token) && "private".equals(reply.state)) {
                    noticePrivate();
                }
                break;
            case 413:
                pulled(now);
                if (noText(reply.token)) {
                    noticeSize();
                }
                break;
            case 400:
            case 404:
                turnOff();
                break;
            case 401:
                decideStock();
                pull.pause(now);
                noticePermission();
                break;
            case 403:
                decideStock();
                pull.forbid(now);
                break;
            case 503:
                if (!pull.busy(now)) {
                    pull.retryAt = 0;
                }
                break;
            default:
                pull.fail(now);
                break;
        }
    }

    private void decideStock() {
        if (mode == Mode.UNDECIDED) {
            mode = Mode.STOCK;
        }
    }

    private void pulled(long now) {
        pull.succeed();
        lastPullDoneAt = now;
    }

    private void receive(Reply reply, long now) {
        if (mode == Mode.V1 && !reply.versioned) {
            pull.fail(now);
            return;
        }
        if (mode != Mode.V1 && isUnauthorizedXml(reply.body)) {
            turnOff();
            return;
        }
        decideStock();
        pulled(now);
        largeBody = reply.overflow || reply.body.length > LARGE_BYTES;
        if (reply.overflow) {
            if (noText(reply.token)) {
                noticeSize();
            }
            return;
        }
        ClipText content = ClipText.of(new String(reply.body, StandardCharsets.UTF_8));
        if (content.isEmpty()) {
            noText(reply.token);
        } else if (content.isTooLarge()) {
            if (noText(reply.token)) {
                noticeSize();
            }
        } else {
            apply(content, reply.token);
        }
    }

    private boolean mustDiscard() {
        return !localKnown || pendingGeneration.get() != 0;
    }

    private boolean noText(String newToken) {
        if (mustDiscard()) {
            return false;
        }
        hostKnown = true;
        hostHash = null;
        token = newToken;
        return true;
    }

    private void apply(ClipText content, String newToken) {
        if (mustDiscard()) {
            return;
        }
        boolean firstLook = !hostKnown;
        boolean unchanged = mode == Mode.STOCK && content.hash.equals(stockHash);
        boolean echoed = content.hash.equals(pastedOnly);
        hostKnown = true;
        String previous = localSeen;
        hostHash = content.hash;
        stockHash = content.hash;
        token = newToken;
        pastedOnly = null;
        if (unchanged || (firstLook && localUnsent) || content.hash.equals(localSeen) || echoed) {
            return;
        }
        localSeen = content.hash;
        if (local.write(content.text)) {
            LimeLog.info("Clipboard receive: " + content.bytes.length + " bytes");
            writeFailures = 0;
            localUnsent = false;
            return;
        }
        localSeen = previous;
        if (++writeFailures < MAX_WRITE_FAILURES) {
            hostHash = null;
            stockHash = null;
            token = null;
        }
    }

    private void pausePush(long now) {
        push.pause(now);
        pushPaused = true;
    }

    private void resumePush() {
        push.paused = false;
        push.retryAt = 0;
        pushPaused = false;
    }

    private void turnOff() {
        LimeLog.info("Clipboard sync is off for this session");
        off = true;
        if (cancelWake != null) {
            cancelWake.run();
            cancelWake = null;
        }
        clip = null;
        pendingGeneration.set(0);
        if (paste != null) {
            paste.finish(false);
            paste = null;
        }
        cancelPaste();
        gate.release(Long.MAX_VALUE);
    }

    private void noticePermission() {
        if (!permissionNoticeShown) {
            permissionNoticeShown = true;
            listener.onClipboardPermissionMissing();
        }
    }

    private void noticePrivate() {
        if (!privateNoticeShown) {
            privateNoticeShown = true;
            listener.onPrivateClipSkipped();
        }
    }

    private void noticeSize() {
        if (!sizeNoticeShown) {
            sizeNoticeShown = true;
            listener.onClipTooLarge();
        }
    }

    private static boolean isUnauthorizedXml(byte[] body) {
        String head = new String(body, 0, Math.min(body.length, XML_GUARD_CHARS), StandardCharsets.UTF_8);
        return head.startsWith("<?xml") && head.contains("<root") && head.contains("status_code=\"401\"");
    }
}
