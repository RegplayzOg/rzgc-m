package com.limelight.ui.files.pdf;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.LruCache;
import android.view.GestureDetector;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.widget.OverScroller;

import com.limelight.ui.files.Parts;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

final class PdfView extends View {
    interface Listener {
        void onPage(int page);

        void onTap();
    }

    private static final float MAX_ZOOM = 6f;
    private static final float DOUBLE_TAP = 2.5f;
    private static final int SHARP_DELAY_MS = 140;
    private static final int GAP_DP = 8;
    private static final int WIDEST_DP = 900;

    private final PdfPages pages;
    private final Listener listener;
    private final GestureDetector gestures;
    private final ScaleGestureDetector pinch;
    private final OverScroller scroller;
    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final RectF box = new RectF();
    private final Set<Integer> asked = new HashSet<>();
    private final LruCache<Integer, Bitmap> bitmaps = new LruCache<Integer, Bitmap>(
            (int) Math.min(80 << 10, Runtime.getRuntime().maxMemory() / 1024 / 4)) {
        @Override
        protected int sizeOf(Integer key, Bitmap value) {
            return value.getByteCount() / 1024;
        }
    };
    private float[] ratios = new float[0];
    private float[] tops = new float[1];
    private float zoom = 1f;
    private float x;
    private float y;
    private int first;
    private Bitmap sharp;
    private float sharpX;
    private float sharpY;
    private float sharpZoom;
    private int sharpTurn;
    private final Runnable sharpen = this::sharpen;

