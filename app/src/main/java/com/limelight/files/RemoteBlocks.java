package com.limelight.files;

import java.io.Closeable;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.FutureTask;

final class RemoteBlocks implements Closeable {
    interface Source {
        byte[] read(long from, int length) throws IOException;
    }

    static final int BLOCK = 512 << 10;

    private static final int KEPT = 24;
    private static final int AHEAD = 2;
    private static final int TRIES = 4;

    private final Source source;
    private final long size;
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
        this.source = source;
        this.size = size;
    }

    int read(long offset, byte[] out, int wanted) throws IOException {
        int done = 0;
        int length = (int) Math.max(0, Math.min(wanted, size - offset));
        while (done < length) {
            long at = offset + done;
            long number = at / BLOCK;
            byte[] block = block(number);
            int skip = (int) (at - number * BLOCK);
            int part = Math.min(length - done, block.length - skip);
            if (part <= 0) {
                throw new IOException("The file got shorter");
            }
            System.arraycopy(block, skip, out, done, part);
            done += part;
        }
        return done;
    }

    private byte[] block(long number) throws IOException {
        for (int tries = 1; ; tries++) {
            FutureTask<byte[]> task;
            synchronized (blocks) {
                task = ask(number);
                if (number == last || number == last + 1) {
                    for (int i = 1; i <= AHEAD && (number + i) * BLOCK < size; i++) {
                        ask(number + i);
                    }
                }
                last = number;
            }
            try {
                return task.get();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IOException(e);
            } catch (ExecutionException e) {
                synchronized (blocks) {
                    if (blocks.get(number) == task) {
                        blocks.remove(number);
                    }
                }
                IOException problem = e.getCause() instanceof IOException ? (IOException) e.getCause() : new IOException(e);
                if (tries >= TRIES || Problems.isFinal(problem)) {
                    throw problem;
                }
            }
        }
    }

    private FutureTask<byte[]> ask(long number) {
        FutureTask<byte[]> task = blocks.get(number);
        if (task == null) {
            long from = number * BLOCK;
            int length = (int) Math.min(BLOCK, size - from);
            task = new FutureTask<>(() -> source.read(from, length));
            blocks.put(number, task);
            lanes.execute(task);
        }
        return task;
    }

    @Override
    public void close() {
        lanes.shutdownNow();
    }
}
