package com.limelight.files;

import android.annotation.TargetApi;
import android.content.Context;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.ParcelFileDescriptor;
import android.os.ProxyFileDescriptorCallback;
import android.os.storage.StorageManager;
import android.system.ErrnoException;
import android.system.OsConstants;

import java.io.Closeable;
import java.io.EOFException;
import java.io.IOException;

public final class RemoteFile implements Closeable {
    private static final int PLAYER_BLOCK = 256 << 10;

    public final long size;
    private final RemoteBlocks blocks;

    private RemoteFile(RemoteFiles files, String path, int blockSize, long patienceMs) throws IOException {
        String tag;
        try (RemoteFiles.Part start = files.open(path, 0, 0, null)) {
            size = start.total;
            tag = start.tag;
        }
        blocks = new RemoteBlocks((from, length) -> {
            byte[] block = new byte[length];
            try (RemoteFiles.Part part = files.open(path, from, from + length - 1, tag)) {
                if (tag != null && !tag.equals(part.tag)) {
                    throw new RemoteFiles.Refused(409, RemoteFiles.CHANGED);
                }
                for (int at = 0; at < length; ) {
                    int got = part.stream.read(block, at, length - at);
                    if (got < 0) {
                        throw new EOFException();
                    }
                    at += got;
                }
            }
            return block;
        }, size, blockSize, patienceMs);
    }

    public static RemoteFile forPlayer(RemoteFiles files, String path, long patienceMs) throws IOException {
        return new RemoteFile(files, path, PLAYER_BLOCK, patienceMs);
    }

    public int read(long at, byte[] out, int start, int wanted) throws IOException {
        return blocks.some(at, out, start, wanted);
    }

    @Override
    public void close() {
        blocks.close();
    }

    @TargetApi(Build.VERSION_CODES.O)
    public static ParcelFileDescriptor descriptor(Context context, RemoteFiles files, String path) throws IOException {
        RemoteFile file = new RemoteFile(files, path, RemoteBlocks.BLOCK, 0);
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
                            return file.size;
                        }

                        @Override
                        public int onRead(long offset, int wanted, byte[] data) throws ErrnoException {
                            try {
                                return file.blocks.read(offset, data, wanted);
                            } catch (IOException e) {
                                throw new ErrnoException("read", OsConstants.EIO, e);
                            }
                        }

                        @Override
                        public void onRelease() {
                            file.close();
                            thread.quitSafely();
                            transfers.lend(-1);
                        }
                    }, new Handler(thread.getLooper()));
            open = true;
            return out;
        } finally {
            if (!open) {
                file.close();
                thread.quitSafely();
                transfers.lend(-1);
            }
        }
    }
}
