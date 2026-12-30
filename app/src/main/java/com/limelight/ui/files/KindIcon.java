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
import com.limelight.ui.keys.PanelStyle;

import java.util.Locale;

final class KindIcon extends Drawable {
    private static final int PAPER = 0xFFE3E8EF;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final FileKind kind;
    private final String tag;

    KindIcon(FileItem item) {
        this(item.kind(), item.isFolder ? "" : RemotePath.extension(item.name));
    }

    KindIcon(FileKind kind, String extension) {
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
            paint.setColor(PanelStyle.blend(kind.color, 0xFF000000, 0.25f));
            canvas.drawRoundRect(5, 10, 24, 24, 3, 3, paint);
            canvas.drawRoundRect(5, 13, 43, 39, 3.5f, 3.5f, paint);
            paint.setColor(kind.color);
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
            paint.setColor(0xFFB4C0E0);
            path.reset();
            path.moveTo(29, 5);
            path.lineTo(38, 14);
            path.lineTo(29, 14);
            path.close();
            canvas.drawPath(path, paint);
            paint.setColor(kind.color);
            canvas.drawRoundRect(6, 23, 42, 37, 2.5f, 2.5f, paint);
            if (!tag.isEmpty()) {
                paint.setColor(0xFFFFFFFF);
                paint.setTextSize(tag.length() > 3 ? 11 : 12.5f);
                canvas.drawText(tag, 24, 34.3f, paint);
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
