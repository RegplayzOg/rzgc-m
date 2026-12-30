package com.limelight.ui.files;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.widget.ImageView;

import com.limelight.files.FileItem;
import com.limelight.files.Problems;
import com.limelight.files.RemoteFiles;

import java.io.IOException;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;

final class Thumbs {
    interface Source {
        RemoteFiles files() throws IOException;
    }

    private static final int LANES = 3;

    private final Source source;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService lanes = Executors.newFixedThreadPool(LANES);
    private final Set<String> missing = Collections.synchronizedSet(new HashSet<>());
    private final LruCache<String, Bitmap> cache = new LruCache<String, Bitmap>(
            (int) Math.min(48 << 10, Runtime.getRuntime().maxMemory() / 1024 / 8)) {
        @Override
        protected int sizeOf(String key, Bitmap value) {
            return Math.max(1, value.getByteCount() / 1024);
        }
    };

    Thumbs(Source source) {
        this.source = source;
    }

    private static String key(FileItem item, int size) {
        return size + "|" + item.modified + "|" + item.size + "|" + item.path();
    }

    void show(ImageView view, FileItem item, int size) {
        String key = item.kind().hasPreview() && !item.onlineOnly ? key(item, size) : null;
        Bitmap known = key == null ? null : cache.get(key);
        if (known != null) {
            view.setTag(null);
            place(view, known);
            return;
        }
        view.setScaleType(ImageView.ScaleType.FIT_CENTER);
        view.setImageDrawable(new KindIcon(item));
        if (key == null || missing.contains(key)) {
            view.setTag(null);
            return;
        }
        if (key.equals(view.getTag())) {
            return;
        }
        view.setTag(key);
        try {
            lanes.execute(() -> load(view, item, size, key));
        } catch (RejectedExecutionException e) {
            view.setTag(null);
        }
    }

    Bitmap known(FileItem item, int size) {
        return cache.get(key(item, size));
    }

    private void load(ImageView view, FileItem item, int size, String key) {
        if (!key.equals(view.getTag())) {
            return;
        }
        Bitmap bitmap = cache.get(key);
        if (bitmap == null) {
            try {
                byte[] data = source.files().thumb(item.path(), size);
                bitmap = BitmapFactory.decodeByteArray(data, 0, data.length);
                if (bitmap == null) {
                    missing.add(key);
                    return;
                }
                cache.put(key, bitmap);
            } catch (IOException e) {
                if (Problems.isFinal(e)) {
                    missing.add(key);
                }
                main.post(() -> {
                    if (key.equals(view.getTag())) {
                        view.setTag(null);
                    }
                });
                return;
            }
        }
        Bitmap ready = bitmap;
        main.post(() -> {
            if (key.equals(view.getTag())) {
                view.setTag(null);
                place(view, ready);
            }
        });
    }

    private static void place(ImageView view, Bitmap bitmap) {
        view.setScaleType(ImageView.ScaleType.CENTER_CROP);
        view.setImageBitmap(bitmap);
    }

    void close() {
        lanes.shutdownNow();
    }
}
