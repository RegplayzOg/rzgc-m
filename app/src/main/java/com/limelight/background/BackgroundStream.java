package com.limelight.background;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;

import com.limelight.LimeLog;
import com.limelight.R;

public class BackgroundStream extends Service {
    public interface Owner {
        void onBackgroundLimit();

        void onBackgroundDisconnect();
    }

    public static final long NO_LIMIT = -1;

    private static final String CHANNEL = "stream";
    private static final String ACTION_DISCONNECT = "com.limelight.background.DISCONNECT";
    private static final int NOTICE = 73;

    private static Owner owner;
    private static Intent wayBack;
    private static String pcName;
    private static long limitMs;
    private static BackgroundStream shown;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable limitReached = () -> {
        if (owner != null) {
            owner.onBackgroundLimit();
        }
    };
    private PowerManager.WakeLock awake;

    public static void begin(Context context, Owner newOwner, Intent back, String name, long limit) {
        owner = newOwner;
        wayBack = back;
        pcName = name;
        limitMs = limit;
        Intent start = new Intent(context, BackgroundStream.class);
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(start);
            } else {
                context.startService(start);
            }
        } catch (IllegalStateException | SecurityException e) {
            LimeLog.warning("The stream stays connected without a notification: " + e.getMessage());
        }
    }

    public static void end(Context context, Owner oldOwner) {
        if (owner != oldOwner) {
            return;
        }
        owner = null;
        wayBack = null;
        if (shown != null) {
            context.stopService(new Intent(context, BackgroundStream.class));
        }
    }

    public static void shorten(Owner sameOwner, long limit) {
        if (owner != sameOwner || limitMs != NO_LIMIT && limitMs <= limit) {
            return;
        }
        limitMs = limit;
        if (shown != null) {
            shown.startLimit();
        }
    }

    public static Intent wayBack() {
        return owner == null || wayBack == null ? null : new Intent(wayBack);
    }

    @Override
    public void onCreate() {
        super.onCreate();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(CHANNEL,
                    getString(R.string.background_channel), NotificationManager.IMPORTANCE_LOW);
            channel.setShowBadge(false);
            ((NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE)).createNotificationChannel(channel);
        }
        awake = ((PowerManager) getSystemService(Context.POWER_SERVICE))
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "MoonlightKeys:background");
        awake.setReferenceCounted(false);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_DISCONNECT.equals(intent.getAction())) {
            if (owner != null) {
                owner.onBackgroundDisconnect();
            } else {
                stopSelf();
            }
            return START_NOT_STICKY;
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(NOTICE, notice(), ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE);
            } else {
                startForeground(NOTICE, notice());
            }
        } catch (IllegalStateException | SecurityException e) {
            LimeLog.warning("The stream stays connected without a notification: " + e.getMessage());
        }
        shown = this;
        if (owner == null) {
            stopSelf();
            return START_NOT_STICKY;
        }
        startLimit();
        return START_NOT_STICKY;
    }

    private void startLimit() {
        handler.removeCallbacks(limitReached);
        if (limitMs == NO_LIMIT) {
            awake.acquire();
            return;
        }
        awake.acquire(limitMs + 10000);
        handler.postDelayed(limitReached, limitMs);
    }

    private Notification notice() {
        int immutable = PendingIntent.FLAG_UPDATE_CURRENT
                | (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M ? PendingIntent.FLAG_IMMUTABLE : 0);
        Notification.Builder builder = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? new Notification.Builder(this, CHANNEL)
                : new Notification.Builder(this).setPriority(Notification.PRIORITY_LOW);
        builder.setSmallIcon(R.drawable.ic_computer)
                .setContentTitle(getString(R.string.background_title, pcName == null ? "PC" : pcName))
                .setContentText(getString(R.string.background_text))
                .setOngoing(true)
                .setShowWhen(false);
        if (wayBack != null) {
            builder.setContentIntent(PendingIntent.getActivity(this, 0, new Intent(wayBack), immutable));
        }
        PendingIntent disconnect = PendingIntent.getService(this, 1,
                new Intent(this, BackgroundStream.class).setAction(ACTION_DISCONNECT), immutable);
        builder.addAction(new Notification.Action.Builder(0, getString(R.string.background_disconnect), disconnect).build());
        return builder.build();
    }

    @Override
    public void onTaskRemoved(Intent rootIntent) {
        if (owner != null) {
            owner.onBackgroundDisconnect();
        }
        stopSelf();
    }

    @Override
    public void onDestroy() {
        handler.removeCallbacks(limitReached);
        if (awake.isHeld()) {
            awake.release();
        }
        if (shown == this) {
            shown = null;
        }
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
