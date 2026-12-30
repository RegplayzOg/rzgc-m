package com.limelight.ui.files;

import android.content.Context;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import com.limelight.files.FileItem;
import com.limelight.files.Problems;
import com.limelight.files.RemoteFiles;
import com.limelight.files.Sizes;
import com.limelight.ui.keys.PanelStyle;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

final class TextViewer extends LinearLayout {
    static final int LIMIT = 192 << 10;

    private final TextView body;
    private final TextView note;
    private final ProgressBar busy;

    TextViewer(Context context, Desk desk, FileItem item, PictureViewer.Actions actions) {
        super(context);
        setOrientation(VERTICAL);
        setBackgroundColor(Parts.BACK);
        setClickable(true);
        LinearLayout bar = Parts.row(context);
        bar.setBackgroundColor(Parts.BAR);
        bar.setMinimumHeight(Parts.dp(this, 56));
        bar.addView(Parts.icon(context, Glyph.BACK, "Close text", v -> actions.close()));
        LinearLayout words = Parts.column(context);
        TextView name = Parts.line(context, 15, PanelStyle.TEXT, TextUtils.TruncateAt.MIDDLE);
        name.setText(item.name);
        note = Parts.line(context, 12, PanelStyle.TEXT_DIM, TextUtils.TruncateAt.END);
        note.setText(Sizes.size(item.size));
        words.addView(name);
        words.addView(note, Parts.spaced(context, Parts.FILL, Parts.WRAP, 0, 2));
        bar.addView(words, Parts.rest());
        bar.addView(Parts.icon(context, Glyph.DOWNLOAD, "Download", v -> actions.download(item)));
        bar.addView(Parts.icon(context, Glyph.MORE, "More", v -> actions.more(item)));
        addView(bar);
        FrameLayout frame = new FrameLayout(context);
        ScrollView scroll = new ScrollView(context);
        body = Parts.text(context, 13, PanelStyle.TEXT);
        body.setTypeface(Typeface.MONOSPACE);
        body.setLineSpacing(0, 1.25f);
        body.setTextIsSelectable(true);
        int side = Parts.dp(this, 16);
        body.setPadding(side, side, side, side);
        scroll.addView(body);
        frame.addView(scroll);
        busy = new ProgressBar(context);
        frame.addView(busy, new FrameLayout.LayoutParams(Parts.WRAP, Parts.WRAP, Gravity.CENTER));
        addView(frame, new LayoutParams(Parts.FILL, 0, 1f));
        desk.ask(files -> read(files, item), text -> {
            busy.setVisibility(GONE);
            body.setText(text.isEmpty() ? "This file is empty." : text);
            if (item.size > LIMIT) {
                note.setText("Only the start is shown. Download it to see all " + Sizes.size(item.size));
            }
        }, e -> {
            busy.setVisibility(GONE);
            body.setText(Problems.text(e));
        });
    }

    String getText() {
        return body.getText().toString();
    }

    private static String read(RemoteFiles files, FileItem item) throws IOException {
        byte[] data = new byte[LIMIT];
        int length = 0;
        try (RemoteFiles.Part part = files.open(item.path(), 0, LIMIT - 1, null)) {
            int got;
            while (length < LIMIT && (got = part.stream.read(data, length, LIMIT - length)) > 0) {
                length += got;
            }
            return decode(Arrays.copyOf(data, length), part.total > length);
        }
    }

    private static boolean starts(byte[] data, int... mark) {
        for (int i = 0; i < mark.length; i++) {
            if (data.length <= i || (data[i] & 0xFF) != mark[i]) {
                return false;
            }
        }
        return true;
    }

    static String decode(byte[] data, boolean cut) {
        if (starts(data, 0xFF, 0xFE)) {
            return new String(data, 2, data.length - 2 & ~1, StandardCharsets.UTF_16LE);
        }
        if (starts(data, 0xFE, 0xFF)) {
            return new String(data, 2, data.length - 2 & ~1, StandardCharsets.UTF_16BE);
        }
        int from = starts(data, 0xEF, 0xBB, 0xBF) ? 3 : 0;
        for (int end = data.length; end >= from && end >= data.length - (cut ? 3 : 0); end--) {
            try {
                return StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(data, from, end - from)).toString();
            } catch (CharacterCodingException e) {
                continue;
            }
        }
        return new String(data, Charset.forName("windows-1252"));
    }
}
