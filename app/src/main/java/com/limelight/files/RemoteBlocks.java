package com.limelight.files;

import java.io.Closeable;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.FutureTask;
import java.util.concurrent.RejectedExecutionException;

final class RemoteBlocks implements Closeable {
    interface Source {
        byte[] read(long from, int length) throws IOException;
    }

    static final int BLOCK = 512 << 10;

    private static final int KEPT = 24;
    private static final int AHEAD = 2;
    private static final int TRIES = 4;
    private static final long LONGEST_WAIT_MS = 3000;

    private final Source source;
    private final long size;
    private final int blockSize;
    private final long patienceMs;
    private final ExecutorService lanes = Executors.newFixedThreadPool(AHEAD + 1);
    private final Map<Long, FutureTask<byte[]>> blocks = new LinkedHashMap<Long, FutureTask<byte[]>>(KEPT, 0.75f, true) {
        private static final long serialVersionUID = 1L;

        @Override
        protected boolean removeEldestEntry(Map.Entry<Long, FutureTask<byte[]>> eldest) {
            return size() > KEPT;
        }
    };
    private long last = -1;

    RemoteBlocks(Source source, long size) {
        this(source, size, BLOCK, 0);
    }

    RemoteBlocks(Source source, long size, int blockSize, long patienceMs) {
        this.source = source;
        this.size = size;
        this.blockSize = blockSize;
        this.patienceMs = patienceMs;
    }

    int read(long offset, byte[] out, int wanted) throws IOException {
        int done = 0;
        int length = (int) Math.max(0, Math.min(wanted, size - offset));
        while (done < length) {
            done += some(offset + done, out, done, length - done);
        }
        return done;
    }

    int some(long at, byte[] out, int start, int wanted) throws IOException {
        if (at >= size) {
            return -1;
        }
        long number = at / blockSize;
        byte[] block = block(number);
        int skip = (int) (at - number * blockSize);
        int part = Math.min(wanted, block.length - skip);
        if (part <= 0) {
            throw new IOException("The file got shorter");
        }
        System.arraycopy(block, skip, out, start, part);
        return part;
    }

    private byte[] block(long number) throws IOException {
        long began = System.nanoTime();
        for (int tries = 1; ; tries++) {
            FutureTask<byte[]> task;
            synchronized (blocks) {
                task = ask(number);
                if (number == last || number == last + 1) {
                    for (int i = 1; i <= AHEAD && (number + i) * blockSize < size; i++) {
                        ask(number + i);
                    }
                }
                last = number;
            }
            try {
                return task.get();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new InterruptedIOException();
            } catch (CancellationException e) {
                throw new IOException("The file is closed", e);
            } catch (ExecutionException e) {
                synchronized (blocks) {
                    if (blocks.get(number) == task) {
                        blocks.remove(number);
                    }
                }
                IOException problem = e.getCause() instanceof IOException ? (IOException) e.getCause() : new IOException(e);
                boolean tired = tries >= TRIES && (System.nanoTime() - began) / 1_000_000 >= patienceMs;
                if (tired || Problems.isFinal(problem)) {
                    throw problem;
                }
                rest(patienceMs == 0 ? 0 : Math.min(LONGEST_WAIT_MS, 100L << tries));
            }
        }
    }

    private static void rest(long ms) throws IOException {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new InterruptedIOException();
        }
    }

    private FutureTask<byte[]> ask(long number) throws IOException {
        FutureTask<byte[]> task = blocks.get(number);
        if (task == null) {
            long from = number * blockSize;
            int length = (int) Math.min(blockSize, size - from);
            task = new FutureTask<>(() -> source.read(from, length));
            try {
                lanes.execute(task);
            } catch (RejectedExecutionException e) {
                throw new IOException("The file is closed", e);
            }
            blocks.put(number, task);
        }
        return task;
    }

    @Override
    public void close() {
        for (Runnable waiting : lanes.shutdownNow()) {
            ((FutureTask<?>) waiting).cancel(false);
        }
    }
}
