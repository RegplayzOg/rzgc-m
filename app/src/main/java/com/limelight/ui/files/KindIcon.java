package com.limelight.ui.files;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;

import com.limelight.files.FileItem;
import com.limelight.files.FileKind;
import com.limelight.files.RemotePath;

import java.util.Locale;

public final class KindIcon extends Drawable {
    private static final int FOLDER_BACK = 0xFF5E5E5E;
    private static final int FOLDER_FRONT = 0xFF8C8C8C;
    private static final int PAPER = 0xFF2A2A2A;
    private static final int FOLD = 0xFF4A4A4A;
    private static final int WORDS = 0xFFD8D8D8;
    private static final int LINES = 0xFF5E5E5E;
    private static final float ROOM = 23;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final FileKind kind;
    private final String tag;

    public KindIcon(FileItem item) {
        this(item.kind(), item.isFolder ? "" : RemotePath.extension(item.name));
    }

    public KindIcon(FileKind kind, String extension) {
        this.kind = kind;
        tag = extension.length() > 4 ? "" : extension.toUpperCase(Locale.ROOT);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTypeface(Typeface.DEFAULT_BOLD);
    }

    @Override
    public void draw(Canvas canvas) {
        Rect box = getBounds();
        float side = Math.min(box.width(), box.height());
        canvas.save();
        canvas.translate(box.exactCenterX() - side / 2, box.exactCenterY() - side / 2);
        canvas.scale(side / 48f, side / 48f);
        if (kind == FileKind.FOLDER) {
            paint.setColor(FOLDER_BACK);
            canvas.drawRoundRect(5, 10, 24, 24, 3, 3, paint);
            canvas.drawRoundRect(5, 13, 43, 39, 3.5f, 3.5f, paint);
            paint.setColor(FOLDER_FRONT);
            canvas.drawRoundRect(5, 17, 43, 39, 3.5f, 3.5f, paint);
        } else {
            paint.setColor(PAPER);
            path.reset();
            path.moveTo(12, 5);
            path.lineTo(29, 5);
            path.lineTo(38, 14);
            path.lineTo(38, 43);
            path.lineTo(10, 43);
            path.lineTo(10, 7);
            path.quadTo(10, 5, 12, 5);
            path.close();
            canvas.drawPath(path, paint);
            paint.setColor(FOLD);
            path.reset();
            path.moveTo(29, 5);
            path.lineTo(38, 14);
            path.lineTo(29, 14);
            path.close();
            canvas.drawPath(path, paint);
            if (tag.isEmpty()) {
                paint.setColor(LINES);
                canvas.drawRoundRect(16, 27, 32, 29, 1, 1, paint);
                canvas.drawRoundRect(16, 33, 26, 35, 1, 1, paint);
            } else {
                paint.setColor(WORDS);
                float size = tag.length() > 3 ? 9 : 11;
                paint.setTextSize(size);
                float width = paint.measureText(tag);
                if (width > ROOM) {
                    size *= ROOM / width;
                    paint.setTextSize(size);
                }
                canvas.drawText(tag, 24, 31 + size * 0.36f, paint);
            }
        }
        canvas.restore();
    }

    @Override
    public void setAlpha(int alpha) {
        paint.setAlpha(alpha);
    }

    @Override
    public void setColorFilter(ColorFilter filter) {
        paint.setColorFilter(filter);
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
