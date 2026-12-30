package com.limelight.nvstream;

import com.limelight.LimeLog;

import java.io.IOException;

public final class StreamPace {
    public interface Sender {
        boolean send(boolean background) throws IOException;
    }

    private final Sender sender;
    private final Runnable unsupportedListener;
    private final long retryMs;
    private boolean wanted;
    private Boolean told = false;
    private boolean closed;
    private boolean unsupported;
    private Thread worker;

    public StreamPace(Sender sender, Runnable unsupportedListener, long retryMs) {
        this.sender = sender;
        this.unsupportedListener = unsupportedListener;
        this.retryMs = retryMs;
    }

    public synchronized void setBackground(boolean background) {
        wanted = background;
        if (closed || unsupported) {
            return;
        }
        if (worker == null) {
            worker = new Thread(this::run, "StreamPace");
            worker.setDaemon(true);
            worker.start();
        }
        notifyAll();
    }

    public synchronized boolean isUnsupported() {
        return unsupported;
    }

    public synchronized void close() {
        closed = true;
        notifyAll();
    }

    private void run() {
        while (true) {
            boolean next;
            synchronized (this) {
                if (closed || unsupported || Boolean.valueOf(wanted).equals(told)) {
                    worker = null;
                    return;
                }
                next = wanted;
            }
            boolean known = true;
            boolean failed = false;
            try {
                known = sender.send(next);
            } catch (IOException | RuntimeException e) {
                failed = true;
                LimeLog.warning("Stream pace not changed yet: " + e.getClass().getSimpleName());
            }
            synchronized (this) {
                if (failed) {
                    told = null;
                    pause();
                } else if (known) {
                    told = next;
                } else {
                    unsupported = true;
                }
            }
            if (!known && unsupportedListener != null) {
                unsupportedListener.run();
            }
        }
    }

    private void pause() {
        if (closed) {
            return;
        }
        try {
            wait(retryMs);
        } catch (InterruptedException e) {
            closed = true;
        }
    }
}
