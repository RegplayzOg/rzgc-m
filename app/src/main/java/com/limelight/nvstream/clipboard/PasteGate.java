package com.limelight.nvstream.clipboard;

import com.limelight.nvstream.input.KeyboardPacket;

import java.util.ArrayDeque;
import java.util.Iterator;

public final class PasteGate implements ClipboardSync.Gate {
    public static final int QUEUE_FULL = 2;

    static final int MAX_QUEUED = 256;

    private static final int VK_C = 0x43;
    private static final int VK_V = 0x56;
    private static final int VK_X = 0x58;
    private static final int VK_INSERT = 0x2D;

    private static final long RETRY_MS = 2;
    private static final long CLOSE_MS = 100;
    private static final long PASTE_ALLOWANCE_MS = 1000;

    public interface Sink {
        int sendKey(short keyMap, byte direction, byte modifiers, byte flags);

        int sendText(String text);

        int sendMouseButton(byte direction, byte button);
    }

    private static final class Event {
        private final short keyMap;
        private final byte direction;
        private final byte modifiers;
        private final byte flags;
        private final String text;
        private final boolean mouse;

        Event(short keyMap, byte direction, byte modifiers, byte flags) {
            this.keyMap = keyMap;
            this.direction = direction;
            this.modifiers = modifiers;
            this.flags = flags;
            this.text = null;
            this.mouse = false;
        }

        Event(byte direction, byte button) {
            this.keyMap = button;
            this.direction = direction;
            this.modifiers = 0;
            this.flags = 0;
            this.text = null;
            this.mouse = true;
        }

        boolean isKey() {
            return text == null && !mouse;
        }

        Event(String text) {
            this.keyMap = 0;
            this.direction = 0;
            this.modifiers = 0;
            this.flags = 0;
            this.text = text;
            this.mouse = false;
        }
    }

    private final Sink sink;
    private final Clock clock;
    private final ArrayDeque<Event> queue = new ArrayDeque<>();
    private volatile PendingClip pending;
    private volatile long lastPasteAt;
    private boolean holding;
    private long heldGeneration;
    private long gatedGeneration;
    private long allowedUntil;
    private boolean draining;
    private boolean closed;
    private Runnable cancelTimeout;

    public PasteGate(Sink sink, Clock clock) {
        this.sink = sink;
        this.clock = clock;
    }

    public void attach(PendingClip pending) {
        this.pending = pending;
    }

    public static boolean isCopy(short keyMap, byte direction, byte modifiers) {
        int vk = keyMap & 0xFF;
        return direction == KeyboardPacket.KEY_DOWN
                && (modifiers & KeyboardPacket.MODIFIER_CTRL) != 0
                && (modifiers & KeyboardPacket.MODIFIER_ALT) == 0
                && (vk == VK_C || vk == VK_X || vk == VK_INSERT);
    }

    static boolean isPaste(short keyMap, byte direction, byte modifiers) {
        if (direction != KeyboardPacket.KEY_DOWN || (modifiers & KeyboardPacket.MODIFIER_ALT) != 0) {
            return false;
        }
        int vk = keyMap & 0xFF;
        return (vk == VK_V && (modifiers & KeyboardPacket.MODIFIER_CTRL) != 0)
                || (vk == VK_INSERT && (modifiers & KeyboardPacket.MODIFIER_SHIFT) != 0);
    }

    public int key(short keyMap, byte direction, byte modifiers, byte flags, boolean retries) {
        return submit(new Event(keyMap, direction, modifiers, flags), retries);
    }

    public int text(String text, boolean retries) {
        return submit(new Event(text), retries);
    }

    public void mouseButton(byte direction, byte button) {
        Event event = new Event(direction, button);
        synchronized (this) {
            if (closed) {
                return;
            }
            if (holding || queue.isEmpty()) {
                sendOrQueue(event);
            } else {
                queue.add(event);
            }
        }
    }

    private void sendOrQueue(Event event) {
        if (send(event) == QUEUE_FULL) {
            queue.add(event);
            drainLater();
        }
    }

