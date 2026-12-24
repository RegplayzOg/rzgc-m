package com.limelight.nvstream.clipboard;

import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;

public final class WorkerClock implements Clock {
    private static final long BASE = System.nanoTime();
    private static final long OFFSET_MS = 1000000;

    private final ScheduledThreadPoolExecutor executor;

    public WorkerClock(final String name) {
        executor = new ScheduledThreadPoolExecutor(1, new ThreadFactory() {
            @Override
            public Thread newThread(Runnable task) {
                Thread thread = new Thread(task, name);
                thread.setDaemon(true);
                return thread;
            }
        });
        executor.setRemoveOnCancelPolicy(true);
    }

    @Override
    public long now() {
        return OFFSET_MS + (System.nanoTime() - BASE) / 1000000;
    }

    @Override
    public Runnable schedule(Runnable task, long delayMs) {
        final Future<?> future;
        try {
            future = executor.schedule(task, Math.max(0, delayMs), TimeUnit.MILLISECONDS);
        } catch (RejectedExecutionException e) {
            return new Runnable() {
                @Override
                public void run() {
                }
            };
        }
        return new Runnable() {
            @Override
            public void run() {
                future.cancel(false);
            }
        };
    }

    @Override
    public void shutdown() {
        executor.shutdownNow();
    }
}
