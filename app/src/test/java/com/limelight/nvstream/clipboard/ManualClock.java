package com.limelight.nvstream.clipboard;

import java.util.ArrayList;
import java.util.List;

final class ManualClock implements Clock {
    private static final class Task {
        private final Runnable action;
        private final long at;

        Task(Runnable action, long at) {
            this.action = action;
            this.at = at;
        }
    }

    private final List<Task> tasks = new ArrayList<>();
    private long now = 1000000;

    @Override
    public synchronized long now() {
        return now;
    }

    @Override
    public synchronized Runnable schedule(Runnable action, long delayMs) {
        final Task task = new Task(action, now + Math.max(0, delayMs));
        tasks.add(task);
        return new Runnable() {
            @Override
            public void run() {
                synchronized (ManualClock.this) {
                    tasks.remove(task);
                }
            }
        };
    }

    @Override
    public synchronized void shutdown() {
        tasks.clear();
    }

    synchronized int pending() {
        return tasks.size();
    }

    void advance(long ms) {
        long end = now() + ms;
        while (true) {
            Task next = null;
            synchronized (this) {
                for (Task task : tasks) {
                    if (task.at <= end && (next == null || task.at < next.at)) {
                        next = task;
                    }
                }
                if (next == null) {
                    now = end;
                    return;
                }
                tasks.remove(next);
                now = Math.max(now, next.at);
            }
            next.action.run();
        }
    }
}
