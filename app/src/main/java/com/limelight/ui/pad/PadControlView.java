package com.limelight.ui.pad;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.Build;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowInsets;

import com.limelight.nvstream.input.MouseButtonPacket;
import com.limelight.ui.keys.KeyCodes;

import java.util.Collections;

final class PadControlView extends View {
    static final int BASE = 0x141414;
    static final int LIGHT = 0xF5F5F5;
    static final int LATCH = 0xBDBDBD;
    static final int INK = 0x111111;
    static final float TOUCH_MARGIN = 8;
    private static final float KNOB_TRAVEL = 0.3f;
    private static final float KNOB_RADIUS = 0.27f;
    private static final float LETTER_DISTANCE = 0.74f;
    private static final String[] LETTERS = {"W", "A", "S", "D"};
    private static final float[] LETTER_X = {0, -1, 0, 1};
    private static final float[] LETTER_Y = {-1, 0, 1, 0};

    final PadControl control;
    float centerX;
    float centerY;
    float radius;
    int fingers;
    boolean latched;
    int stickMask;

    private final GamePadController controller;
    private final float density;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path glyph = new Path();
    private final Path glyphFill = new Path();
    private final RectF rect = new RectF();
    private final Rect exclusion = new Rect();
    private final String label;
    private boolean hasGlyph;
    private boolean glyphWithLabel;
    private boolean selected;
    private float textShift;
    private float labelY;
    private float knobX;
    private float knobY;

    PadControlView(Context context, GamePadController controller, PadControl control) {
        super(context);
        this.controller = controller;
        this.control = control;
        this.density = context.getResources().getDisplayMetrics().density;
        this.label = control.title();
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeCap(Paint.Cap.ROUND);
        line.setStrokeJoin(Paint.Join.ROUND);
        text.setTextAlign(Paint.Align.CENTER);
        text.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        text.setStrokeJoin(Paint.Join.ROUND);
        setContentDescription(label);
        setFocusable(false);
    }

    void setGeometry(float cx, float cy, float r) {
        centerX = cx;
        centerY = cy;
        if (radius != r) {
            radius = r;
            prepare();
        }
        float half = halfSize();
        setX(cx - half);
        setY(cy - half);
        invalidate();
    }

    int viewSize() {
        return 2 * (int) Math.ceil(radius + TOUCH_MARGIN * density);
    }

    private float halfSize() {
        return viewSize() / 2f;
    }

    void setPicked(boolean value) {
        if (selected != value) {
            selected = value;
            invalidate();
        }
    }

    boolean isPicked() {
        return selected;
    }

    void setKnob(float dx, float dy) {
        float limit = radius * KNOB_TRAVEL;
        float d = (float) Math.sqrt(dx * dx + dy * dy);
        float k = d > limit ? limit / d : 1;
        knobX = dx * k;
        knobY = dy * k;
        invalidate();
    }

    void clearState() {
        fingers = 0;
        latched = false;
        stickMask = 0;
        knobX = 0;
        knobY = 0;
        invalidate();
    }

    void tick() {
        performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
    }

    private void prepare() {
        glyph.reset();
        glyphFill.reset();
        hasGlyph = false;
        glyphWithLabel = false;
        if (control.isStick()) {
            text.setTextSize(radius * 0.27f);
        } else {
            buildGlyph();
            if (!hasGlyph || glyphWithLabel) {
                float max = Math.min(glyphWithLabel ? 12 * density : 22 * density,
                        radius * (label.length() == 1 ? 0.85f : glyphWithLabel ? 0.5f : 0.68f));
                text.setTextSize(max);
                float room = radius * (glyphWithLabel ? 1.35f : 1.5f);
                float wide = text.measureText(label);
                if (wide > room) {
                    text.setTextSize(max * room / wide);
                }
            }
        }
        textShift = -(text.ascent() + text.descent()) / 2;
        labelY = glyphWithLabel ? radius * 0.4f : 0;
    }

