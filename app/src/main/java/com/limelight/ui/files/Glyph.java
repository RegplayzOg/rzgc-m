package com.limelight.ui.files;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

import com.limelight.ui.keys.PanelStyle;

final class Glyph extends Drawable {
    static final String BACK = "p19,12,5,12|p11,6,5,12,11,18";
    static final String CLOSE = "p6,6,18,18|p18,6,6,18";
    static final String SEARCH = "o11,11,6|p15.5,15.5,20,20";
    static final String MORE = "d12,5,1.7|d12,12,1.7|d12,19,1.7";
    static final String PLUS = "p12,5,12,19|p5,12,19,12";
    static final String CHECK = "p5,12.5,10,17.5,19,7";
    static final String DOWNLOAD = "p12,4,12,15|p7,10.5,12,15.5,17,10.5|p5,20,19,20";
    static final String UPLOAD = "p12,16,12,5|p7,9.5,12,4.5,17,9.5|p5,20,19,20";
    static final String COPY = "r8,8,20,20,2|p16,4,6,4,4,6,4,16";
    static final String MOVE = "z3,6,9,6,11,8,21,8,21,19,3,19|p8,13.5,15.5,13.5|p13,11,15.5,13.5,13,16";
    static final String TRASH = "p4,7,20,7|p9,7,9,4,15,4,15,7|p6,7,7,20,17,20,18,7|p10,11,10,16|p14,11,14,16";
    static final String GRID = "r4,4,10,10,1|r14,4,20,10,1|r4,14,10,20,1|r14,14,20,20,1";
    static final String LIST = "p9,6,20,6|p9,12,20,12|p9,18,20,18|d5,6,1.3|d5,12,1.3|d5,18,1.3";
    static final String REFRESH = "a5,5,19,19,-30,-290|p18.5,3.5,18.5,8.5,13.5,8.5";
    static final String PC = "r3,4,21,16,2|p8,20,16,20|p12,16,12,20";
    static final String DRIVE = "r3,7,21,17,2|d17,12,1.3|p6.5,12,12,12";
    static final String DOCUMENTS = "z6,3,14,3,18,7,18,21,6,21|p9,11,15,11|p9,15,15,15";
    static final String PICTURES = "r3,5,21,19,2|d8,10,1.6|p4,17.5,10,12.5,13.5,15.5,17,11.5,20.5,15";
    static final String VIDEOS = "r3,5,21,19,2|z10,9,15.5,12,10,15";
    static final String MUSIC = "p9,17,9,5,19,4,19,15|o6.5,17,2.5|o16.5,15,2.5";
    static final String CLOUD = "a3,10,11,18,90,180|a7,6,17,16,190,150|a14,10,21,18,-90,180|p7,18,17.5,18";
    static final String FOLDER = "z3,6,9,6,11,8,21,8,21,19,3,19";
    static final String HOME = "p4,11,12,4,20,11|p6,10,6,20,18,20,18,10";
    static final String RETRY = REFRESH;

    private static final float UNITS = 24f;

    private final Path strokes = new Path();
    private final Path fills = new Path();
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int size;

    Glyph(Context context, String shape, int sizeDp, int color) {
        size = PanelStyle.dp(context, sizeDp);
        paint.setColor(color);
        paint.setStrokeWidth(1.9f);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        for (String part : shape.split("\\|")) {
            String[] text = part.substring(1).split(",");
            float[] n = new float[text.length];
            for (int i = 0; i < n.length; i++) {
                n[i] = Float.parseFloat(text[i]);
            }
            add(part.charAt(0), n);
        }
    }

    private void add(char kind, float[] n) {
        switch (kind) {
            case 'o':
                strokes.addCircle(n[0], n[1], n[2], Path.Direction.CW);
                break;
            case 'd':
                fills.addCircle(n[0], n[1], n[2], Path.Direction.CW);
                break;
            case 'r':
                strokes.addRoundRect(n[0], n[1], n[2], n[3], n[4], n[4], Path.Direction.CW);
                break;
            case 'a':
                strokes.addArc(new RectF(n[0], n[1], n[2], n[3]), n[4], n[5]);
                break;
            default:
                strokes.moveTo(n[0], n[1]);
                for (int i = 2; i < n.length; i += 2) {
                    strokes.lineTo(n[i], n[i + 1]);
                }
                if (kind == 'z') {
                    strokes.close();
                }
                break;
        }
    }

    @Override
    public void draw(Canvas canvas) {
        canvas.save();
        canvas.translate(getBounds().exactCenterX(), getBounds().exactCenterY());
        float scale = Math.min(getBounds().width(), getBounds().height()) / UNITS;
        canvas.scale(scale, scale);
        canvas.translate(-UNITS / 2, -UNITS / 2);
        paint.setStyle(Paint.Style.STROKE);
        canvas.drawPath(strokes, paint);
        paint.setStyle(Paint.Style.FILL);
        canvas.drawPath(fills, paint);
        canvas.restore();
    }

    @Override
    public int getIntrinsicWidth() {
        return size;
    }

    @Override
    public int getIntrinsicHeight() {
        return size;
    }

    @Override
    public void setAlpha(int alpha) {
        paint.setAlpha(alpha);
        invalidateSelf();
    }

    @Override
    public void setColorFilter(ColorFilter filter) {
        paint.setColorFilter(filter);
        invalidateSelf();
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
