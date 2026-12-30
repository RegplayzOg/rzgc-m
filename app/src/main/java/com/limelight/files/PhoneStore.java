package com.limelight.files;

import android.annotation.TargetApi;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.StatFs;
import android.provider.MediaStore;
import android.webkit.MimeTypeMap;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;

public class PhoneStore {
    public interface Target {
        OutputStream stream();

        Uri finish() throws IOException;

        void discard();
    }

    private final Context context;

    public PhoneStore(Context context) {
        this.context = context.getApplicationContext();
    }

    public static String mimeType(String name) {
        String type = MimeTypeMap.getSingleton().getMimeTypeFromExtension(RemotePath.extension(name));
        return type == null ? "application/octet-stream" : type;
    }

    public long freeSpace() {
        try {
            return new StatFs(Environment.getExternalStorageDirectory().getPath()).getAvailableBytes();
        } catch (IllegalArgumentException e) {
            return Long.MAX_VALUE;
        }
    }

    public Target create(String name, String folder) throws IOException {
        try {
            return Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q ? inMediaStore(name, folder) : inDownloads(name, folder);
        } catch (IOException | RuntimeException e) {
            throw new Problems.PhoneProblem(Problems.PHONE_WRITE, e);
        }
    }

    @TargetApi(Build.VERSION_CODES.Q)
    private Target inMediaStore(String name, String folder) throws IOException {
        final ContentResolver resolver = context.getContentResolver();
        ContentValues values = new ContentValues();
        values.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
        values.put(MediaStore.MediaColumns.MIME_TYPE, mimeType(name));
        values.put(MediaStore.MediaColumns.RELATIVE_PATH,
                Environment.DIRECTORY_DOWNLOADS + (folder.isEmpty() ? "" : "/" + folder));
        values.put(MediaStore.MediaColumns.IS_PENDING, 1);
        final Uri uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
        if (uri == null) {
            throw new IOException("No place for the file");
        }
        final OutputStream stream = resolver.openOutputStream(uri, "w");
        if (stream == null) {
            resolver.delete(uri, null, null);
            throw new IOException("The file did not open");
        }
        return new Target() {
            @Override
            public OutputStream stream() {
                return stream;
            }

            @Override
            public Uri finish() throws IOException {
                stream.close();
                ContentValues done = new ContentValues();
                done.put(MediaStore.MediaColumns.IS_PENDING, 0);
                resolver.update(uri, done, null, null);
                return uri;
            }

            @Override
            public void discard() {
                close(stream);
                resolver.delete(uri, null, null);
            }
        };
    }

    private Target inDownloads(String name, String folder) throws IOException {
        File root = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
        final File place = folder.isEmpty() ? root : new File(root, folder);
        if (!place.isDirectory() && !place.mkdirs() && !place.isDirectory()) {
            throw new IOException("The folder could not be made");
        }
        final File file = free(place, name);
        final OutputStream stream = new FileOutputStream(file);
        return new Target() {
            @Override
            public OutputStream stream() {
                return stream;
            }

            @Override
            public Uri finish() throws IOException {
                stream.close();
                MediaScannerConnection.scanFile(context, new String[]{file.getPath()}, null, null);
                return FileProvider.phoneFile(context, file);
            }

            @Override
            public void discard() {
                close(stream);
                file.delete();
            }
        };
    }

    static File free(File folder, String name) {
        File file = new File(folder, name);
        String extension = RemotePath.extension(name);
        String stem = extension.isEmpty() ? name : name.substring(0, name.length() - extension.length() - 1);
        String end = extension.isEmpty() ? "" : name.substring(stem.length());
        for (int i = 1; file.exists(); i++) {
            file = new File(folder, stem + " (" + i + ")" + end);
        }
        return file;
    }

    private static void close(OutputStream stream) {
        try {
            stream.close();
        } catch (IOException e) {
            e.printStackTrace();
        }
    }
}