    PdfView(Context context, PdfPages pages, Listener listener) {
        super(context);
        this.pages = pages;
        this.listener = listener;
        scroller = new OverScroller(context);
        setFocusable(true);
        setFocusableInTouchMode(true);
        gestures = new GestureDetector(context, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onDown(MotionEvent e) {
                scroller.forceFinished(true);
                return true;
            }

            @Override
            public boolean onSingleTapConfirmed(MotionEvent e) {
                listener.onTap();
                return true;
            }

            @Override
            public boolean onDoubleTap(MotionEvent e) {
                zoomTo(zoom > 1.05f ? 1f : DOUBLE_TAP, e.getX(), e.getY());
                return true;
            }

            @Override
            public boolean onScroll(MotionEvent from, MotionEvent to, float byX, float byY) {
                moveTo(x + byX, y + byY);
                return true;
            }

            @Override
            public boolean onFling(MotionEvent from, MotionEvent to, float byX, float byY) {
                scroller.fling((int) x, (int) y, (int) -byX, (int) -byY, 0, (int) mostX(), 0, (int) mostY());
                postInvalidateOnAnimation();
                return true;
            }
        });
        pinch = new ScaleGestureDetector(context, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override
            public boolean onScale(ScaleGestureDetector detector) {
                zoomTo(zoom * detector.getScaleFactor(), detector.getFocusX(), detector.getFocusY());
                return true;
            }
        });
        pinch.setQuickScaleEnabled(false);
    }

    void show(int count, float ratio) {
        ratios = new float[count];
        Arrays.fill(ratios, ratio);
        measurePages();
        invalidate();
    }

    int getCount() {
        return ratios.length;
    }

    int getPage() {
        return first;
    }

    float getZoom() {
        return zoom;
    }

    float getOffset() {
        return y;
    }

    void goTo(int page) {
        scroller.forceFinished(true);
        moveTo(x, tops[page] * zoom);
    }

    private float gap() {
        return Parts.dp(this, GAP_DP);
    }

    private float pageWidth() {
        return Math.max(1, Math.min(getWidth() - 2 * gap(), Parts.dp(this, WIDEST_DP)));
    }

    private void measurePages() {
        tops = new float[ratios.length + 1];
        float at = gap();
        for (int i = 0; i < ratios.length; i++) {
            tops[i] = at;
            at += pageWidth() * ratios[i] + gap();
        }
        tops[ratios.length] = at;
    }

    private float mostX() {
        return Math.max(0, (pageWidth() + 2 * gap()) * zoom - getWidth());
    }

    private float mostY() {
        return Math.max(0, tops[ratios.length] * zoom - getHeight());
    }

    private void moveTo(float toX, float toY) {
        x = Math.max(0, Math.min(mostX(), toX));
        y = Math.max(0, Math.min(mostY(), toY));
        changed();
    }

    private void changed() {
        removeCallbacks(sharpen);
        postDelayed(sharpen, SHARP_DELAY_MS);
        invalidate();
        if (ratios.length == 0) {
            return;
        }
        int now = 0;
        float middle = y + getHeight() / 2f;
        while (now + 1 < ratios.length && tops[now + 1] * zoom <= middle) {
            now++;
        }
        if (now != first) {
            first = now;
            listener.onPage(now);
        }
    }

    private void zoomTo(float wanted, float atX, float atY) {
        float next = Math.max(1f, Math.min(MAX_ZOOM, wanted));
        float left = left();
        float newX = (atX - left + x) * next / zoom;
        float newY = (atY + y) * next / zoom;
        zoom = next;
        moveTo(newX - atX + left(), newY - atY);
    }

    private float left() {
        return Math.max(0, (getWidth() - (pageWidth() + 2 * gap()) * zoom) / 2);
    }

    private RectF place(int page) {
        float left = left() + gap() * zoom - x;
        float top = tops[page] * zoom - y;
        box.set(left, top, left + pageWidth() * zoom, top + pageWidth() * ratios[page] * zoom);
        return box;
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        super.onSizeChanged(w, h, oldW, oldH);
        if (w == 0 || ratios.length == 0) {
            return;
        }
        int page = first;
        float into = tops[page + 1] == tops[page] ? 0 : (y / zoom - tops[page]) / (tops[page + 1] - tops[page]);
        if (w != oldW) {
            bitmaps.evictAll();
            asked.clear();
            measurePages();
        }
        sharp = null;
        moveTo(x, (tops[page] + into * (tops[page + 1] - tops[page])) * zoom);
    }

    private int bitmapWidth() {
        return Math.round(Math.min(pageWidth(), 1600));
    }

    private void need(int page) {
        if (page < 0 || page >= ratios.length || bitmaps.get(page) != null || !asked.add(page)) {
            return;
        }
        int width = bitmapWidth();
        pages.paint(page, width, (bitmap, ratio) -> {
            if (width != bitmapWidth()) {
                return;
            }
            if (bitmap != null) {
                asked.remove(page);
                bitmaps.put(page, bitmap);
                if (Math.abs(ratio - ratios[page]) > 0.002f) {
                    float before = tops[first];
                    ratios[page] = ratio;
                    measurePages();
                    y += (tops[first] - before) * zoom;
                }
            }
            changed();
        });
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (ratios.length == 0) {
            return;
        }
        int from = -1;
        int to = -1;
        for (int i = 0; i < ratios.length; i++) {
            RectF spot = place(i);
            if (spot.bottom < 0) {
                continue;
            }
            if (spot.top > getHeight()) {
                break;
            }
            from = from < 0 ? i : from;
            to = i;
            Bitmap bitmap = bitmaps.get(i);
            if (bitmap == null) {
                paint.setColor(0xFF2A2A2A);
                canvas.drawRect(spot, paint);
                need(i);
            } else {
                canvas.drawBitmap(bitmap, null, spot, paint);
            }
        }
        if (from >= 0) {
            need(to + 1);
            need(from - 1);
        }
        if (sharp != null && sharpZoom == zoom) {
            canvas.drawBitmap(sharp, sharpX - x, sharpY - y, paint);
        }
    }

    private void sharpen() {
        int turn = ++sharpTurn;
        if (pageWidth() * zoom <= bitmapWidth() * 1.05f || getWidth() == 0 || pinch.isInProgress() || !scroller.isFinished()) {
            sharp = zoom <= 1.02f ? null : sharp;
            return;
        }
        List<PdfPages.Piece> pieces = new ArrayList<>();
        for (int i = 0; i < ratios.length; i++) {
            RectF spot = place(i);
            if (spot.bottom > 0 && spot.top < getHeight()) {
                pieces.add(new PdfPages.Piece(i, new RectF(spot)));
            }
        }
        float atX = x;
        float atY = y;
        float atZoom = zoom;
        pages.paintPieces(getWidth(), getHeight(), pieces, (bitmap, ratio) -> {
            if (turn == sharpTurn && bitmap != null) {
                sharp = bitmap;
                sharpX = atX;
                sharpY = atY;
                sharpZoom = atZoom;
                invalidate();
            }
        });
    }

    boolean isSharp() {
        return sharp != null && sharpZoom == zoom;
    }

    @Override
    public void computeScroll() {
        if (scroller.computeScrollOffset()) {
            moveTo(scroller.getCurrX(), scroller.getCurrY());
            postInvalidateOnAnimation();
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        pinch.onTouchEvent(event);
        if (!pinch.isInProgress()) {
            gestures.onTouchEvent(event);
        }
        return true;
    }

    @Override
    public boolean onGenericMotionEvent(MotionEvent event) {
        if (event.getActionMasked() == MotionEvent.ACTION_SCROLL) {
            moveTo(x, y - event.getAxisValue(MotionEvent.AXIS_VSCROLL) * Parts.dp(this, 64));
            return true;
        }
        return super.onGenericMotionEvent(event);
    }

    @Override
    public boolean onKeyDown(int code, KeyEvent event) {
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_DOWN:
                moveTo(x, y + getHeight() / 4f);
                return true;
            case KeyEvent.KEYCODE_DPAD_UP:
                if (y <= 0) {
                    return super.onKeyDown(code, event);
                }
                moveTo(x, y - getHeight() / 4f);
                return true;
            case KeyEvent.KEYCODE_PAGE_DOWN:
            case KeyEvent.KEYCODE_SPACE:
                moveTo(x, y + getHeight() * 0.9f);
                return true;
            case KeyEvent.KEYCODE_PAGE_UP:
                moveTo(x, y - getHeight() * 0.9f);
                return true;
            default:
                return super.onKeyDown(code, event);
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        removeCallbacks(sharpen);
        bitmaps.evictAll();
        sharp = null;
    }
}
