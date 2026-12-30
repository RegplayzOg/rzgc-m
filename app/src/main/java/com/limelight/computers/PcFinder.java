package com.limelight.computers;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import com.limelight.LimeLog;
import com.limelight.binding.PlatformBinding;
import com.limelight.nvstream.http.AddressBook;
import com.limelight.nvstream.http.ComputerDetails;
import com.limelight.nvstream.http.NvHTTP;
import com.limelight.nvstream.http.PairingManager;

import org.xmlpull.v1.XmlPullParserException;

import java.io.IOException;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorCompletionService;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class PcFinder {
    public interface Listener {
        void onFound(ComputerDetails.AddressTuple address, int httpsPort);

        void onGaveUp();
    }

    public interface Probe {
        int httpsPortOf(ComputerDetails.AddressTuple address) throws IOException;
    }

    private static final long PAUSE_MS = 600;
    private static final int GONE = -1;

    private final List<ComputerDetails.AddressTuple> addresses;
    private final Probe probe;
    private final long until;
    private final Listener listener;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService workers = Executors.newCachedThreadPool();
    private volatile boolean stopped;

    public PcFinder(List<ComputerDetails.AddressTuple> addresses, Probe probe, long until, Listener listener) {
        this.addresses = addresses;
        this.probe = probe;
        this.until = until;
        this.listener = listener;
    }

    public static PcFinder forPc(Context context, String uuid, ComputerDetails.AddressTuple last, X509Certificate cert,
                                 String uniqueId, long until, Listener listener) {
        Context app = context.getApplicationContext();
        Probe probe = address -> {
            try {
                ComputerDetails found = new NvHTTP(address, 0, uniqueId, cert,
                        PlatformBinding.getCryptoProvider(app)).getComputerDetails(false);
                boolean same = uuid == null || uuid.equalsIgnoreCase(found.uuid);
                return same && found.pairState == PairingManager.PairState.PAIRED ? found.httpsPort : GONE;
            } catch (XmlPullParserException e) {
                throw new IOException(e);
            }
        };
        return new PcFinder(knownAddresses(app, uuid, last), probe, until, listener);
    }

    private static List<ComputerDetails.AddressTuple> knownAddresses(Context context, String uuid,
                                                                     ComputerDetails.AddressTuple last) {
        Set<ComputerDetails.AddressTuple> known = new LinkedHashSet<>();
        known.add(last);
        if (uuid != null) {
            ComputerDatabaseManager database = new ComputerDatabaseManager(context);
            try {
                ComputerDetails saved = database.getComputerByUUID(uuid);
                if (saved != null) {
                    saved.collectAddresses();
                    for (AddressBook.Entry entry : saved.addresses.candidates(saved.routeChoice)) {
                        known.add(entry.address);
                    }
                }
            } finally {
                database.close();
            }
        }
        return new ArrayList<>(known);
    }

    public void start(long delayMs) {
        Thread thread = new Thread(() -> search(delayMs), "PcFinder");
        thread.setDaemon(true);
        thread.start();
    }

    public void stop() {
        stopped = true;
        workers.shutdownNow();
    }

    private void search(long delayMs) {
        try {
            Thread.sleep(delayMs);
            while (!stopped && SystemClock.elapsedRealtime() < until) {
                if (askAll()) {
                    return;
                }
                Thread.sleep(PAUSE_MS);
            }
            tell(listener::onGaveUp);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            workers.shutdownNow();
        }
    }

    private boolean askAll() throws InterruptedException {
        ExecutorCompletionService<Runnable> answers = new ExecutorCompletionService<>(workers);
        int asked = 0;
        for (ComputerDetails.AddressTuple address : addresses) {
            if (stopped) {
                return true;
            }
            answers.submit(() -> {
                int port = probe.httpsPortOf(address);
                return port == GONE ? null : () -> listener.onFound(address, port);
            });
            asked++;
        }
        for (int i = 0; i < asked; i++) {
            if (stopped) {
                return true;
            }
            try {
                Runnable found = answers.take().get();
                if (found != null) {
                    tell(found);
                    return true;
                }
            } catch (ExecutionException e) {
                LimeLog.info("Not back yet: " + e.getCause().getClass().getSimpleName());
            }
        }
        return false;
    }

    private void tell(Runnable news) {
        main.post(() -> {
            if (!stopped) {
                stopped = true;
                news.run();
            }
        });
    }
}
