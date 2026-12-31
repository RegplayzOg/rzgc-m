package com.limelight.files;

import com.limelight.LimeLog;

import java.io.IOException;
import java.io.InputStream;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.FutureTask;

final class Upload {
    interface Watch {
        boolean running();

        void moved(int bytes);

        void movedTo(long at);

        void hold(int bytes);

        void rest(long ms);
    }

    static final int SERVER_MOST = 8 << 20;

    private static final int FIRST_CHUNK = 4 << 20;
    private static final int LEAST_CHUNK = 1 << 20;
    private static final long CHUNK_MS = 1500;
    private static final int MAX_TRIES = 8;

    private static final class Chunk {
        byte[] data = new byte[0];
        int length;
    }

    private final RemoteFiles files;
    private final String folder;
    private final String name;
    private final String id;
    private final long size;
    private final long modified;
    private final InputStream in;
    private final Watch watch;
    private final Executor pool;
    private final int most;
    private int chunkSize;
    private long left;
    private boolean started;
    private boolean finished;

    Upload(RemoteFiles files, String folder, String name, String id, long size, long modified, InputStream in, Watch watch,
           Executor pool, int most) {
        this.files = files;
        this.folder = folder;
        this.name = name;
        this.id = id;
        this.size = size;
        this.modified = modified;
        this.in = in;
        this.watch = watch;
        this.pool = pool;
        this.most = Math.max(LEAST_CHUNK, Math.min(SERVER_MOST, most));
        chunkSize = Math.min(FIRST_CHUNK, this.most);
        left = size;
    }

    boolean isFinished() {
        return finished;
    }

    boolean isStarted() {
        return started;
    }

    static int nextSize(int length, long ms, int most) {
        long wanted = length * CHUNK_MS / Math.max(1, ms);
        long whole = Math.max(LEAST_CHUNK, Math.min(most, wanted)) >> 20 << 20;
        return (int) Math.min(whole, length * 2L);
    }

    private FutureTask<Chunk> prepare(Chunk chunk) {
        int length = (int) Math.min(chunkSize, left);
        left -= length;
        FutureTask<Chunk> task = new FutureTask<>(() -> fill(chunk, length));
        pool.execute(task);
        return task;
    }

    private Chunk fill(Chunk chunk, int length) throws IOException {
        if (chunk.data.length < length) {
            chunk.data = new byte[0];
            chunk.data = new byte[length];
        }
        chunk.length = 0;
        try {
            while (chunk.length < length) {
                int got = in.read(chunk.data, chunk.length, length - chunk.length);
                if (got < 0) {
                    throw new IOException("The file got shorter");
                }
                chunk.length += got;
            }
        } catch (IOException | RuntimeException e) {
            throw new Problems.PhoneProblem(Problems.PHONE_READ, e);
        }
        return chunk;
    }

    private static Chunk wait(FutureTask<Chunk> task) throws IOException {
        try {
            return task.get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException(e);
        } catch (ExecutionException e) {
            throw e.getCause() instanceof IOException ? (IOException) e.getCause()
                    : new Problems.PhoneProblem(Problems.PHONE_READ, e.getCause());
        }
    }

    void run() throws IOException {
        Chunk now = wait(prepare(new Chunk()));
        FutureTask<Chunk> next = left > 0 ? prepare(new Chunk()) : null;
        long at = 0;
        int tries = 0;
        try {
            while (watch.running() && !finished) {
                try {
                    long began = System.nanoTime();
                    RemoteFiles.Received got = send(now, at, tries > 0);
                    if (got == null) {
                        return;
                    }
                    if (got.name != null) {
                        at = size;
                        finished = true;
                    } else if (got.have == at + now.length && next != null) {
                        if (tries == 0) {
                            chunkSize = nextSize(now.length, (System.nanoTime() - began) / 1_000_000, most);
                        }
                        at = got.have;
                        Chunk free = now;
                        now = wait(next);
                        next = left > 0 ? prepare(free) : null;
                    } else {
                        throw new RemoteFiles.Refused(409, "failed");
                    }
                    tries = 0;
                    watch.movedTo(at);
                } catch (IOException e) {
                    watch.movedTo(at);
                    if (!watch.running()) {
                        return;
                    }
                    if (Problems.isFinal(e) || ++tries > MAX_TRIES) {
                        throw e;
                    }
                    watch.rest(Math.min(15000, 250L << tries));
                }
            }
        } finally {
            if (next != null) {
                try {
                    wait(next);
                } catch (IOException e) {
                    LimeLog.info("The rest of the phone file was not needed");
                }
            }
        }
    }

    private RemoteFiles.Received send(Chunk chunk, long at, boolean ask) throws IOException {
        if (ask) {
            RemoteFiles.Received got = files.uploaded(folder, name, id, size);
            if (got.name != null || got.have == at + chunk.length && chunk.length > 0) {
                return got;
            }
            if (got.have < at) {
                throw new RemoteFiles.Refused(409, "failed");
            }
        }
        if (!watch.running()) {
            return null;
        }
        started = true;
        return files.upload(folder, name, id, at, size, modified, chunk.data, chunk.length, bytes -> {
            if (!watch.running()) {
                throw new IOException("Cancelled");
            }
            watch.moved(bytes);
            watch.hold(bytes);
        });
    }
}
