package com.limelight.files;

import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;

final class Download {
    interface Place {
        void write(ByteBuffer data, long at) throws IOException;
    }

    interface Watch {
        boolean running();

        void size(long total);

        void moved(int bytes);

        void hold(int bytes);

        void rest(long ms);

        boolean limited();

        void kept(String tag, long total, Ranges done);
    }

    static final int BUFFER = 512 << 10;
    static final long LARGE = 16L << 20;
    static final int FIRST_LANES = 2;
    static final int MOST_LANES = 4;

    private static final long SEGMENT = 32L << 20;
    private static final long WORTH_SPLITTING = 4L << 20;
    private static final int READ = 64 << 10;
    private static final int SPARE_BUFFERS = 2;
    private static final int MAX_TRIES = 8;
    private static final long KEEP_MS = 3000;
    private static final long LOOK_MS = 100;

    private static final class Span {
        long at;
        long end;

        Span(long at, long end) {
            this.at = at;
            this.end = end;
        }
    }

    private static final class Chunk {
        final byte[] data;
        final int length;
        final long at;

        Chunk(byte[] data, int length, long at) {
            this.data = data;
            this.length = length;
            this.at = at;
        }
    }

    private final RemoteFiles files;
    private final String path;
    private final Place place;
    private final Watch watch;
    private final Executor pool;
    private final Ranges done;
    private final BlockingQueue<Chunk> full = new ArrayBlockingQueue<>(MOST_LANES + SPARE_BUFFERS);
    private final BlockingQueue<byte[]> spare = new ArrayBlockingQueue<>(MOST_LANES + SPARE_BUFFERS);
    private final Deque<Span> todo = new ArrayDeque<>();
    private final List<Span> active = new ArrayList<>();
    private String tag;
    private long total;
    private int buffers;
    private int lanes;
    private int leaving;
    private int wanted;
    private long moved;
    private boolean writing;
    private boolean read;
    private IOException failure;

    Download(RemoteFiles files, String path, Place place, Watch watch, Executor pool, Ranges done, String tag) {
        this.files = files;
        this.path = path;
        this.place = place;
        this.watch = watch;
        this.pool = pool;
        this.done = done;
        this.tag = tag;
    }

    void run() throws IOException {
        long from = done.missing(Long.MAX_VALUE, Long.MAX_VALUE).get(0)[0];
        RemoteFiles.Part first = first(from);
        if (first == null) {
            return;
        }
        for (long[] gap : done.missing(total, total > LARGE ? SEGMENT : Long.MAX_VALUE)) {
            todo.add(new Span(gap[0], gap[1]));
        }
        if (todo.isEmpty()) {
            first.close();
            return;
        }
        if (total <= BUFFER) {
            small(first);
            return;
        }
        LaneTuner tuner = new LaneTuner(total > LARGE ? FIRST_LANES : 1, total > LARGE ? MOST_LANES : 1);
        wanted = tuner.lanes();
        buffers = wanted + SPARE_BUFFERS;
        for (int i = 0; i < buffers; i++) {
            spare.add(new byte[BUFFER]);
        }
        writing = true;
        pool.execute(this::write);
        start(first);
        synchronized (this) {
            while (lanes > 0) {
                if (going() && total > LARGE && !watch.limited()) {
                    wanted = tuner.next(System.nanoTime() / 1_000_000, moved);
                }
                while (going() && lanes < wanted && (!todo.isEmpty() || worthHelping() != null)) {
                    if (buffers < wanted + SPARE_BUFFERS) {
                        buffers++;
                        spare.add(new byte[BUFFER]);
                    }
                    start(null);
                }
                look();
            }
            read = true;
            while (writing) {
                look();
            }
            if (failure != null) {
                throw failure;
            }
        }
        confirm();
    }

    private void confirm() throws IOException {
        for (int tries = 1; watch.running(); tries++) {
            try (RemoteFiles.Part same = open(0, 1)) {
                return;
            } catch (IOException e) {
                pause(e, tries);
            }
        }
    }

    static boolean isChanged(IOException problem) {
        return RemoteFiles.CHANGED.equals(Problems.code(problem));
    }

    private RemoteFiles.Part first(long from) throws IOException {
        for (int tries = 1; watch.running(); tries++) {
            try {
                RemoteFiles.Part part = files.open(path, from, from + SEGMENT - 1, tag);
                if (tag != null && !tag.equals(part.tag)) {
                    part.close();
                    throw new RemoteFiles.Refused(409, RemoteFiles.CHANGED);
                }
                tag = part.tag;
                total = part.total;
                watch.size(total);
                return part;
            } catch (IOException e) {
                pause(e, tries);
            }
        }
        return null;
    }

    private void small(RemoteFiles.Part first) throws IOException {
        byte[] data = new byte[(int) total];
        Span span = todo.poll();
        RemoteFiles.Part part = first;
        for (int tries = 0; span.at < span.end && watch.running(); ) {
            try (RemoteFiles.Part from = part != null ? part : open(span.at, span.end)) {
                part = null;
                while (span.at < span.end && watch.running()) {
                    int got = from.stream.read(data, (int) span.at, (int) (span.end - span.at));
                    if (got < 0) {
                        throw new EOFException();
                    }
                    span.at += got;
                    tries = 0;
                    watch.moved(got);
                    watch.hold(got);
                }
            } catch (IOException e) {
                pause(e, ++tries);
            }
        }
        if (watch.running()) {
            long[] gap = done.missing(total, total).get(0);
            save(ByteBuffer.wrap(data, (int) gap[0], (int) (gap[1] - gap[0])), gap[0]);
            done.add(gap[0], gap[1]);
        }
    }

