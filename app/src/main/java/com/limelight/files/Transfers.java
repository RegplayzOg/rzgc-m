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
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

public class Transfers {
    public interface Listener {
        void onTransfersChanged(Summary summary);
    }

    public interface StreamDelay {
        int milliseconds();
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
        public int playing;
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

    private static final String UNFINISHED = "FilesUnfinished";
    private static final long WEAK_PHONE = 160L << 20;
    private static final int LANES = Runtime.getRuntime().maxMemory() < WEAK_PHONE ? 4 : 6;
    private static final int LARGE_LANES = 2;
    private static final long SMALL = 2L << 20;
    private static final int BUFFER = 64 << 10;
    private static final int MAX_DEPTH = 40;
    private static final int MAX_TRIES = 8;
    private static final int MOST_STARTS = 5;
    private static final long NOTICE_MS = 250;
    private static final long SPEED_WINDOW_MS = 1000;
    private static final long DELAY_CHECK_MS = 1000;

    private static final SpeedLimit room = new SpeedLimit();
    private static final AtomicInteger covers = new AtomicInteger();
    private static Transfers instance;
    private static volatile boolean streaming;
    private static volatile StreamDelay streamDelay;
    private static volatile long speed;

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
    private long movedEver;
    private int lent;
    private int playing;
    private volatile long delayAt;
    private final Unfinished unfinished;
    private final ExecutorService pool = Executors.newCachedThreadPool();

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
        unfinished = new Unfinished(Notes.open(this.context, UNFINISHED));
        pool.execute(() -> unfinished.clean(System.currentTimeMillis(), store::forget));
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

    public static void coverStream(boolean on) {
        covers.addAndGet(on ? 1 : -1);
    }

    public static void setStreamDelay(StreamDelay delay) {
        streamDelay = delay;
    }

    public static void onStreamTrouble() {
        room.trouble(SystemClock.elapsedRealtime(), speed);
    }

    public static void setStreamPoor(boolean poor) {
        room.setPoor(poor);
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
                dropFinished(false);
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
        fillLanes();
        postNotice();
    }

