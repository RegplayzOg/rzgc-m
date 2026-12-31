package com.limelight.ui.files.music;

import android.content.Context;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.view.Gravity;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import com.limelight.files.play.Music;
import com.limelight.ui.files.Glyph;
import com.limelight.ui.files.Parts;
import com.limelight.ui.files.Strip;
import com.limelight.ui.keys.PanelStyle;

public final class MusicBar extends LinearLayout implements Music.Listener {
    private static final int TICK_MS = 500;

    private final CoverView cover;
    private final TextView title;
    private final TextView artist;
    private final ImageView play;
    private final ProgressBar line;
    private String playing = "";
    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            showTime();
            postDelayed(this, TICK_MS);
        }
    };

    public MusicBar(Context context, Runnable open) {
        super(context);
        setOrientation(VERTICAL);
        setBackgroundColor(Parts.BAR);
        line = Strip.bar(context, PanelStyle.LIGHT);
        line.setMax(1000);
        line.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        addView(line, new LayoutParams(Parts.FILL, Parts.dp(this, 2)));
        LinearLayout row = Parts.row(context);
        row.setMinimumHeight(Parts.dp(this, 64));
        row.setPadding(Parts.dp(this, 12), 0, Parts.dp(this, 4), 0);
        row.setBackground(Parts.press(context, 0, 0));
        row.setFocusable(true);
        row.setContentDescription("Now playing. Tap to open the player");
        row.setOnClickListener(v -> open.run());
        cover = new CoverView(context, 22, 8);
        int side = Parts.dp(this, 44);
        row.addView(cover, new LayoutParams(side, side));
        LinearLayout words = Parts.column(context);
        title = Parts.line(context, 15, PanelStyle.TEXT, TextUtils.TruncateAt.END);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        artist = Parts.line(context, 12, PanelStyle.TEXT_DIM, TextUtils.TruncateAt.END);
        words.addView(title);
        words.addView(artist, Parts.spaced(context, Parts.FILL, Parts.WRAP, 0, 4));
        LayoutParams rest = Parts.rest();
        rest.leftMargin = Parts.dp(this, 12);
        row.addView(words, rest);
        play = Parts.icon(context, Glyph.PAUSE, "Pause", v -> {
            Music music = Music.current();
            if (music != null) {
                music.toggle();
            }
        });
        row.addView(play);
        row.addView(Parts.icon(context, Glyph.CLOSE, "Stop the music", v -> Music.close()));
        row.setGravity(Gravity.CENTER_VERTICAL);
        addView(row);
        onMusicChanged();
    }

    @Override
    public void onMusicChanged() {
        Music music = Music.current();
        Parts.show(this, music != null);
        if (music == null) {
            return;
        }
        cover.show(music.cover());
        title.setText(music.title());
        artist.setText(music.problem() == null ? music.artist() : music.problem());
        String wanted = music.isPlaying() ? Glyph.PAUSE : Glyph.PLAY;
        if (!wanted.equals(playing)) {
            playing = wanted;
            Parts.change(play, wanted, music.isPlaying() ? "Pause" : "Play");
        }
        showTime();
    }

    private void showTime() {
        Music music = Music.current();
        if (music != null) {
            long length = music.player().getDuration();
            line.setProgress(length <= 0 ? 0 : (int) (music.player().getCurrentPosition() * 1000 / length));
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        Music.addListener(this);
        onMusicChanged();
        post(tick);
    }

    @Override
    protected void onDetachedFromWindow() {
        removeCallbacks(tick);
        Music.removeListener(this);
        super.onDetachedFromWindow();
    }
}
