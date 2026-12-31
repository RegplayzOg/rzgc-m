package com.limelight.ui.files;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import com.limelight.LimeLog;
import com.limelight.files.PcLink;
import com.limelight.files.Problems;

import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;

public final class Errands implements Desk {
    private final Context context;
    private final PcLink pc;
    private final ExecutorService lanes;
    private final Handler main = new Handler(Looper.getMainLooper());
    private volatile boolean closed;

    public Errands(Context context, PcLink pc, int lanes) {
        this.context = context.getApplicationContext();
        this.pc = pc;
        this.lanes = Executors.newFixedThreadPool(lanes);
    }

    @Override
    public <T> void ask(Work<T> work, Then<T> done, Then<Exception> failed) {
        try {
            lanes.execute(() -> {
                try {
                    T value = work.run(pc.files(context));
                    tell(() -> done.done(value));
                } catch (IOException | RuntimeException e) {
                    LimeLog.warning("Files: " + e.getClass().getSimpleName() + " " + Problems.code(e));
                    tell(() -> failed.done(e));
                }
            });
        } catch (RejectedExecutionException e) {
            LimeLog.info("The file screen is already closed");
        }
    }

    private void tell(Runnable news) {
        main.post(() -> {
            if (!closed) {
                news.run();
            }
        });
    }

    public void close() {
        closed = true;
        lanes.shutdownNow();
    }
}
