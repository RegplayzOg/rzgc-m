package com.limelight.ui.keys;

import com.limelight.nvstream.input.KeyboardPacket;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

final class Fakes {
    private Fakes() {
    }

    static final class Host implements KeySender.Host {
        final List<String> sent = Collections.synchronizedList(new ArrayList<String>());
        volatile int rejectEvery;
        volatile boolean full;
        volatile int rejected;
        private int calls;

        @Override
        public boolean isReady() {
            return true;
        }

        private boolean reject() {
            calls++;
            if (full || (rejectEvery > 0 && calls % rejectEvery != 0)) {
                rejected++;
                return true;
            }
            return false;
        }

        @Override
        public synchronized int sendKey(short keyMap, byte direction, byte modifiers) {
            if (reject()) {
                return SendQueue.QUEUE_FULL;
            }
            sent.add((direction == KeyboardPacket.KEY_DOWN ? "+" : "-")
                    + Integer.toHexString(keyMap & 0xFF) + "/" + modifiers);
            return 0;
        }

        @Override
        public synchronized int sendText(String text) {
            if (reject()) {
                return SendQueue.QUEUE_FULL;
            }
            sent.add("'" + text + "'");
            return 0;
        }
    }

    static final class Scheduler implements KeySender.Scheduler {
        final List<Runnable> tasks = new ArrayList<>();

        @Override
        public void schedule(Runnable task, long delayMs) {
            tasks.add(task);
        }

        @Override
        public void cancel(Runnable task) {
            while (tasks.remove(task)) {
                continue;
            }
        }

        void runNext() {
            tasks.remove(0).run();
        }
    }
}