    private int submit(Event event, boolean retries) {
        PendingClip source;
        synchronized (this) {
            if (closed) {
                return 0;
            }
            if (holding || !queue.isEmpty()) {
                return enqueue(event, retries);
            }
            source = pending;
            if (source == null || !isPaste(event) || !hold(source)) {
                if (retries) {
                    return send(event);
                }
                sendOrQueue(event);
                return 0;
            }
            queue.add(event);
        }
        source.hurry();
        return 0;
    }

    private static boolean isPaste(Event event) {
        return event.isKey() && isPaste(event.keyMap, event.direction, event.modifiers);
    }

    private boolean hold(PendingClip source) {
        if (clock.now() < allowedUntil) {
            allowedUntil = 0;
            return false;
        }
        long generation = source.generation();
        if (generation == 0 || generation == gatedGeneration) {
            return false;
        }
        gatedGeneration = generation;
        heldGeneration = generation;
        holding = true;
        cancelTimeout = clock.schedule(new Runnable() {
            @Override
            public void run() {
                expire(generation);
            }
        }, source.holdMs());
        return true;
    }

    private int enqueue(Event event, boolean retries) {
        if (retries && queue.size() >= MAX_QUEUED) {
            return QUEUE_FULL;
        }
        if (event.isKey() && event.direction == KeyboardPacket.KEY_DOWN && isDownQueued(event.keyMap)) {
            return 0;
        }
        queue.add(event);
        if (queue.size() >= MAX_QUEUED && !retries) {
            flush();
        }
        return 0;
    }

    private boolean isDownQueued(short keyMap) {
        for (Iterator<Event> it = queue.descendingIterator(); it.hasNext(); ) {
            Event queued = it.next();
            if (queued.isKey() && queued.keyMap == keyMap) {
                return queued.direction == KeyboardPacket.KEY_DOWN;
            }
        }
        return false;
    }

    private int send(Event event) {
        int result;
        if (event.mouse) {
            result = sink.sendMouseButton(event.direction, (byte) event.keyMap);
        } else if (event.text != null) {
            result = sink.sendText(event.text);
        } else {
            result = sink.sendKey(event.keyMap, event.direction, event.modifiers, event.flags);
        }
        if (result != QUEUE_FULL && isPaste(event)) {
            lastPasteAt = clock.now();
        }
        return result;
    }

    private synchronized void expire(long generation) {
        if (holding && heldGeneration == generation) {
            flush();
        }
    }

    @Override
    public synchronized void release(long generation) {
        if (holding && generation >= heldGeneration) {
            flush();
        }
    }

    @Override
    public synchronized void allowNextPaste() {
        allowedUntil = clock.now() + PASTE_ALLOWANCE_MS;
    }

    @Override
    public long lastPasteAt() {
        return lastPasteAt;
    }

    public synchronized void flush() {
        holding = false;
        if (cancelTimeout != null) {
            cancelTimeout.run();
            cancelTimeout = null;
        }
        drain();
    }

    private void drain() {
        while (!queue.isEmpty()) {
            if (send(queue.peekFirst()) == QUEUE_FULL) {
                drainLater();
                return;
            }
            queue.removeFirst();
        }
    }

    private void drainLater() {
        if (draining) {
            return;
        }
        draining = true;
        clock.schedule(new Runnable() {
            @Override
            public void run() {
                synchronized (PasteGate.this) {
                    draining = false;
                    if (!holding && !closed) {
                        drain();
                    }
                }
            }
        }, RETRY_MS);
    }

    public void close() {
        long end = clock.now() + CLOSE_MS;
        while (true) {
            synchronized (this) {
                if (closed) {
                    return;
                }
                flush();
                if (queue.isEmpty() || clock.now() >= end) {
                    closed = true;
                    queue.clear();
                    return;
                }
            }
            try {
                Thread.sleep(RETRY_MS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                end = 0;
            }
        }
    }
}
