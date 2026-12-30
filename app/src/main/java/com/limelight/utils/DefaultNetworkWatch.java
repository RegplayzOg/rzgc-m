package com.limelight.utils;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.os.Build;
import android.os.SystemClock;

public final class DefaultNetworkWatch {
    private static final long SETTLE_MS = 1000;

    private final ConnectivityManager manager;
    private ConnectivityManager.NetworkCallback callback;
    private Network known;
    private Network current;
    private long movedAt;

    public DefaultNetworkWatch(Context context) {
        manager = (ConnectivityManager) context.getApplicationContext().getSystemService(Context.CONNECTIVITY_SERVICE);
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) {
            return;
        }
        callback = new ConnectivityManager.NetworkCallback() {
            @Override
            public void onAvailable(Network network) {
                onNetwork(network);
            }
        };
        try {
            manager.registerDefaultNetworkCallback(callback);
        } catch (RuntimeException e) {
            callback = null;
        }
    }

    private synchronized void onNetwork(Network network) {
        current = network;
        movedAt = SystemClock.elapsedRealtime();
        if (known == null) {
            known = network;
        }
    }

    public synchronized void settle(long lastFrameAt) {
        if (lastFrameAt - movedAt > SETTLE_MS) {
            known = current;
        }
    }

    public synchronized boolean hasMovedFor(long ms) {
        return known != null && !known.equals(current) && SystemClock.elapsedRealtime() - movedAt > ms;
    }

    public void stop() {
        if (callback != null) {
            manager.unregisterNetworkCallback(callback);
            callback = null;
        }
    }
}
