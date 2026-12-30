package com.limelight.files;

import android.annotation.TargetApi;
import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.ParcelFileDescriptor;
import android.os.ProxyFileDescriptorCallback;
import android.os.storage.StorageManager;
import android.provider.OpenableColumns;
import android.system.ErrnoException;
import android.system.OsConstants;

import java.io.EOFException;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public class FileProvider extends ContentProvider {
    private static final class Entry {
        final File file;
        final PcLink pc;
        final FileItem item;

        Entry(File file, PcLink pc, FileItem item) {
            this.file = file;
            this.pc = pc;
            this.item = item;
        }

        String name() {
            return file != null ? file.getName() : item.name;
        }

        long size() {
            return file != null ? file.length() : item.size;
        }
    }

    private static final Map<String, Entry> entries = new HashMap<>();
    private static final Map<String, Uri> known = new HashMap<>();

    public static boolean canLend() {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.O;
    }

    static Uri phoneFile(Context context, File file) {
        return remember(context, file.getPath(), new Entry(file, null, null));
    }

    public static Uri pcFile(Context context, PcLink pc, FileItem item) {
        return remember(context, pc.uuid + "|" + item.path() + "|" + item.modified + "|" + item.size,
                new Entry(null, pc, item));
    }

    private static Uri remember(Context context, String key, Entry entry) {
        synchronized (entries) {
            Uri uri = known.get(key);
            if (uri == null) {
                String token = UUID.randomUUID().toString();
                uri = new Uri.Builder().scheme("content").authority("files." + context.getPackageName())
                        .appendPath(token).appendPath(entry.name()).build();
                known.put(key, uri);
                entries.put(token, entry);
            }
            return uri;
        }
    }

    private static Entry find(Uri uri) {
        synchronized (entries) {
            return uri.getPathSegments().isEmpty() ? null : entries.get(uri.getPathSegments().get(0));
        }
    }

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public String getType(Uri uri) {
        Entry entry = find(uri);
        return entry == null ? null : PhoneStore.mimeType(entry.name());
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] arguments, String order) {
        Entry entry = find(uri);
        String[] columns = projection != null ? projection : new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE};
        MatrixCursor cursor = new MatrixCursor(columns, 1);
        if (entry != null) {
            Object[] row = new Object[columns.length];
            for (int i = 0; i < columns.length; i++) {
                row[i] = OpenableColumns.DISPLAY_NAME.equals(columns[i]) ? entry.name()
                        : OpenableColumns.SIZE.equals(columns[i]) ? (Object) entry.size() : null;
            }
            cursor.addRow(row);
        }
        return cursor;
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        Entry entry = find(uri);
        if (entry == null || !"r".equals(mode)) {
            throw new FileNotFoundException("Not available");
        }
        if (entry.file != null) {
            return ParcelFileDescriptor.open(entry.file, ParcelFileDescriptor.MODE_READ_ONLY);
        }
        if (!canLend()) {
            throw new FileNotFoundException("Download it first");
        }
        try {
            return lend(entry);
        } catch (IOException e) {
            FileNotFoundException problem = new FileNotFoundException(Problems.text(e));
            problem.initCause(e);
            throw problem;
        }
    }

    @TargetApi(Build.VERSION_CODES.O)
    private ParcelFileDescriptor lend(Entry entry) throws IOException {
        Context context = getContext();
        String path = entry.item.path();
        RemoteFiles files = entry.pc.files(context);
        long size;
        String tag;
        try (RemoteFiles.Part start = files.open(path, 0, 0, null)) {
            size = start.total;
            tag = start.tag;
        }
        RemoteBlocks blocks = new RemoteBlocks((from, length) -> {
            byte[] block = new byte[length];
            try (RemoteFiles.Part part = files.open(path, from, from + length - 1, tag)) {
                for (int at = 0; at < length; ) {
                    int got = part.stream.read(block, at, length - at);
                    if (got < 0) {
                        throw new EOFException();
                    }
                    at += got;
                }
            }
            return block;
        }, size);
        HandlerThread thread = new HandlerThread("PC file");
        thread.start();
        Transfers transfers = Transfers.get(context);
        transfers.lend(1);
        boolean open = false;
        try {
            ParcelFileDescriptor out = context.getSystemService(StorageManager.class).openProxyFileDescriptor(
                    ParcelFileDescriptor.MODE_READ_ONLY, new ProxyFileDescriptorCallback() {
                        @Override
                        public long onGetSize() {
                            return size;
                        }

                        @Override
                        public int onRead(long offset, int wanted, byte[] data) throws ErrnoException {
                            try {
                                return blocks.read(offset, data, wanted);
                            } catch (IOException e) {
                                throw new ErrnoException("read", OsConstants.EIO, e);
                            }
                        }

                        @Override
                        public void onRelease() {
                            blocks.close();
                            thread.quitSafely();
                            transfers.lend(-1);
                        }
                    }, new Handler(thread.getLooper()));
            open = true;
            return out;
        } finally {
            if (!open) {
                blocks.close();
                thread.quitSafely();
                transfers.lend(-1);
            }
        }
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        throw new UnsupportedOperationException();
    }

    @Override
    public int delete(Uri uri, String selection, String[] arguments) {
        throw new UnsupportedOperationException();
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] arguments) {
        throw new UnsupportedOperationException();
    }
}