    private void buildGlyph() {
        float r = radius;
        switch (control.code) {
            case PadKeys.MOUSE_BASE + MouseButtonPacket.BUTTON_LEFT:
                mouse(r, true, false);
                break;
            case PadKeys.MOUSE_BASE + MouseButtonPacket.BUTTON_RIGHT:
                mouse(r, false, true);
                break;
            case PadKeys.MOUSE_BASE + MouseButtonPacket.BUTTON_MIDDLE:
                mouse(r, false, false);
                break;
            case PadKeys.CODE_WHEEL_UP:
                chevron(r, -1);
                break;
            case PadKeys.CODE_WHEEL_DOWN:
                chevron(r, 1);
                break;
            case KeyCodes.LEFT:
                arrow(r, -1, 0);
                break;
            case KeyCodes.RIGHT:
                arrow(r, 1, 0);
                break;
            case KeyCodes.UP:
                arrow(r, 0, -1);
                break;
            case KeyCodes.DOWN:
                arrow(r, 0, 1);
                break;
            default:
                return;
        }
        hasGlyph = true;
    }

    private void mouse(float r, boolean left, boolean right) {
        float w = r * 0.36f;
        float h = r * 0.54f;
        float split = -h * 0.08f;
        rect.set(-w, -h, w, h);
        glyph.addRoundRect(rect, w, w, Path.Direction.CW);
        glyph.moveTo(-w, split);
        glyph.lineTo(w, split);
        if (left || right) {
            glyph.moveTo(0, -h);
            glyph.lineTo(0, split);
            float[] radii = new float[8];
            int corner = left ? 0 : 2;
            radii[corner] = w;
            radii[corner + 1] = w;
            rect.set(left ? -w : 0, -h, left ? 0 : w, split);
            glyphFill.addRoundRect(rect, radii, Path.Direction.CW);
        } else {
            rect.set(-w * 0.28f, -h * 0.78f, w * 0.28f, -h * 0.26f);
            glyphFill.addRoundRect(rect, w * 0.28f, w * 0.28f, Path.Direction.CW);
        }
    }

    private void chevron(float r, int side) {
        glyphWithLabel = control.label != null;
        if (glyphWithLabel) {
            float y = -r * 0.24f;
            glyph.moveTo(-side * r * 0.12f, y - r * 0.27f);
            glyph.lineTo(side * r * 0.15f, y);
            glyph.lineTo(-side * r * 0.12f, y + r * 0.27f);
        } else {
            float w = r * 0.3f;
            float h = r * 0.52f;
            rect.set(-w, -h, w, h);
            glyph.addRoundRect(rect, w, w, Path.Direction.CW);
            glyph.moveTo(-w * 0.45f, -side * h * 0.14f);
            glyph.lineTo(0, side * h * 0.22f);
            glyph.lineTo(w * 0.45f, -side * h * 0.14f);
        }
    }

    private void arrow(float r, int dx, int dy) {
        float a = r * 0.42f;
        float b = r * 0.28f;
        glyph.moveTo(-dx * a, -dy * a);
        glyph.lineTo(dx * a, dy * a);
        glyph.moveTo(dx * (a - b) - dy * b, dy * (a - b) - dx * b);
        glyph.lineTo(dx * a, dy * a);
        glyph.lineTo(dx * (a - b) + dy * b, dy * (a - b) + dx * b);
    }

    private static int alpha(int rgb, float a) {
        return (Math.round(255 * a) << 24) | (rgb & 0xFFFFFF);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float op = controller.getOpacity() / 100f;
        float ink = 0.78f + 0.22f * op;
        boolean active = fingers > 0 && !control.isStick();
        int base = active ? alpha(LIGHT, 0.8f + 0.18f * op)
                : latched ? alpha(LATCH, 0.8f + 0.18f * op) : alpha(BASE, 0.92f * op);
        int edge = active || latched ? alpha(Color.WHITE, 1)
                : alpha(Color.WHITE, 0.4f + 0.3f * op);
        float half = halfSize();
        canvas.save();
        canvas.translate(half, half);
        fill.setColor(base);
        canvas.drawCircle(0, 0, radius, fill);
        line.setStrokeWidth(density);
        line.setColor(alpha(0, 0.35f));
        canvas.drawCircle(0, 0, radius + density * 0.5f, line);
        line.setStrokeWidth(density * (active || latched ? 2 : 1.25f));
        line.setColor(edge);
        canvas.drawCircle(0, 0, radius - density, line);
        if (control.isStick()) {
            drawStick(canvas, ink);
        } else {
            drawFace(canvas, ink, active || latched);
        }
        if (selected) {
            line.setStrokeWidth(density * 5);
            line.setColor(alpha(0, 0.6f));
            canvas.drawCircle(0, 0, radius + density * 4, line);
            line.setStrokeWidth(density * 2.5f);
            line.setColor(Color.WHITE);
            canvas.drawCircle(0, 0, radius + density * 4, line);
        }
        canvas.restore();
    }

