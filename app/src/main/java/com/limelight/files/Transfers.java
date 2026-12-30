package com.limelight.files;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import com.limelight.LimeLog;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

public class Transfers {
    public interface Listener {
        void onTransfersChanged(Summary summary);
    }

    public static final class Summary {
        public int active;
        public int waiting;
        public int done;
        public int failed;
        public int total;
        public long moved;
        public long size;
        public long bytesPerSecond;
        public String current;
        public boolean uploading;
        public boolean downloading;
        public boolean slowed;
        public int lent;
        public String problem;

        public boolean isBusy() {
            return active + waiting > 0;
        }

        public int percent() {
            return size <= 0 ? 0 : (int) Math.min(100, moved * 100 / size);
        }
    }

    public static final String PREFS = "Files";
    public static final String PREF_FULL_SPEED = "full_speed_while_streaming";
    public static final long STREAMING_LIMIT = 4L << 20;

    private static final int LANES = 2;
    private static final int BUFFER = 64 << 10;
    private static final long SEGMENT = 64L << 20;
    private static final int MAX_DEPTH = 40;
    private static final int MAX_TRIES = 7;
    private static final long NOTICE_MS = 250;
    private static final long SPEED_WINDOW_MS = 3000;

    private static Transfers instance;
    private static volatile boolean streaming;

    private final Context context;
    private final PhoneStore store;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final List<Transfer> all = new ArrayList<>();
    private final List<Listener> listeners = new CopyOnWriteArrayList<>();
    private final Throttle throttle = new Throttle();
    private final SharedPreferences prefs;
    private int lanes;
    private boolean noticePosted;
    private long speedAt;
    private long speedMoved;
    private long speed;
    private long movedEver;
    private int lent;

    private final Runnable notice = new Runnable() {
        @Override
        public void run() {
            Summary summary;
            synchronized (Transfers.this) {
                noticePosted = false;
                summary = summary();
                if (summary.isBusy()) {
                    postNotice();
                }
            }
            for (Listener listener : listeners) {
                listener.onTransfersChanged(summary);
            }
        }
    };