    private void fillLanes() {
        while (lanes < LANES) {
            lanes++;
            new Thread(this::work, "Files").start();
        }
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

    public void lendToPlayer(int by) {
        synchronized (this) {
            playing += by;
        }
        lend(by);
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

    public void forgetFinished() {
        dropFinished(true);
    }

    private synchronized void dropFinished(boolean alsoParts) {
        for (int i = all.size() - 1; i >= 0; i--) {
            Transfer transfer = all.get(i);
            if (transfer.isOver()) {
                all.remove(i);
                letGo(transfer);
                if (alsoParts && transfer.kind == Transfer.Kind.DOWNLOAD && transfer.state == Transfer.State.FAILED) {
                    pool.execute(() -> dropPart(transfer));
                }
            }
        }
        postNotice();
    }

    private void dropPart(Transfer transfer) {
        Unfinished.Part part = unfinished.take(key(transfer), bootTime(), store::forget);
        if (part != null) {
            store.forget(part.mark);
        }
    }

    private static String key(Transfer transfer) {
        return Unfinished.key(transfer.pc.uuid, transfer.remote, transfer.phoneFolder);
    }

    private static long bootTime() {
        return System.currentTimeMillis() - SystemClock.elapsedRealtime();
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
        out.playing = playing;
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
        if (now - speedAt >= SPEED_WINDOW_MS) {
            long fresh = (movedEver - speedMoved) * 1000 / Math.max(1, now - speedAt);
            speed = speed == 0 ? fresh : (speed * 2 + fresh) / 3;
            speedMoved = movedEver;
            speedAt = now;
        }
        out.bytesPerSecond = speed;
        out.slowed = isLimited() && out.isBusy();
        return out;
    }

    private void postNotice() {
        if (!noticePosted) {
            noticePosted = true;
            main.postDelayed(notice, NOTICE_MS);
        }
    }

    private boolean isLimited() {
        return streaming && covers.get() <= 0 && !prefs.getBoolean(PREF_FULL_SPEED, false);
    }

    private long limit() {
        if (!isLimited()) {
            return 0;
        }
        long now = SystemClock.elapsedRealtime();
        StreamDelay delay = streamDelay;
        if (delay != null && now - delayAt >= DELAY_CHECK_MS) {
            delayAt = now;
            room.delay(now, speed, delay.milliseconds());
        }
        return room.get(now, speed);
    }

    private static boolean isLarge(Transfer transfer) {
        return transfer.kind != Transfer.Kind.FOLDER && (transfer.size < 0 || transfer.size >= SMALL);
    }

    private synchronized Transfer next() {
        int large = 0;
        for (Transfer transfer : all) {
            large += transfer.state == Transfer.State.RUNNING && isLarge(transfer) ? 1 : 0;
        }
        for (Transfer transfer : all) {
            if (transfer.state == Transfer.State.WAITING && (large < LARGE_LANES || !isLarge(transfer))) {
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
                LimeLog.warning("A transfer stopped: " + e.getClass().getSimpleName() + " " + Problems.code(e)
                        + (e.getCause() == null ? "" : " " + e.getCause().getClass().getSimpleName()));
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
        rest(transfer, Math.min(15000, 250L << tries));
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
                fillLanes();
            }
        }
    }

    private Download.Watch watch(Transfer transfer, String key, PhoneStore.Target target) {
        return new Download.Watch() {
            @Override
            public boolean running() {
                return Transfers.this.running(transfer);
            }

            @Override
            public void size(long total) {
                transfer.size = total;
            }

            @Override
            public void moved(int bytes) {
                Transfers.this.moved(transfer, bytes);
            }

            @Override
            public void hold(int bytes) {
                Transfers.this.hold(transfer, bytes);
            }

            @Override
            public void rest(long ms) {
                Transfers.this.rest(transfer, ms);
            }

            @Override
            public boolean limited() {
                return isLimited();
            }

            @Override
            public void kept(String tag, long total, Ranges done) {
                if (total >= SMALL && running()) {
                    unfinished.save(key, new Unfinished.Part(target.mark(), tag, done), System.currentTimeMillis(), bootTime());
                }
            }
        };
    }

    private void download(Transfer transfer) throws IOException {
        for (int starts = 1; running(transfer) && !fetch(transfer, starts < MOST_STARTS); starts++) {
            rest(transfer, 250L << starts);
        }
    }

    private boolean fetch(Transfer transfer, boolean mayStartOver) throws IOException {
        String key = key(transfer);
        Unfinished.Part part = unfinished.take(key, bootTime(), store::forget);
        PhoneStore.Target target = part == null ? null : store.reopen(part.mark, transfer.name, part.done.end());
        boolean again = target != null;
        Ranges done = again ? part.done : new Ranges();
        if (transfer.getSize() - done.total() > store.freeSpace()) {
            if (again) {
                target.discard();
            }
            throw new Problems.PhoneProblem(Problems.PHONE_FULL, null);
        }
        if (!again) {
            target = store.create(transfer.name, transfer.phoneFolder);
        }
        movedTo(transfer, done.total());
        boolean over = false;
        boolean keep = false;
        boolean changed = false;
        try {
            new Download(transfer.pc.files(context), transfer.remote, target, watch(transfer, key, target), pool, done,
                    again ? part.tag : null).run();
            if (running(transfer)) {
                transfer.result = target.finish();
                over = true;
            }
        } catch (IOException e) {
            changed = mayStartOver && Download.isChanged(e);
            keep = !Problems.isFinal(e);
            if (!changed) {
                throw e;
            }
        } finally {
            if (keep) {
                target.keep();
            } else {
                unfinished.forget(key);
                if (!over) {
                    target.discard();
                }
            }
        }
        return !changed;
    }

    protected InputStream read(Uri source) throws IOException {
        InputStream in = context.getContentResolver().openInputStream(source);
        if (in == null) {
            throw new IOException("Nothing to read");
        }
        return in;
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
        InputStream in;
        try {
            if (transfer.size < 0) {
                transfer.size = measure(transfer.source);
            }
            in = read(transfer.source);
        } catch (IOException | RuntimeException e) {
            throw new Problems.PhoneProblem(Problems.PHONE_READ, e);
        }
        int most = (int) Math.min(Upload.SERVER_MOST, Runtime.getRuntime().maxMemory() / 24);
        Upload upload = new Upload(transfer.pc.files(context), transfer.remote, transfer.name, id, transfer.size,
                transfer.modified, in, new Upload.Watch() {
                    @Override
                    public boolean running() {
                        return Transfers.this.running(transfer);
                    }

                    @Override
                    public void moved(int bytes) {
                        Transfers.this.moved(transfer, bytes);
                    }

                    @Override
                    public void movedTo(long at) {
                        Transfers.this.movedTo(transfer, at);
                    }

                    @Override
                    public void hold(int bytes) {
                        Transfers.this.hold(transfer, bytes);
                    }

                    @Override
                    public void rest(long ms) {
                        Transfers.this.rest(transfer, ms);
                    }
                }, pool, most);
        try {
            upload.run();
        } finally {
            try {
                in.close();
            } catch (IOException e) {
                LimeLog.warning("Closing a sent file failed");
            }
            if (upload.isStarted() && !upload.isFinished()) {
                try {
                    transfer.pc.files(context).dropUpload(transfer.remote, id);
                } catch (IOException e) {
                    LimeLog.warning("The unfinished upload stays on the PC for now");
                }
            }
        }
    }
}
