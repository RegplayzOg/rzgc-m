package com.limelight.files;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.Build;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;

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
            return RemoteFile.descriptor(getContext(), entry.pc.files(getContext()), entry.item.path());
        } catch (IOException e) {
            FileNotFoundException problem = new FileNotFoundException(Problems.text(e));
            problem.initCause(e);
            throw problem;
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
