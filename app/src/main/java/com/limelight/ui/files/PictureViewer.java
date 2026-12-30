package com.limelight.ui.files;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.ImageDecoder;
import android.graphics.drawable.AnimatedImageDrawable;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import com.limelight.files.FileItem;
import com.limelight.files.Problems;
import com.limelight.files.RemoteFiles;
import com.limelight.ui.keys.PanelStyle;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.List;

final class PictureViewer extends FrameLayout {
    interface Actions {
        void close();

        void download(FileItem item);

        void more(FileItem item);
    }

    static final long LIMIT = 64L << 20;

    private static final int MAX_SIDE = 4096;

    private final Desk desk;
    private final Thumbs thumbs;
    private final List<FileItem> items;
    private final ZoomPicture picture;
    private final LinearLayout bar;
    private final TextView name;
    private final TextView detail;
    private final TextView problem;
    private final ProgressBar busy;
    private int index;

    PictureViewer(Context context, Desk desk, Thumbs thumbs, List<FileItem> items, int start, Actions actions) {
        super(context);
        this.desk = desk;
        this.thumbs = thumbs;
        this.items = items;
        setBackgroundColor(0xFF000000);
        setClickable(true);
        setFocusableInTouchMode(true);
        picture = new ZoomPicture(context, new ZoomPicture.Listener() {
            @Override
            public void onTap() {
                bar.setVisibility(bar.getVisibility() == VISIBLE ? GONE : VISIBLE);
            }

            @Override
            public void onSwipe(int direction) {
                step(direction);
            }
        });
        addView(picture, new LayoutParams(Parts.FILL, Parts.FILL));
        busy = new ProgressBar(context);
        addView(busy, new LayoutParams(Parts.WRAP, Parts.WRAP, Gravity.CENTER));
        problem = Parts.text(context, 15, PanelStyle.TEXT);
        problem.setGravity(Gravity.CENTER);
        int side = Parts.dp(this, 32);
        problem.setPadding(side, side, side, side);
        addView(problem, new LayoutParams(Parts.FILL, Parts.WRAP, Gravity.CENTER));
        bar = Parts.row(context);
        bar.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xD9000000, 0x99000000, 0}));
        bar.setPadding(0, 0, 0, Parts.dp(this, 16));
        bar.addView(Parts.icon(context, Glyph.BACK, "Close picture", v -> actions.close()));
        LinearLayout words = Parts.column(context);
        name = Parts.line(context, 15, PanelStyle.TEXT, TextUtils.TruncateAt.MIDDLE);
        detail = Parts.line(context, 12, PanelStyle.TEXT_DIM, TextUtils.TruncateAt.END);
        words.addView(name);
        words.addView(detail, Parts.spaced(context, Parts.FILL, Parts.WRAP, 0, 2));
        bar.addView(words, Parts.rest());
        bar.addView(Parts.icon(context, Glyph.DOWNLOAD, "Download", v -> actions.download(items.get(index))));
        bar.addView(Parts.icon(context, Glyph.MORE, "More", v -> actions.more(items.get(index))));
        addView(bar, new LayoutParams(Parts.FILL, Parts.WRAP, Gravity.TOP));
        show(start);
    }

    void step(int by) {
        int next = index + by;
        if (next >= 0 && next < items.size()) {
            show(next);
        }
    }

    int getIndex() {
        return index;
    }

    private void show(int number) {
        index = number;
        FileItem item = items.get(number);
        name.setText(item.name);
        detail.setText((number + 1) + " of " + items.size());
        problem.setVisibility(GONE);
        Bitmap small = thumbs.known(item, ItemView.GRID_THUMB);
        if (small == null) {
            small = thumbs.known(item, ItemView.LIST_THUMB);
        }
        picture.show(small == null ? null : new BitmapDrawable(getResources(), small), false);
        if (item.size > LIMIT) {
            fail(number, "This picture is too big to show here. Download it to see it.");
            return;
        }
        busy.setVisibility(VISIBLE);
        desk.ask(files -> index == number ? decode(files, item) : null, drawable -> {
            if (index == number && drawable != null) {
                busy.setVisibility(GONE);
                picture.show(drawable, true);
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && drawable instanceof AnimatedImageDrawable) {
                    ((AnimatedImageDrawable) drawable).start();
                }
            }
        }, e -> fail(number, Problems.isFinal(e) || !(e instanceof BadPicture) ? Problems.text(e)
                : "Your phone can't show this picture. Download it to open it in another app."));
    }

    private void fail(int number, String words) {
        if (index == number) {
            busy.setVisibility(GONE);
            problem.setText(words);
            problem.setVisibility(VISIBLE);
        }
    }

    private static final class BadPicture extends IOException {
        private static final long serialVersionUID = 1L;

        BadPicture(Throwable cause) {
            super(cause);
        }
    }

    private Drawable decode(RemoteFiles files, FileItem item) throws IOException {
        ByteArrayOutputStream data = new ByteArrayOutputStream((int) Math.max(1024, Math.min(LIMIT, item.size)));
        try (RemoteFiles.Part part = files.open(item.path(), 0, -1, null)) {
            byte[] buffer = new byte[64 << 10];
            int got;
            while ((got = part.stream.read(buffer)) > 0 && data.size() <= LIMIT) {
                data.write(buffer, 0, got);
            }
        }
        byte[] bytes = data.toByteArray();
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                return ImageDecoder.decodeDrawable(ImageDecoder.createSource(ByteBuffer.wrap(bytes)), (decoder, info, source) -> {
                    int longest = Math.max(info.getSize().getWidth(), info.getSize().getHeight());
                    int sample = 1;
                    while (longest / sample > MAX_SIDE) {
                        sample *= 2;
                    }
                    decoder.setTargetSampleSize(sample);
                });
            }
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(bytes, 0, bytes.length, options);
            options.inSampleSize = 1;
            while (Math.max(options.outWidth, options.outHeight) / options.inSampleSize > MAX_SIDE) {
                options.inSampleSize *= 2;
            }
            options.inJustDecodeBounds = false;
            Bitmap bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.length, options);
            if (bitmap == null) {
                throw new BadPicture(null);
            }
            return new BitmapDrawable(getResources(), bitmap);
        } catch (IOException | OutOfMemoryError e) {
            throw new BadPicture(e);
        }
    }

    @Override
    public boolean onKeyDown(int code, KeyEvent event) {
        if (code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT) {
            step(code == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : -1);
            return true;
        }
        return super.onKeyDown(code, event);
    }

    @Override
    protected void onDetachedFromWindow() {
        index = -1;
        super.onDetachedFromWindow();
    }
}
