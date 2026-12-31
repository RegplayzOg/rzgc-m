package com.limelight.files;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.DownloadManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;

import com.limelight.LimeLog;

public class TransferService extends Service implements Transfers.Listener {
    private static final String CHANNEL = "files";
    private static final String ACTION_CANCEL = "com.limelight.files.CANCEL";
    private static final int WORKING = 71;
    private static final int FINISHED = 72;

    private NotificationManager notifications;
    private PowerManager.WakeLock awake;
    private WifiManager.WifiLock wifi;
    private Transfers transfers;
    private boolean listening;

    @Override
    public void onCreate() {
        super.onCreate();
        transfers = Transfers.get(this);
        notifications = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(CHANNEL, "PC files", NotificationManager.IMPORTANCE_LOW);
            channel.setShowBadge(false);
            notifications.createNotificationChannel(channel);
        }
        awake = ((PowerManager) getSystemService(Context.POWER_SERVICE))
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "MoonlightKeys:files");
        awake.setReferenceCounted(false);
        wifi = ((WifiManager) getApplicationContext().getSystemService(Context.WIFI_SERVICE))
                .createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "MoonlightKeys:files");
        wifi.setReferenceCounted(false);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_CANCEL.equals(intent.getAction())) {
            transfers.cancelAll();
        }
        Notification notification = working(transfers.summary());
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(WORKING, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
            } else {
                startForeground(WORKING, notification);
            }
        } catch (IllegalStateException e) {
            LimeLog.warning("Transfers continue without a notification: " + e.getMessage());
        }
        if (!listening) {
            listening = true;
            notifications.cancel(FINISHED);
            transfers.addListener(this);
        }
        return START_NOT_STICKY;
    }

    @Override
    public void onTransfersChanged(Transfers.Summary summary) {
        if (summary.isBusy() || summary.lent > 0) {
            if (summary.isBusy() && !awake.isHeld()) {
                awake.acquire(6 * 60 * 60 * 1000L);
                wifi.acquire();
            }
            notifications.notify(WORKING, working(summary));
            return;
        }
        stop();
        if (summary.done + summary.failed > 0) {
            notifications.notify(FINISHED, finished(summary));
        }
    }

    private void stop() {
        if (listening) {
            listening = false;
            transfers.removeListener(this);
        }
        stopForeground(true);
        stopSelf();
    }

    @Override
    public void onTimeout(int startId, int type) {
        stop();
    }

    @Override
    public void onDestroy() {
        transfers.removeListener(this);
        if (awake.isHeld()) {
            awake.release();
        }
        if (wifi.isHeld()) {
            wifi.release();
        }
        super.onDestroy();
    }

    private Notification.Builder builder() {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.O ? new Notification.Builder(this, CHANNEL)
                : new Notification.Builder(this).setPriority(Notification.PRIORITY_LOW);
    }

    private static int immutable() {
        return PendingIntent.FLAG_UPDATE_CURRENT
                | (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M ? PendingIntent.FLAG_IMMUTABLE : 0);
    }

    private Notification working(Transfers.Summary summary) {
        Notification.Builder builder = builder().setOngoing(true).setOnlyAlertOnce(true);
        if (!summary.isBusy()) {
            return builder.setSmallIcon(android.R.drawable.stat_sys_download_done)
                    .setContentTitle(summary.playing > 0 ? "Playing a video from your PC"
                            : summary.lent > 0 ? "A file from your PC is open" : "PC files")
                    .build();
        }
        PendingIntent cancel = PendingIntent.getService(this, 0,
                new Intent(this, TransferService.class).setAction(ACTION_CANCEL), immutable());
        return builder.setSmallIcon(summary.uploading && !summary.downloading
                        ? android.R.drawable.stat_sys_upload : android.R.drawable.stat_sys_download)
                .setContentTitle(TransferText.title(summary))
                .setContentText(TransferText.detail(summary))
                .setProgress(100, summary.percent(), summary.size <= 0)
                .addAction(new Notification.Action.Builder(0, "Cancel", cancel).build())
                .build();
    }

    private Notification finished(Transfers.Summary summary) {
        Notification.Builder builder = builder().setSmallIcon(android.R.drawable.stat_sys_download_done)
                .setContentTitle(TransferText.title(summary)).setAutoCancel(true);
        if (summary.failed > 0) {
            builder.setContentText(Problems.text(summary.problem == null ? "" : summary.problem));
        }
        if (summary.downloading && summary.done > 0) {
            Intent show = new Intent(DownloadManager.ACTION_VIEW_DOWNLOADS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            builder.setContentIntent(PendingIntent.getActivity(this, 1, show, immutable()));
        }
        return builder.build();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
