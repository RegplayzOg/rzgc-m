package com.limelight.ui.files.picture;

import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.ImageDecoder;
import android.graphics.Matrix;
import android.graphics.drawable.AnimatedImageDrawable;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.media.ExifInterface;
import android.os.Build;

import com.limelight.files.FileItem;
import com.limelight.files.FileKind;
import com.limelight.files.RemoteFiles;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.LinkedHashMap;
import java.util.Map;

final class PictureLoader {
    static final class Picture {
        final Drawable drawable;
        final boolean fromPc;
        final boolean whole;

        Picture(Drawable drawable, boolean fromPc, boolean whole) {
            this.drawable = drawable;
            this.fromPc = fromPc;
            this.whole = whole;
        }
    }

    static final class BadPicture extends IOException {
        private static final long serialVersionUID = 1L;

        BadPicture(Throwable cause) {
            super(cause);
        }
    }

    static final int LARGEST_SIDE = 4096;

    private static final long LIMIT = 64L << 20;
    private static final int FROM_PC = 1024;

    private final Resources resources;
    private final long room = Math.min(32L << 20, Runtime.getRuntime().maxMemory() / 6);
    private final Map<String, byte[]> kept = new LinkedHashMap<>(8, 0.75f, true);
    private long keptBytes;

    PictureLoader(Resources resources) {
        this.resources = resources;
    }

    Picture load(RemoteFiles files, FileItem item, int side) throws IOException {
        IOException problem = null;
        if (FileKind.isViewablePicture(item.name) && item.size <= LIMIT) {
            try {
                return decode(bytes(files, item), side);
            } catch (BadPicture e) {
                problem = e;
            }
        }
        try {
            byte[] data = files.thumb(item.path(), FROM_PC);
            Bitmap bitmap = BitmapFactory.decodeByteArray(data, 0, data.length);
            if (bitmap != null) {
                return new Picture(new BitmapDrawable(resources, bitmap), true, true);
            }
        } catch (RemoteFiles.Refused e) {
            if (!e.code.equals("no_thumb")) {
                throw e;
            }
        }
        throw problem == null ? new BadPicture(null) : problem;
    }

    private byte[] bytes(RemoteFiles files, FileItem item) throws IOException {
        String key = item.path() + "|" + item.modified;
        synchronized (kept) {
            byte[] known = kept.get(key);
            if (known != null) {
                return known;
            }
        }
        ByteArrayOutputStream data = new ByteArrayOutputStream((int) Math.max(1024, Math.min(LIMIT, item.size)));
        try (RemoteFiles.Part part = files.open(item.path(), 0, -1, null)) {
            byte[] buffer = new byte[64 << 10];
            int got;
            while ((got = part.stream.read(buffer)) > 0 && data.size() <= LIMIT) {
                data.write(buffer, 0, got);
            }
        } catch (OutOfMemoryError e) {
            throw new BadPicture(e);
        }
        byte[] out = data.toByteArray();
        synchronized (kept) {
            if (out.length < room && kept.put(key, out) == null) {
                keptBytes += out.length;
            }
            while (keptBytes > room) {
                String oldest = kept.keySet().iterator().next();
                keptBytes -= kept.remove(oldest).length;
            }
        }
        return out;
    }

    private static int sample(int width, int height, int side) {
        int sample = 1;
        while (Math.max(width, height) / (sample * 2) >= side || Math.max(width, height) / sample > LARGEST_SIDE) {
            sample *= 2;
        }
        return sample;
    }

    private Picture decode(byte[] bytes, int side) throws BadPicture {
        try {
            int[] sample = {1};
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                Drawable drawable = ImageDecoder.decodeDrawable(ImageDecoder.createSource(ByteBuffer.wrap(bytes)), (decoder, info, source) -> {
                    sample[0] = sample(info.getSize().getWidth(), info.getSize().getHeight(), side);
                    decoder.setTargetSampleSize(sample[0]);
                });
                return new Picture(drawable, false, sample[0] == 1 || drawable instanceof AnimatedImageDrawable);
            }
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(bytes, 0, bytes.length, options);
            options.inSampleSize = sample(options.outWidth, options.outHeight, side);
            options.inJustDecodeBounds = false;
            Bitmap bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.length, options);
            if (bitmap == null) {
                throw new BadPicture(null);
            }
            return new Picture(new BitmapDrawable(resources, upright(bitmap, bytes)), false, options.inSampleSize == 1);
        } catch (BadPicture e) {
            throw e;
        } catch (IOException | OutOfMemoryError e) {
            throw new BadPicture(e);
        }
    }

    private static Bitmap upright(Bitmap bitmap, byte[] bytes) throws IOException {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) {
            return bitmap;
        }
        int turn = new ExifInterface(new ByteArrayInputStream(bytes))
                .getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
        int degrees = turn == ExifInterface.ORIENTATION_ROTATE_90 ? 90 : turn == ExifInterface.ORIENTATION_ROTATE_180 ? 180
                : turn == ExifInterface.ORIENTATION_ROTATE_270 ? 270 : 0;
        if (degrees == 0) {
            return bitmap;
        }
        Matrix matrix = new Matrix();
        matrix.setRotate(degrees);
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.getWidth(), bitmap.getHeight(), matrix, true);
    }
}
