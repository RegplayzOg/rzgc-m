package com.limelight.ui.files;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;

import com.limelight.ui.keys.PanelStyle;

public final class Glyph extends Drawable {
    public static final String BACK = "p19,12,5,12|p11,6,5,12,11,18";
    public static final String CLOSE = "p6,6,18,18|p18,6,6,18";
    public static final String SEARCH = "o11,11,6|p15.5,15.5,20,20";
    public static final String MORE = "d12,5,1.7|d12,12,1.7|d12,19,1.7";
    public static final String PLUS = "p12,5,12,19|p5,12,19,12";
    public static final String CHECK = "p5,12.5,10,17.5,19,7";
    public static final String DOWNLOAD = "p12,4,12,15|p7,10.5,12,15.5,17,10.5|p5,20,19,20";
    public static final String UPLOAD = "p12,16,12,5|p7,9.5,12,4.5,17,9.5|p5,20,19,20";
    public static final String COPY = "r8,8,20,20,2|p16,4,6,4,4,6,4,16";
    public static final String MOVE = "z3,6,9,6,11,8,21,8,21,19,3,19|p8,13.5,15.5,13.5|p13,11,15.5,13.5,13,16";
    public static final String TRASH = "p4,7,20,7|p9,7,9,4,15,4,15,7|p6,7,7,20,17,20,18,7|p10,11,10,16|p14,11,14,16";
    public static final String GRID = "r4,4,10,10,1|r14,4,20,10,1|r4,14,10,20,1|r14,14,20,20,1";
    public static final String LIST = "p9,6,20,6|p9,12,20,12|p9,18,20,18|d5,6,1.3|d5,12,1.3|d5,18,1.3";
    public static final String REFRESH = "a5,5,19,19,-30,-290|p18.5,3.5,18.5,8.5,13.5,8.5";
    public static final String PC = "r3,4,21,16,2|p8,20,16,20|p12,16,12,20";
    public static final String DRIVE = "r3,7,21,17,2|d17,12,1.3|p6.5,12,12,12";
    public static final String DOCUMENTS = "z6,3,14,3,18,7,18,21,6,21|p9,11,15,11|p9,15,15,15";
    public static final String PICTURES = "r3,5,21,19,2|d8,10,1.6|p4,17.5,10,12.5,13.5,15.5,17,11.5,20.5,15";
    public static final String VIDEOS = "r3,5,21,19,2|z10,9,15.5,12,10,15";
    public static final String MUSIC = "p9,17,9,5,19,4,19,15|o6.5,17,2.5|o16.5,15,2.5";
    public static final String CLOUD = "a3,10,11,18,90,180|a7,6,17,16,190,150|a14,10,21,18,-90,180|p7,18,17.5,18";
    public static final String FOLDER = "z3,6,9,6,11,8,21,8,21,19,3,19";
    public static final String HOME = "p4,11,12,4,20,11|p6,10,6,20,18,20,18,10";
    public static final String RETRY = REFRESH;
    public static final String PLAY = "f8,5,19.5,12,8,19";
    public static final String PAUSE = "f7,5,10.5,5,10.5,19,7,19|f13.5,5,17,5,17,19,13.5,19";
    public static final String NEXT = "f5.5,5.5,15,12,5.5,18.5|p18,6,18,18";
    public static final String PREVIOUS = "f18.5,5.5,9,12,18.5,18.5|p6,6,6,18";
    public static final String BACK_TEN = "a4,4.5,20,20.5,-90,-300|p12.5,1.8,9,4.6,12.5,7.4|t12,15.4,8,10";
    public static final String ON_TEN = "a4,4.5,20,20.5,-90,300|p11.5,1.8,15,4.6,11.5,7.4|t12,15.4,8,10";
    public static final String LOCK = "r5.5,10.5,18.5,20,2|a8,4,16,14,180,180|d12,15.2,1.4";
    public static final String SPEED = "a3.5,5,20.5,22,-205,230|p12,14,16,9.5|d12,14,1.5";
    public static final String CAPTIONS = "r3,5,21,19,2.5|p6.5,11.5,10,11.5|p13,11.5,17.5,11.5|p6.5,15,13,15|p16,15,17.5,15";
    public static final String VOLUME = "z4,9.5,7.5,9.5,12,5.5,12,18.5,7.5,14.5,4,14.5|a10,8,17,16,-50,100|a9,4.5,21,19.5,-50,100";
    public static final String BRIGHT = "o12,12,3.8|p12,3,12,4.8|p12,19.2,12,21|p3,12,4.8,12|p19.2,12,21,12|p5.6,5.6,6.9,6.9|p17.1,17.1,18.4,18.4|p5.6,18.4,6.9,17.1|p17.1,6.9,18.4,5.6";
    public static final String SPREAD = "p9,4,4,4,4,9|p15,4,20,4,20,9|p9,20,4,20,4,15|p15,20,20,20,20,15";
    public static final String SHRINK = "p4,9,9,9,9,4|p20,9,15,9,15,4|p4,15,9,15,9,20|p20,15,15,15,15,20";
    public static final String TURN = "r3.5,9,13.5,20.5,2|a9,3.5,20.5,15,-85,85|p17.8,7.2,20.4,10.4,22.6,6.8";
    public static final String WINDOW = "r3,5,21,19,2|f12.5,12,18.5,12,18.5,16.5,12.5,16.5";
    public static final String SHUFFLE = "p3,7,7,7,16,17,20.5,17|p18,14.5,20.5,17,18,19.5|p3,17,7,17,9.2,14.5|p13,10.2,16,7,20.5,7|p18,4.5,20.5,7,18,9.5";
    public static final String REPEAT = "p5,11,5,9,7,7,19,7|p16.5,4.5,19,7,16.5,9.5|p19,13,19,15,17,17,5,17|p7.5,14.5,5,17,7.5,19.5";
    public static final String REPEAT_ONE = REPEAT + "|t12,14.8,7.5,1";
    public static final String SHARE = "o17.5,5.5,2.5|o6.5,12,2.5|o17.5,18.5,2.5|p8.8,10.7,15.2,6.9|p8.8,13.3,15.2,17.1";
    public static final String OUT = "p10,5,5,5,5,19,19,19,19,14|p14,4.5,19.5,4.5,19.5,10|p19,5,11.5,12.5";
    public static final String PEN = "z4.5,19.5,5.5,15,16,4.5,19.5,8,9,18.5|p13.5,7,17,10.5";
    public static final String INFO = "o12,12,8.5|p12,11.2,12,16.5|d12,7.8,1.2";
    public static final String PIN = "p9,4,15,4|p10,4,10,10,7,14,17,14,14,10,14,4|p12,14,12,20.5";
    public static final String EYE = "a2,6,22,24,-150,120|a2,0,22,18,30,120|o12,12,2.8";
    public static final String BOOK = "p12,6.5,9.5,5,3.5,5,3.5,18,9.5,18,12,19.5,14.5,18,20.5,18,20.5,5,14.5,5,12,6.5,12,19.5";
    public static final String NEW_FOLDER = FOLDER + "|p12,11,12,16|p9.5,13.5,14.5,13.5";
    public static final String SORT = "p7,5,7,19|p4,16,7,19,10,16|p13,6,20,6|p13,11,18.5,11|p13,16,17,16";
    public static final String TRANSFERS = "p8,19,8,5|p4.5,8.5,8,5,11.5,8.5|p16,5,16,19|p12.5,15.5,16,19,19.5,15.5";
    public static final String LETTERS = "p3,18,7.5,7,12,18|p4.6,14.5,10.4,14.5|p14.5,18,17.5,10.5,20.5,18|p15.5,15.6,19.5,15.6";
    public static final String DOWN = "p6,9.5,12,15.5,18,9.5";
    public static final String UP = "p6,14.5,12,8.5,18,14.5";
    public static final String PATH = "p9,7,7,7,4,10,4,14,7,17,9,17|p15,7,17,7,20,10,20,14,17,17,15,17|p8.5,12,15.5,12";
    public static final String QUEUE = "p4,7,14,7|p4,12,14,12|p4,17,10,17|f16,13,21.5,16.5,16,20";
    public static final String WARNING = "z12,4,21,19.5,3,19.5|p12,10,12,14.2|d12,16.8,1.1";
    public static final String CLOCK = "o12,12,8.5|p12,7,12,12,15.5,14";
    public static final String HELP = "o12,12,8.5|a9,6.8,15,12.3,-180,220|p12,12,12,13.6|d12,16.6,1.1";

    private static final float UNITS = 24f;

    private final Path strokes = new Path();
    private final Path fills = new Path();
    private final Path solids = new Path();
    private String number;
    private float numberX;
    private float numberY;
    private float numberSize;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int size;

    public Glyph(Context context, String shape, int sizeDp, int color) {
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
            case 't':
                numberX = n[0];
                numberY = n[1];
                numberSize = n[2];
                number = Integer.toString((int) n[3]);
                break;
            case 'f':
                solids.moveTo(n[0], n[1]);
                for (int i = 2; i < n.length; i += 2) {
                    solids.lineTo(n[i], n[i + 1]);
                }
                solids.close();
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
        paint.setStyle(Paint.Style.FILL_AND_STROKE);
        canvas.drawPath(solids, paint);
        if (number != null) {
            paint.setStyle(Paint.Style.FILL);
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setTypeface(Typeface.DEFAULT_BOLD);
            paint.setTextSize(numberSize);
            canvas.drawText(number, numberX, numberY, paint);
        }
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