    private void save(ByteBuffer data, long at) throws IOException {
        try {
            while (data.hasRemaining()) {
                place.write(data, at + data.position());
            }
        } catch (IOException e) {
            throw new Problems.PhoneProblem(Problems.PHONE_WRITE, e);
        }
    }

    private RemoteFiles.Part open(long from, long end) throws IOException {
        RemoteFiles.Part part = files.open(path, from, end - 1, tag);
        if (tag != null && !tag.equals(part.tag) || part.total != total) {
            part.close();
            throw new RemoteFiles.Refused(409, RemoteFiles.CHANGED);
        }
        return part;
    }

    private void pause(IOException problem, int tries) throws IOException {
        if (Problems.isFinal(problem) || tries > MAX_TRIES) {
            throw problem;
        }
        watch.rest(Math.min(15000, 250L << tries));
    }

    private synchronized boolean going() {
        return failure == null && watch.running();
    }

    private void look() {
        try {
            wait(LOOK_MS);
        } catch (InterruptedException e) {
            fail(new IOException(e));
        }
    }

    private synchronized void fail(IOException problem) {
        if (failure == null || isChanged(problem)) {
            failure = problem;
        }
        notifyAll();
    }

    private synchronized void start(RemoteFiles.Part opened) {
        lanes++;
        Span first = take();
        pool.execute(() -> {
            boolean left = false;
            try {
                left = lane(opened, first);
            } catch (IOException e) {
                fail(e);
            } catch (RuntimeException e) {
                fail(new IOException(e));
            }
            synchronized (this) {
                lanes--;
                leaving -= left ? 1 : 0;
                notifyAll();
            }
        });
    }

    private Span worthHelping() {
        Span best = null;
        for (Span span : active) {
            if (span.end - span.at > WORTH_SPLITTING && (best == null || span.end - span.at > best.end - best.at)) {
                best = span;
            }
        }
        return best;
    }

    private synchronized Span take() {
        if (failure != null) {
            return null;
        }
        Span out = todo.poll();
        if (out == null) {
            Span busy = worthHelping();
            if (busy == null) {
                return null;
            }
            long middle = busy.at + (busy.end - busy.at) / 2;
            out = new Span(middle, busy.end);
            busy.end = middle;
        }
        active.add(out);
        return out;
    }

    private synchronized int reserve(Span span) {
        int length = (int) Math.min(BUFFER, span.end - span.at);
        span.at += length;
        return length;
    }

    private synchronized boolean isTooMany(Span span) {
        if (lanes - leaving <= wanted) {
            return false;
        }
        leaving++;
        if (span.at < span.end) {
            todo.addFirst(new Span(span.at, span.end));
        }
        active.remove(span);
        return true;
    }

    private boolean lane(RemoteFiles.Part opened, Span first) throws IOException {
        RemoteFiles.Part ready = opened;
        try {
            for (Span span = first; span != null && going(); span = take()) {
                int[] tries = {0};
                while (going() && span.at < span.end) {
                    try (RemoteFiles.Part part = ready != null ? ready : open(span.at, span.end)) {
                        ready = null;
                        while (going() && span.at < span.end) {
                            fill(part.stream, span, tries);
                            if (isTooMany(span)) {
                                return true;
                            }
                        }
                    } catch (IOException e) {
                        pause(e, ++tries[0]);
                    }
                }
                synchronized (this) {
                    active.remove(span);
                }
            }
            return false;
        } finally {
            if (ready != null) {
                ready.close();
            }
        }
    }

    private byte[] spare() {
        try {
            byte[] data = null;
            while (data == null && going()) {
                data = spare.poll(LOOK_MS, TimeUnit.MILLISECONDS);
            }
            return data;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        }
    }

    private void fill(InputStream in, Span span, int[] tries) throws IOException {
        byte[] data = spare();
        if (data == null) {
            return;
        }
        long at = span.at;
        int length = reserve(span);
        int got = 0;
        IOException problem = null;
        try {
            while (got < length && going()) {
                int part = in.read(data, got, Math.min(READ, length - got));
                if (part < 0) {
                    throw new EOFException();
                }
                got += part;
                tries[0] = 0;
                synchronized (this) {
                    moved += part;
                }
                watch.moved(part);
                watch.hold(part);
            }
        } catch (IOException e) {
            problem = e;
        }
        if (got > 0) {
            full.add(new Chunk(data, got, at));
        } else {
            spare.add(data);
        }
        if (got < length) {
            synchronized (this) {
                span.at = at + got;
            }
        }
        if (problem != null) {
            throw problem;
        }
    }

    private void write() {
        long keptAt = System.nanoTime() / 1_000_000;
        try {
            while (true) {
                Chunk chunk = full.poll(LOOK_MS, TimeUnit.MILLISECONDS);
                if (chunk == null) {
                    synchronized (this) {
                        if (read && full.isEmpty()) {
                            break;
                        }
                    }
                    continue;
                }
                if (watch.running()) {
                    save(ByteBuffer.wrap(chunk.data, 0, chunk.length), chunk.at);
                    done.add(chunk.at, chunk.at + chunk.length);
                }
                spare.offer(chunk.data);
                long now = System.nanoTime() / 1_000_000;
                if (now - keptAt > KEEP_MS && tag != null) {
                    keptAt = now;
                    watch.kept(tag, total, done);
                }
            }
        } catch (IOException e) {
            fail(e);
            full.clear();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            fail(new IOException(e));
        } finally {
            synchronized (this) {
                if (tag != null) {
                    watch.kept(tag, total, done);
                }
                writing = false;
                notifyAll();
            }
        }
    }
}
