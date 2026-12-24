package com.limelight.ui.keys;

import com.limelight.nvstream.input.KeyboardPacket;

import java.util.Iterator;
import java.util.LinkedList;
import java.util.List;

final class SendQueue {
    static final int QUEUE_FULL = 2;

    private static final long RETRY_MS = 2;
    private static final int BURST = 32;
    private static final long BURST_PAUSE_MS = 2;

    static final class Op {
        private static final int KEY = 0;
        private static final int TEXT = 1;
        private static final int DELAY = 2;
        private static final int PASTE = 3;

        private final int kind;
        private short key;
        private byte direction;
        private byte modifiers;
        private String text;
        private long delayMs;
        private KeySender.ClipboardPaster paster;
        private List<Op> shortcut;
        private List<Op> fallback;

        private Op(int kind) {
            this.kind = kind;
        }

        static Op key(short key, byte direction, byte modifiers) {
            Op op = new Op(KEY);
            op.key = key;
            op.direction = direction;
            op.modifiers = modifiers;
            return op;
        }

        static Op text(String text) {
            Op op = new Op(TEXT);
            op.text = text;
            return op;
        }

        static Op delay(long ms) {
            Op op = new Op(DELAY);
            op.delayMs = ms;
            return op;
        }

        static Op paste(String text, KeySender.ClipboardPaster paster, List<Op> shortcut, List<Op> fallback) {
            Op op = new Op(PASTE);
            op.text = text;
            op.paster = paster;
            op.shortcut = shortcut;
            op.fallback = fallback;
            return op;
        }

        boolean isRelease() {
            return kind == KEY && direction == KeyboardPacket.KEY_UP;
        }
    }

    private final KeySender.Host host;
    private final LinkedList<Op> pending = new LinkedList<>();
    private Thread worker;
    private boolean busy;
    private boolean closed;
    private int burst;
    private volatile boolean releasesOnly;
    private volatile boolean abandoned;
    private volatile KeySender.ClipboardPaster activePaster;

    SendQueue(KeySender.Host host) {
        this.host = host;
    }

    synchronized void add(Op op) {
        if (closed) {
            return;
        }
        pending.add(op);
        if (worker == null) {
            worker = new Thread("KeySender") {
                @Override
                public void run() {
                    drain();
                }
            };
            worker.setDaemon(true);
            worker.start();
        }
        notifyAll();
    }

    synchronized boolean isIdle() {
        return !busy && pending.isEmpty();
    }

    synchronized boolean awaitIdle(long timeoutMs) {
        long end = System.nanoTime() + timeoutMs * 1000000L;
        while (busy || !pending.isEmpty()) {
            long left = (end - System.nanoTime()) / 1000000L;
            if (left <= 0) {
                return false;
            }
            try {
                wait(left);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            }
        }
        return true;
    }

    void shutdown(long timeoutMs) {
        Thread thread;
        synchronized (this) {
            closed = true;
            thread = worker;
            notifyAll();
        }
        if (thread == null) {
            return;
        }
        if (!awaitIdle(timeoutMs)) {
            releasesOnly = true;
            KeySender.ClipboardPaster paster = activePaster;
            if (paster != null) {
                paster.cancel();
            }
            synchronized (this) {
                for (Iterator<Op> it = pending.iterator(); it.hasNext(); ) {
                    if (!it.next().isRelease()) {
                        it.remove();
                    }
                }
            }
        }
        try {
            thread.join(timeoutMs);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        abandoned = true;
    }

    private void drain() {
        while (true) {
            Op op;
            synchronized (this) {
                busy = false;
                notifyAll();
                while (pending.isEmpty()) {
                    burst = 0;
                    if (closed) {
                        return;
                    }
                    try {
                        wait();
                    } catch (InterruptedException e) {
                        return;
                    }
                }
                op = pending.removeFirst();
                busy = true;
            }
            execute(op);
        }
    }

    private void execute(Op op) {
        if (abandoned || (releasesOnly && !op.isRelease())) {
            return;
        }
        switch (op.kind) {
            case Op.DELAY:
                burst = 0;
                sleep(op.delayMs);
                break;
            case Op.PASTE:
                boolean stored;
                activePaster = op.paster;
                try {
                    stored = !releasesOnly && op.paster.setHostClipboard(op.text);
                } catch (RuntimeException e) {
                    stored = false;
                } finally {
                    activePaster = null;
                }
                for (Op next : stored ? op.shortcut : op.fallback) {
                    execute(next);
                }
                break;
            default:
                deliver(op);
                break;
        }
    }

    private void deliver(Op op) {
        while (!abandoned && (!releasesOnly || op.isRelease())) {
            int result = op.kind == Op.KEY
                    ? host.sendKey(op.key, op.direction, op.modifiers)
                    : host.sendText(op.text);
            if (result != QUEUE_FULL) {
                break;
            }
            burst = 0;
            sleep(RETRY_MS);
        }
        if (++burst >= BURST) {
            burst = 0;
            sleep(BURST_PAUSE_MS);
        }
    }

    private static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
