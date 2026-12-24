package com.limelight.binding.clipboard;

import android.content.ClipData;
import android.content.ClipDescription;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.PersistableBundle;

import com.limelight.LimeLog;
import com.limelight.nvstream.clipboard.ClipboardSync;

public class AndroidClipboard implements ClipboardSync.LocalClipboard, ClipboardManager.OnPrimaryClipChangedListener {
    private static final String LABEL_PREFIX = "Moonlight clipboard sync ";
    private static final String PREFS_NAME = "ClipboardSync";
    private static final String EXTRA_SENSITIVE = "android.content.extra.IS_SENSITIVE";
    private static final long RETRY_MS = 200;

    private final ClipboardManager manager;
    private final SharedPreferences prefs;
    private final String hostId;
    private final String label;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable retry = new Runnable() {
        @Override
        public void run() {
            check(false);
        }
    };

    private ClipboardSync sync;
    private boolean focused;
    private boolean examined;
    private long lastStamp;

    public AndroidClipboard(Context context, String hostId) {
        Context app = context.getApplicationContext();
        this.manager = (ClipboardManager) app.getSystemService(Context.CLIPBOARD_SERVICE);
        this.prefs = app.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        this.hostId = String.valueOf(hostId);
        this.label = LABEL_PREFIX + this.hostId;
    }

    public static boolean isSensitive(ClipDescription description) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N || description == null) {
            return false;
        }
        PersistableBundle extras = description.getExtras();
        return extras != null && extras.getBoolean(EXTRA_SENSITIVE, false);
    }

    public void start(ClipboardSync sync, boolean hasFocus) {
        if (manager == null) {
            return;
        }
        this.sync = sync;
        focused = hasFocus;
        manager.addPrimaryClipChangedListener(this);
        check(true);
    }

    public void stop() {
        if (sync != null) {
            sync = null;
            handler.removeCallbacks(retry);
            manager.removePrimaryClipChangedListener(this);
        }
    }

    public void onFocusChanged(boolean hasFocus) {
        focused = hasFocus;
        if (sync != null && hasFocus) {
            sync.focusGained();
            check(true);
        }
    }

    @Override
    public void onPrimaryClipChanged() {
        check(true);
    }

    private void check(boolean mayRetry) {
        handler.removeCallbacks(retry);
        if (sync == null || !focused) {
            return;
        }
        ClipDescription description;
        try {
            description = manager.getPrimaryClipDescription();
        } catch (RuntimeException e) {
            LimeLog.warning("Clipboard is not readable: " + e.getClass().getName());
            return;
        }
        if (description == null) {
            if (mayRetry) {
                handler.postDelayed(retry, RETRY_MS);
            } else {
                examined = true;
                lastStamp = 0;
                sync.localEmpty();
            }
            return;
        }
        long stamp = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O ? description.getTimestamp() : 0;
        if (examined && stamp != 0 && stamp == lastStamp) {
            return;
        }
        boolean own = label.contentEquals(String.valueOf(description.getLabel()));
        if (examined && own) {
            lastStamp = stamp;
            return;
        }
        boolean synced = own || (stamp != 0 && stamp == prefs.getLong(hostId, 0));
        boolean usable = description.hasMimeType("text/*") && !isSensitive(description);
        boolean compare = stamp == 0 && examined && usable;
        long generation = synced || compare ? 0 : sync.beginLocalChange();
        CharSequence text = null;
        if (usable) {
            ClipData clip = null;
            try {
                clip = manager.getPrimaryClip();
            } catch (RuntimeException e) {
                LimeLog.warning("Clipboard is not readable: " + e.getClass().getName());
            }
            if (clip == null) {
                sync.localUnread(generation);
                if (mayRetry) {
                    handler.postDelayed(retry, RETRY_MS);
                }
                return;
            }
            text = clip.getItemCount() > 0 ? clip.getItemAt(0).getText() : null;
        }
        examined = true;
        lastStamp = stamp;
        if (text == null) {
            sync.localUnusable(generation);
        } else if (synced) {
            sync.localAlreadySynced(text);
        } else if (compare) {
            sync.localRechecked(text);
        } else {
            sync.localChanged(generation, text, stamp);
        }
    }

    @Override
    public boolean write(String text) {
        if (manager == null) {
            return false;
        }
        try {
            manager.setPrimaryClip(ClipData.newPlainText(label, text));
            return true;
        } catch (RuntimeException e) {
            LimeLog.warning("Clipboard is not writable: " + e.getClass().getName());
            return false;
        }
    }

    @Override
    public void synced(long mark) {
        if (mark != 0) {
            prefs.edit().putLong(hostId, mark).apply();
        }
    }
}
