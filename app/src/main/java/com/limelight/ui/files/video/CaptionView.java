package com.limelight.ui.files.video;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.text.Layout;
import android.text.SpannableString;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.style.BackgroundColorSpan;
import android.view.View;

import androidx.media3.common.text.Cue;

import com.limelight.ui.files.Parts;

import java.util.ArrayList;
import java.util.List;

final class CaptionView extends View {
    private static final float PART_OF_HEIGHT = 0.052f;
    private static final float WIDEST = 0.9f;
    private static final float MOST_ROOM = 0.25f;

    private final TextPaint fill = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint edge = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Paint picture = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final RectF box = new RectF();
    private List<Cue> cues = new ArrayList<>();
    private int room;

    CaptionView(Context context) {
        super(context);
        fill.setColor(0xFFFFFFFF);
        fill.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        edge.setColor(0xE6000000);
        edge.setTypeface(fill.getTypeface());
        edge.setStyle(Paint.Style.STROKE);
        edge.setStrokeJoin(Paint.Join.ROUND);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    void show(List<Cue> now) {
        cues = now;
        invalidate();
    }

    void setRoomBelow(int pixels) {
        if (room != pixels) {
            room = pixels;
            invalidate();
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (cues.isEmpty() || room > getHeight() * MOST_ROOM) {
            return;
        }
        float size = Math.max(Parts.dp(this, 16), Math.min(Parts.dp(this, 30), Math.min(getHeight(), getWidth()) * PART_OF_HEIGHT));
        fill.setTextSize(size);
        edge.setTextSize(size);
        edge.setStrokeWidth(size * 0.17f);
        float bottom = getHeight() - Math.max(room, getHeight() * 0.05f);
        for (int i = cues.size() - 1; i >= 0; i--) {
            Cue cue = cues.get(i);
            if (cue.bitmap != null) {
                drawPicture(canvas, cue);
            } else if (cue.text != null && cue.text.length() > 0) {
                bottom = drawText(canvas, cue, bottom, size);
            }
        }
    }

    private void drawPicture(Canvas canvas, Cue cue) {
        float width = cue.size == Cue.DIMEN_UNSET ? 0.5f * getWidth() : cue.size * getWidth();
        float height = cue.bitmapHeight == Cue.DIMEN_UNSET ? width * cue.bitmap.getHeight() / cue.bitmap.getWidth()
                : cue.bitmapHeight * getHeight();
        float left = cue.position == Cue.DIMEN_UNSET ? (getWidth() - width) / 2 : anchored(cue.position * getWidth(), width, cue.positionAnchor);
        float top = cue.line == Cue.DIMEN_UNSET ? getHeight() * 0.95f - height : anchored(cue.line * getHeight(), height, cue.lineAnchor);
        top = Math.min(top, getHeight() - room - height);
        box.set(left, top, left + width, top + height);
        canvas.drawBitmap(cue.bitmap, null, box, picture);
    }

    private static float anchored(float at, float length, int anchor) {
        return anchor == Cue.ANCHOR_TYPE_END ? at - length : anchor == Cue.ANCHOR_TYPE_MIDDLE ? at - length / 2 : at;
    }

    private float drawText(Canvas canvas, Cue cue, float bottom, float size) {
        SpannableString words = new SpannableString(cue.text);
        for (BackgroundColorSpan span : words.getSpans(0, words.length(), BackgroundColorSpan.class)) {
            words.removeSpan(span);
        }
        int width = (int) (getWidth() * WIDEST);
        StaticLayout below = new StaticLayout(words.toString(), edge, width, Layout.Alignment.ALIGN_CENTER, 1.08f, 0, false);
        StaticLayout above = new StaticLayout(words, fill, width, Layout.Alignment.ALIGN_CENTER, 1.08f, 0, false);
        boolean placed = cue.line != Cue.DIMEN_UNSET && cue.lineType == Cue.LINE_TYPE_FRACTION && cue.line < 0.7f;
        float top = placed ? Math.max(size / 2, anchored(cue.line * getHeight(), above.getHeight(), cue.lineAnchor))
                : bottom - above.getHeight();
        canvas.save();
        canvas.translate((getWidth() - width) / 2f, top);
        below.draw(canvas);
        above.draw(canvas);
        canvas.restore();
        return placed ? bottom : top - size * 0.2f;
    }
}
