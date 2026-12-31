package com.limelight.ui.files.pdf;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.pdf.PdfRenderer;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;

import com.limelight.LimeLog;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;

final class PdfPages {
    interface Opener {
        ParcelFileDescriptor open() throws IOException;
    }

    interface Opened {
        void onOpened(int count, float firstRatio);

        void onFailed(Exception problem);
    }

    interface Painted {
        void onPainted(Bitmap bitmap, float ratio);
    }

    static final class Piece {
        final int page;
        final RectF place;

        Piece(int page, RectF place) {
            this.page = page;
            this.place = place;
        }
    }

    private final Context context;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private ParcelFileDescriptor file;
    private PdfRenderer renderer;
    private volatile boolean closed;

    PdfPages(Context context) {
        this.context = context.getApplicationContext();
    }

    void open(Opener opener, Opened opened) {
        run(() -> {
            try {
                file = opener.open();
                int count;
                float ratio = 1.414f;
                synchronized (PdfLibrary.LOCK) {
                    renderer = PdfLibrary.open(context, file);
                    count = renderer.getPageCount();
                    if (count > 0) {
                        try (PdfRenderer.Page page = renderer.openPage(0)) {
                            ratio = (float) page.getHeight() / Math.max(1, page.getWidth());
                        }
                    }
                }
                float first = ratio;
                tell(() -> opened.onOpened(count, first));
            } catch (IOException | RuntimeException e) {
                LimeLog.warning("PDF: " + e.getClass().getSimpleName());
                tell(() -> opened.onFailed(e));
            }
        });
    }

    void paint(int number, int width, Painted painted) {
        draw(() -> {
            try (PdfRenderer.Page page = renderer.openPage(number)) {
                float ratio = (float) page.getHeight() / Math.max(1, page.getWidth());
                Bitmap bitmap = Bitmap.createBitmap(width, Math.max(1, Math.round(width * ratio)), Bitmap.Config.ARGB_8888);
                bitmap.eraseColor(0xFFFFFFFF);
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
                tell(() -> painted.onPainted(bitmap, ratio));
            } catch (RuntimeException | OutOfMemoryError e) {
                LimeLog.warning("PDF page: " + e.getClass().getSimpleName());
                tell(() -> painted.onPainted(null, 0));
            }
        });
    }

    void paintPieces(int width, int height, List<Piece> pieces, Painted painted) {
        draw(() -> {
            try {
                Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
                Canvas canvas = new Canvas(bitmap);
                Paint white = new Paint();
                white.setColor(0xFFFFFFFF);
                for (Piece piece : pieces) {
                    try (PdfRenderer.Page page = renderer.openPage(piece.page)) {
                        float scale = piece.place.width() / page.getWidth();
                        Matrix matrix = new Matrix();
                        matrix.setScale(scale, scale);
                        matrix.postTranslate(piece.place.left, piece.place.top);
                        Rect clip = new Rect();
                        piece.place.roundOut(clip);
                        if (clip.intersect(0, 0, width, height)) {
                            canvas.drawRect(clip, white);
                            page.render(bitmap, clip, matrix, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
                        }
                    }
                }
                tell(() -> painted.onPainted(bitmap, 0));
            } catch (RuntimeException | OutOfMemoryError e) {
                LimeLog.warning("PDF zoom: " + e.getClass().getSimpleName());
                tell(() -> painted.onPainted(null, 0));
            }
        });
    }

    private void tell(Runnable news) {
        main.post(() -> {
            if (!closed) {
                news.run();
            }
        });
    }

    private void draw(Runnable work) {
        run(() -> {
            synchronized (PdfLibrary.LOCK) {
                work.run();
            }
        });
    }

    private void run(Runnable work) {
        try {
            worker.execute(() -> {
                if (!closed) {
                    work.run();
                }
            });
        } catch (RejectedExecutionException e) {
            LimeLog.info("The PDF is already closed");
        }
    }

    void close() {
        if (closed) {
            return;
        }
        closed = true;
        worker.execute(() -> {
            if (renderer != null) {
                synchronized (PdfLibrary.LOCK) {
                    renderer.close();
                }
            } else if (file != null) {
                try {
                    file.close();
                } catch (IOException e) {
                    LimeLog.info("The PDF was already closed");
                }
            }
        });
        worker.shutdown();
    }
}