    protected Transfers(Context context, PhoneStore store) {
        this.context = context.getApplicationContext();
        this.store = store;
        prefs = this.context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static synchronized Transfers get(Context context) {
        if (instance == null) {
            instance = new Transfers(context, new PhoneStore(context));
        }
        return instance;
    }

    public static void setStreaming(boolean on) {
        streaming = on;
    }

    public void addListener(Listener listener) {
        listeners.add(listener);
        listener.onTransfersChanged(summary());
    }

    public void removeListener(Listener listener) {
        listeners.remove(listener);
    }

    public synchronized List<Transfer> list() {
        return new ArrayList<>(all);
    }

    public void add(List<Transfer> transfers) {
        synchronized (this) {
            if (!isBusy()) {
                forgetFinished();
            }
            all.addAll(transfers);
            startLanes();
        }
        startService();
    }

    private void startLanes() {
        speed = 0;
        speedAt = SystemClock.elapsedRealtime();
        speedMoved = movedEver;
        while (lanes < LANES) {
            lanes++;
            new Thread(this::work, "Files").start();
        }
        postNotice();
    }

    public void lend(int by) {
        synchronized (this) {
            lent += by;
            postNotice();
        }
        if (by > 0) {
            startService();
        }
    }

    protected void startService() {
        Intent intent = new Intent(context, TransferService.class);
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent);
            } else {
                context.startService(intent);
            }
        } catch (IllegalStateException e) {
            LimeLog.warning("The transfer service did not start: " + e.getMessage());
        }
    }

    public synchronized void cancelAll() {
        for (Transfer transfer : all) {
            cancel(transfer);
        }
    }

    public synchronized void cancel(Transfer transfer) {
        if (!transfer.isOver()) {
            transfer.state = Transfer.State.CANCELLED;
            notifyAll();
            postNotice();
        }
    }

    public void retry(Transfer transfer) {
        synchronized (this) {
            int at = all.indexOf(transfer);
            if (at < 0 || transfer.state != Transfer.State.FAILED) {
                return;
            }
            all.set(at, transfer.again());
            startLanes();
        }
        startService();
    }

    public synchronized void forgetFinished() {
        for (int i = all.size() - 1; i >= 0; i--) {
            if (all.get(i).isOver()) {
                letGo(all.remove(i));
            }
        }
        postNotice();
    }

    public synchronized boolean isBusy() {
        for (Transfer transfer : all) {
            if (!transfer.isOver()) {
                return true;
            }
        }
        return false;
    }

    public synchronized Summary summary() {
        Summary out = new Summary();
        out.lent = lent;
        for (Transfer transfer : all) {
            if (transfer.kind == Transfer.Kind.FOLDER) {
                if (transfer.state == Transfer.State.RUNNING || transfer.state == Transfer.State.WAITING) {
                    out.waiting++;
                } else if (transfer.state == Transfer.State.FAILED) {
                    out.failed++;
                    out.problem = transfer.problem;
                }
                continue;
            }
            if (transfer.state == Transfer.State.CANCELLED) {
                continue;
            }
            out.total++;
            out.uploading |= transfer.kind == Transfer.Kind.UPLOAD;
            out.downloading |= transfer.kind == Transfer.Kind.DOWNLOAD;
            if (transfer.state != Transfer.State.FAILED) {
                out.size += transfer.getSize();
                out.moved += transfer.moved;
            }
            switch (transfer.state) {
                case RUNNING:
                    out.active++;
                    out.current = transfer.name;
                    break;
                case WAITING:
                    out.waiting++;
                    break;
                case DONE:
                    out.done++;
                    break;
                default:
                    out.failed++;
                    out.problem = transfer.problem;
                    break;
            }
        }
        long now = SystemClock.elapsedRealtime();
        if (now - speedAt >= SPEED_WINDOW_MS / (speed == 0 ? 4 : 1)) {
            speed = (movedEver - speedMoved) * 1000 / Math.max(1, now - speedAt);
            speedMoved = movedEver;
            speedAt = now;
        }
        out.bytesPerSecond = speed;
        out.slowed = limit() > 0 && out.isBusy();
        return out;
    }

    private void postNotice() {
        if (!noticePosted) {
            noticePosted = true;
            main.postDelayed(notice, NOTICE_MS);
        }
    }

    private long limit() {
        return streaming && !prefs.getBoolean(PREF_FULL_SPEED, false) ? STREAMING_LIMIT : 0;
    }

    private synchronized Transfer next() {
        for (Transfer transfer : all) {
            if (transfer.state == Transfer.State.WAITING) {
                transfer.state = Transfer.State.RUNNING;
                return transfer;
            }
        }
        lanes--;
        return null;
    }

    private void work() {
        for (Transfer transfer = next(); transfer != null; transfer = next()) {
            try {
                switch (transfer.kind) {
                    case FOLDER:
                        expand(transfer);
                        break;
                    case DOWNLOAD:
                        download(transfer);
                        break;
                    default:
                        upload(transfer);
                        break;
                }
                end(transfer, Transfer.State.DONE, null);
            } catch (IOException | RuntimeException e) {
                LimeLog.warning("A transfer stopped: " + e.getClass().getSimpleName() + " " + Problems.code(e));
                end(transfer, Transfer.State.FAILED, Problems.code(e));
            }
        }
    }

    private synchronized void end(Transfer transfer, Transfer.State state, String problem) {
        if (transfer.state == Transfer.State.RUNNING) {
            transfer.state = state;
            transfer.problem = problem;
        }
        postNotice();
    }

    private void letGo(Transfer transfer) {
        if (transfer.kind == Transfer.Kind.UPLOAD) {
            try {
                context.getContentResolver().releasePersistableUriPermission(transfer.source,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (SecurityException e) {
                LimeLog.info("The phone file was not kept open");
            }
        }
    }

    private boolean running(Transfer transfer) {
        return transfer.state == Transfer.State.RUNNING;
    }

    private synchronized void rest(Transfer transfer, long ms) {
        long end = SystemClock.elapsedRealtime() + ms;
        try {
            for (long left = ms; left > 0 && running(transfer); left = end - SystemClock.elapsedRealtime()) {
                wait(left);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private void hold(Transfer transfer, int bytes) {
        long wait = throttle.delay(bytes, limit(), SystemClock.elapsedRealtime());
        if (wait > 0) {
            rest(transfer, wait);
        }
    }

    private synchronized void moved(Transfer transfer, long by) {
        transfer.moved += by;
        movedEver += Math.max(0, by);
    }

    private synchronized void movedTo(Transfer transfer, long at) {
        transfer.moved = at;
    }

    private void pause(Transfer transfer, IOException problem, int tries) throws IOException {
        if (Problems.isFinal(problem) || tries > MAX_TRIES) {
            throw problem;
        }
        rest(transfer, Math.min(15000, 500L << tries));
    }

    private void expand(Transfer folder) throws IOException {
        RemoteFiles.Listing listing = null;
        for (int tries = 1; listing == null && running(folder); tries++) {
            try {
                listing = folder.pc.files(context).list(folder.remote);
            } catch (IOException e) {
                pause(folder, e, tries);
            }
        }
        if (listing == null) {
            return;
        }
        String inside = folder.phoneFolder.isEmpty() ? folder.name : folder.phoneFolder + "/" + folder.name;
        List<Transfer> found = new ArrayList<>();
        for (FileItem item : listing.items) {
            if (!item.link && (!item.isFolder || inside.split("/").length < MAX_DEPTH)) {
                found.add(Transfer.download(folder.pc, item, inside));
            }
        }
        synchronized (this) {
            if (running(folder)) {
                all.addAll(all.indexOf(folder) + 1, found);
            }
        }
    }

    private void download(Transfer transfer) throws IOException {
        if (transfer.getSize() > store.freeSpace()) {
            throw new Problems.PhoneProblem(Problems.PHONE_FULL, null);
        }
        PhoneStore.Target target = store.create(transfer.name, transfer.phoneFolder);
        boolean done = false;
        try {
            byte[] buffer = new byte[BUFFER];
            OutputStream out = target.stream();
            String tag = null;
            long at = 0;
            int tries = 0;
            boolean first = true;
            while (running(transfer) && (first || at < transfer.size)) {
                try (RemoteFiles.Part part = transfer.pc.files(context).open(transfer.remote, at, at + SEGMENT - 1, tag)) {
                    tag = part.tag;
                    transfer.size = part.total;
                    first = false;
                    int got;
                    while (running(transfer) && (got = part.stream.read(buffer)) > 0) {
                        save(out, buffer, got);
                        at += got;
                        tries = 0;
                        moved(transfer, got);
                        hold(transfer, got);
                    }
                } catch (IOException e) {
                    pause(transfer, e, ++tries);
                }
            }
            if (running(transfer)) {
                transfer.result = target.finish();
                done = true;
            }
        } finally {
            if (!done) {
                target.discard();
            }
        }
    }

    private static void save(OutputStream out, byte[] buffer, int length) throws IOException {
        try {
            out.write(buffer, 0, length);
        } catch (IOException e) {
            throw new Problems.PhoneProblem(Problems.PHONE_WRITE, e);
        }
    }

    protected InputStream read(Uri source) throws IOException {
        InputStream in = context.getContentResolver().openInputStream(source);
        if (in == null) {
            throw new IOException("Nothing to read");
        }
        return in;
    }

    private static int fill(InputStream in, byte[] buffer, long left) throws IOException {
        int wanted = (int) Math.min(buffer.length, left);
        int length = 0;
        try {
            while (length < wanted) {
                int got = in.read(buffer, length, wanted - length);
                if (got < 0) {
                    break;
                }
                length += got;
            }
        } catch (IOException e) {
            throw new Problems.PhoneProblem(Problems.PHONE_READ, e);
        }
        if (length == 0 && left > 0) {
            throw new Problems.PhoneProblem(Problems.PHONE_READ, null);
        }
        return length;
    }

    private long measure(Uri source) throws IOException {
        long size = 0;
        byte[] buffer = new byte[BUFFER];
        try (InputStream in = read(source)) {
            int got;
            while ((got = in.read(buffer)) > 0) {
                size += got;
            }
        }
        return size;
    }

    private void upload(Transfer transfer) throws IOException {
        String id = UUID.randomUUID().toString().replace("-", "");
        boolean started = false;
        boolean done = false;
        InputStream in = null;
        try {
            byte[] chunk;
            try {
                if (transfer.size < 0) {
                    transfer.size = measure(transfer.source);
                }
                in = read(transfer.source);
                chunk = new byte[(int) Math.min(RemoteFiles.CHUNK, Math.max(1, transfer.size))];
            } catch (IOException | RuntimeException e) {
                throw new Problems.PhoneProblem(Problems.PHONE_READ, e);
            }
            long at = 0;
            int length = fill(in, chunk, transfer.size);
            int tries = 0;
            while (running(transfer) && !done) {
                try {
                    RemoteFiles.Received got = null;
                    if (tries > 0) {
                        got = transfer.pc.files(context).uploaded(transfer.remote, transfer.name, id, transfer.size);
                        if (got.name == null && got.have < at) {
                            throw new RemoteFiles.Refused(409, "failed");
                        }
                    }
                    if (got == null || got.name == null && got.have != at + length) {
                        started = true;
                        got = transfer.pc.files(context).upload(transfer.remote, transfer.name, id, at, transfer.size,
                                transfer.modified, chunk, length, bytes -> {
                                    if (!running(transfer)) {
                                        throw new IOException("Cancelled");
                                    }
                                    moved(transfer, bytes);
                                    hold(transfer, bytes);
                                });
                    }
                    if (got.name != null) {
                        at = transfer.size;
                        done = true;
                    } else if (got.have == at + length) {
                        at = got.have;
                        length = fill(in, chunk, transfer.size - at);
                    } else {
                        throw new RemoteFiles.Refused(409, "failed");
                    }
                    tries = 0;
                    movedTo(transfer, at);
                } catch (IOException e) {
                    movedTo(transfer, at);
                    if (!running(transfer)) {
                        return;
                    }
                    pause(transfer, e, ++tries);
                }
            }
        } finally {
            if (in != null) {
                try {
                    in.close();
                } catch (IOException e) {
                    LimeLog.warning("Closing a sent file failed");
                }
            }
            if (started && !done) {
                try {
                    transfer.pc.files(context).dropUpload(transfer.remote, id);
                } catch (IOException e) {
                    LimeLog.warning("The unfinished upload stays on the PC for now");
                }
            }
        }
    }
}
