package com.limelight.files;

import android.annotation.TargetApi;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.ParcelFileDescriptor;
import android.os.StatFs;
import android.provider.MediaStore;
import android.webkit.MimeTypeMap;

import com.limelight.LimeLog;

import java.io.Closeable;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;

public class PhoneStore {
    public interface Target extends Download.Place {
        String mark();

        Uri finish() throws IOException;

        void keep();

        void discard();
    }

    private static final String PART = ".part";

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

    public Target reopen(String mark, String name, long least) {
        Target target = null;
        try {
            if (mark.startsWith("content:")) {
                target = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q ? new SharedTarget(Uri.parse(mark), least) : null;
            } else if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q && new File(mark).length() >= least) {
                target = new FileTarget(new File(mark), name);
            }
        } catch (IOException | RuntimeException e) {
            LimeLog.info("The unfinished download is gone: " + e.getClass().getSimpleName());
        }
        return target;
    }

    public void forget(String mark) {
        try {
            if (mark.startsWith("content:")) {
                context.getContentResolver().delete(Uri.parse(mark), null, null);
            } else {
                new File(mark).delete();
            }
        } catch (RuntimeException e) {
            LimeLog.info("The unfinished download was already gone: " + e.getClass().getSimpleName());
        }
    }

    @TargetApi(Build.VERSION_CODES.Q)
    private Target inMediaStore(String name, String folder) throws IOException {
        ContentResolver resolver = context.getContentResolver();
        ContentValues values = new ContentValues();
        values.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
        values.put(MediaStore.MediaColumns.MIME_TYPE, mimeType(name));
        values.put(MediaStore.MediaColumns.RELATIVE_PATH,
                Environment.DIRECTORY_DOWNLOADS + (folder.isEmpty() ? "" : "/" + folder));
        values.put(MediaStore.MediaColumns.IS_PENDING, 1);
        Uri uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
        if (uri == null) {
            throw new IOException("No place for the file");
        }
        boolean open = false;
        try {
            Target target = new SharedTarget(uri, 0);
            open = true;
            return target;
        } finally {
            if (!open) {
                resolver.delete(uri, null, null);
            }
        }
    }

    private Target inDownloads(String name, String folder) throws IOException {
        File root = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
        File place = folder.isEmpty() ? root : new File(root, folder);
        if (!place.isDirectory() && !place.mkdirs() && !place.isDirectory()) {
            throw new IOException("The folder could not be made");
        }
        synchronized (PhoneStore.class) {
            File file = free(place, name + PART);
            if (!file.createNewFile()) {
                throw new IOException("The file could not be made");
            }
            return new FileTarget(file, name);
        }
    }

    @TargetApi(Build.VERSION_CODES.Q)
    private final class SharedTarget implements Target {
        private final Uri uri;
        private final ParcelFileDescriptor file;
        private final FileOutputStream stream;
        private final FileChannel channel;

        SharedTarget(Uri uri, long least) throws IOException {
            this.uri = uri;
            file = context.getContentResolver().openFileDescriptor(uri, "rw");
            if (file == null) {
                throw new IOException("The file did not open");
            }
            stream = new FileOutputStream(file.getFileDescriptor());
            channel = stream.getChannel();
            if (channel.size() < least) {
                close(channel);
                close(file);
                throw new IOException("The file is shorter than expected");
            }
        }

        @Override
        public void write(ByteBuffer data, long at) throws IOException {
            channel.write(data, at);
        }

        @Override
        public String mark() {
            return uri.toString();
        }

        @Override
        public Uri finish() throws IOException {
            stream.close();
            file.close();
            ContentValues done = new ContentValues();
            done.put(MediaStore.MediaColumns.IS_PENDING, 0);
            context.getContentResolver().update(uri, done, null, null);
            return uri;
        }

        @Override
        public void keep() {
            close(channel);
            close(file);
        }

        @Override
        public void discard() {
            keep();
            context.getContentResolver().delete(uri, null, null);
        }
    }

    private final class FileTarget implements Target {
        private final File part;
        private final String name;
        private final RandomAccessFile file;
        private final FileChannel channel;

        FileTarget(File part, String name) throws IOException {
            this.part = part;
            this.name = name;
            file = new RandomAccessFile(part, "rw");
            channel = file.getChannel();
        }

        @Override
        public void write(ByteBuffer data, long at) throws IOException {
            channel.write(data, at);
        }

        @Override
        public String mark() {
            return part.getPath();
        }

        @Override
        public Uri finish() throws IOException {
            file.close();
            File whole;
            synchronized (PhoneStore.class) {
                whole = free(part.getParentFile(), name);
                if (!part.renameTo(whole)) {
                    throw new Problems.PhoneProblem(Problems.PHONE_WRITE, null);
                }
            }
            MediaScannerConnection.scanFile(context, new String[]{whole.getPath()}, null, null);
            return FileProvider.phoneFile(context, whole);
        }

        @Override
        public void keep() {
            close(file);
        }

        @Override
        public void discard() {
            keep();
            part.delete();
        }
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

    private static void close(Closeable file) {
        try {
            file.close();
        } catch (IOException e) {
            LimeLog.warning("Closing a phone file failed: " + e.getMessage());
        }
    }
}