    private void drawFace(Canvas canvas, float ink, boolean dark) {
        int color = dark ? alpha(INK, 1) : alpha(Color.WHITE, ink);
        if (hasGlyph) {
            if (!dark) {
                line.setStrokeWidth(density * 3.5f);
                line.setColor(alpha(0, 0.5f));
                canvas.drawPath(glyph, line);
            }
            line.setStrokeWidth(density * 1.75f);
            line.setColor(color);
            canvas.drawPath(glyph, line);
            fill.setColor(color);
            canvas.drawPath(glyphFill, fill);
        }
        if (!hasGlyph || glyphWithLabel) {
            drawText(canvas, label, 0, labelY, color, dark);
        }
        if (control.toggle) {
            float w = radius * 0.24f;
            float y = radius * 0.6f;
            line.setStrokeWidth(density * 2.5f);
            line.setColor(dark ? alpha(INK, latched ? 1 : 0.55f) : alpha(Color.WHITE, ink * 0.55f));
            canvas.drawLine(-w, y, w, y, line);
        }
    }

    private void drawStick(Canvas canvas, float ink) {
        float distance = radius * LETTER_DISTANCE;
        for (int i = 0; i < 4; i++) {
            float lx = LETTER_X[i] * distance;
            float ly = LETTER_Y[i] * distance;
            boolean on = (stickMask & (1 << i)) != 0;
            if (on) {
                fill.setColor(alpha(LIGHT, 0.95f));
                canvas.drawCircle(lx, ly, radius * 0.22f, fill);
            }
            drawText(canvas, LETTERS[i], lx, ly, on ? alpha(INK, 1) : alpha(Color.WHITE, ink), on);
        }
        float r = radius * KNOB_RADIUS;
        fill.setColor(alpha(fingers > 0 ? LIGHT : Color.WHITE, fingers > 0 ? 0.85f : 0.16f));
        canvas.drawCircle(knobX, knobY, r, fill);
        line.setStrokeWidth(density * 1.25f);
        line.setColor(alpha(Color.WHITE, fingers > 0 ? 1 : ink * 0.6f));
        canvas.drawCircle(knobX, knobY, r, line);
    }

    private void drawText(Canvas canvas, String s, float x, float y, int color, boolean dark) {
        if (!dark) {
            text.setStyle(Paint.Style.STROKE);
            text.setStrokeWidth(density * 2);
            text.setColor(alpha(0, 0.5f));
            canvas.drawText(s, x, y + textShift, text);
        }
        text.setStyle(Paint.Style.FILL);
        text.setColor(color);
        canvas.drawText(s, x, y + textShift, text);
    }

    @Override
    public boolean hasOverlappingRendering() {
        return false;
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        float ox = getX();
        float oy = getY();
        int index = event.getActionIndex();
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                controller.dropPointers(this);
                return controller.pointerDown(this, event.getPointerId(index),
                        ox + event.getX(index), oy + event.getY(index));
            case MotionEvent.ACTION_POINTER_DOWN:
                if (!controller.pointerDown(this, event.getPointerId(index),
                        ox + event.getX(index), oy + event.getY(index))) {
                    controller.pointerAim(this, event.getPointerId(index),
                            ox + event.getX(index), oy + event.getY(index));
                }
                return true;
            case MotionEvent.ACTION_MOVE:
                for (int i = 0; i < event.getPointerCount(); i++) {
                    controller.pointerMove(this, event.getPointerId(i), ox + event.getX(i), oy + event.getY(i));
                }
                return true;
            case MotionEvent.ACTION_POINTER_UP:
                controller.pointerUp(this, event.getPointerId(index));
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                controller.dropPointers(this);
                return true;
            default:
                return true;
        }
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        if (changed && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            exclusion.set(0, 0, r - l, b - t);
            setSystemGestureExclusionRects(Collections.singletonList(exclusion));
        }
    }

    @Override
    public WindowInsets onApplyWindowInsets(WindowInsets insets) {
        controller.requestFit();
        return super.onApplyWindowInsets(insets);
    }

    @Override
    public void onWindowFocusChanged(boolean hasWindowFocus) {
        super.onWindowFocusChanged(hasWindowFocus);
        if (!hasWindowFocus) {
            controller.releaseAll();
        }
    }
}
