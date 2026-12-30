package com.limelight.ui;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

import java.util.Random;

public final class NightSky extends Drawable {
    private static final int RINGS = 5;
    private static final int STARS = 46;

    private final Paint sky = new Paint();
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint star = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float dp;

    public NightSky(float density) {
        dp = density;
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeWidth(Math.max(1, dp * 0.8f));
    }

    @Override
    protected void onBoundsChange(Rect bounds) {
        sky.setShader(new LinearGradient(0, bounds.top, 0, bounds.bottom, Night.BASE, Night.DEEP, Shader.TileMode.CLAMP));
    }

    @Override
    public void draw(Canvas canvas) {
        Rect area = getBounds();
        canvas.drawRect(area, sky);
        float cx = area.left + area.width() * 0.88f;
        float cy = area.top + area.height() * 0.96f;
        float reach = Math.max(area.width(), area.height());
        for (int ring = 1; ring <= RINGS; ring++) {
            float radius = reach * (0.14f + ring * 0.15f);
            line.setColor(Night.alpha(Night.GLOW, 34 - ring * 4));
            canvas.drawCircle(cx, cy, radius, line);
            int ticks = ring % 2 == 0 ? 72 : 0;
            for (int i = 0; i < ticks; i++) {
                double angle = Math.PI * 2 * i / ticks;
                float length = dp * (i % 6 == 0 ? 9 : 4);
                float x = (float) Math.cos(angle);
                float y = (float) Math.sin(angle);
                canvas.drawLine(cx + x * radius, cy + y * radius, cx + x * (radius + length), cy + y * (radius + length), line);
            }
        }
        Random spread = new Random(11);
        for (int i = 0; i < STARS; i++) {
            float x = area.left + spread.nextFloat() * area.width();
            float y = area.top + spread.nextFloat() * area.height();
            float size = dp * (0.6f + spread.nextFloat() * 0.8f);
            star.setColor(Night.alpha(i % 9 == 0 ? Night.MOON : Night.GLOW, 40 + spread.nextInt(80)));
            canvas.drawCircle(x, y, size, star);
        }
    }

    @Override
    public void setAlpha(int alpha) {
    }

    @Override
    public void setColorFilter(ColorFilter filter) {
    }

    @Override
    public int getOpacity() {
        return PixelFormat.OPAQUE;
    }
}
