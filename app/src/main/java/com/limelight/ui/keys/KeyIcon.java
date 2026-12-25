package com.limelight.ui.keys;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;

final class KeyIcon {
    static final int NONE = 0;
    static final int LEFT = 1;
    static final int UP = 2;
    static final int RIGHT = 3;
    static final int DOWN = 4;
    static final int CLOSE = 5;
    static final int DOCK_TOP = 6;
    static final int DOCK_BOTTOM = 7;
    static final int KEYBOARD = 8;
    static final int PLUS = 9;

    private static final float UNITS = 24f;

    private final Path strokes = new Path();
    private final Path fills = new Path();
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float rotation;

    KeyIcon(int kind) {
        paint.setStrokeWidth(2f);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        rotation = kind == UP ? 90 : kind == RIGHT ? 180 : kind == DOWN ? 270 : 0;
        switch (kind) {
            case LEFT:
            case UP:
            case RIGHT:
            case DOWN:
                strokes.moveTo(19, 12);
                strokes.lineTo(5, 12);
                strokes.moveTo(11, 6);
                strokes.lineTo(5, 12);
                strokes.lineTo(11, 18);
                break;
            case CLOSE:
                strokes.moveTo(6, 6);
                strokes.lineTo(18, 18);
                strokes.moveTo(18, 6);
                strokes.lineTo(6, 18);
                break;
            case DOCK_TOP:
            case DOCK_BOTTOM:
                strokes.addRoundRect(3, 4, 21, 20, 2, 2, Path.Direction.CW);
                float top = kind == DOCK_TOP ? 4 : 13;
                fills.addRect(3, top, 21, top + 7, Path.Direction.CW);
                break;
            case KEYBOARD:
                strokes.addRoundRect(2, 5, 22, 19, 2, 2, Path.Direction.CW);
                for (int x = 6; x <= 18; x += 4) {
                    fills.addCircle(x, 10, 1.2f, Path.Direction.CW);
                }
                strokes.moveTo(8, 15);
                strokes.lineTo(16, 15);
                break;
            case PLUS:
                strokes.moveTo(12, 5);
                strokes.lineTo(12, 19);
                strokes.moveTo(5, 12);
                strokes.lineTo(19, 12);
                break;
            default:
                break;
        }
    }

    void draw(Canvas canvas, float centreX, float centreY, float size, int color) {
        paint.setColor(color);
        canvas.save();
        canvas.translate(centreX, centreY);
        canvas.rotate(rotation);
        canvas.scale(size / UNITS, size / UNITS);
        canvas.translate(-UNITS / 2, -UNITS / 2);
        paint.setStyle(Paint.Style.STROKE);
        canvas.drawPath(strokes, paint);
        paint.setStyle(Paint.Style.FILL);
        canvas.drawPath(fills, paint);
        canvas.restore();
    }
}
