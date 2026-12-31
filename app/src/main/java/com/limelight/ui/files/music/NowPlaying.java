package com.limelight.ui.files.music;

import android.app.Activity;
import android.content.res.Configuration;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.media3.common.Player;

import com.limelight.files.FileItem;
import com.limelight.files.RemotePath;
import com.limelight.files.play.Music;
import com.limelight.ui.files.Clock;
import com.limelight.ui.files.FileActions;
import com.limelight.ui.files.Glyph;
import com.limelight.ui.files.Parts;
import com.limelight.ui.files.SeekLine;
import com.limelight.ui.files.Thumbs;
import com.limelight.ui.files.ViewerBar;
import com.limelight.ui.files.sheet.Sheet;
import com.limelight.ui.files.sheet.SheetAction;
import com.limelight.ui.keys.PanelStyle;

import java.util.Collections;
import java.util.List;

public final class NowPlaying extends LinearLayout implements Music.Listener {
    private static final int TICK_MS = 250;
    private static final int UP_NEXT = 40;

    private final FileActions actions;
    private final Runnable close;
    private final ViewerBar bar;
    private final LinearLayout page;
    private final FrameLayout coverRoom;
    private final CoverView cover;
    private final LinearLayout side;
    private final TextView title;
    private final TextView artist;
    private final TextView problem;
    private final SeekLine line;
    private final TextView now;
    private final TextView whole;
    private final ImageView play;
    private final ImageView shuffle;
    private final ImageView repeat;
    private final ImageView previous;
    private final ImageView next;
    private final ProgressBar busy;
    private String playing = "";
    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            showTime();
            postDelayed(this, TICK_MS);
        }
    };

    public NowPlaying(Activity activity, Thumbs thumbs, FileActions actions, Runnable close) {
        super(activity);
        this.actions = actions;
        this.close = close;
        setOrientation(VERTICAL);
        setBackgroundColor(Parts.BACK);
        setClickable(true);
        bar = new ViewerBar(activity, "Back to the files", close);
        bar.button(Glyph.QUEUE, "Up next", this::showQueue);
        bar.button(Glyph.MORE, "More", () -> {
            Music music = Music.current();
            if (music != null) {
                actions.viewerMenu(music.item(), thumbs, Collections.singletonList(new SheetAction(Glyph.CLOSE, "Stop the music", Music::close)));
            }
        });
        addView(bar);
        ScrollView scroll = new ScrollView(activity);
        scroll.setFillViewport(true);
        page = new LinearLayout(activity);
        page.setGravity(Gravity.CENTER);
        scroll.addView(page);
        addView(scroll, new LayoutParams(Parts.FILL, 0, 1f));
        coverRoom = new FrameLayout(activity);
        cover = new CoverView(activity, 88, 20);
        coverRoom.addView(cover, Parts.placed(Parts.WRAP, Parts.WRAP, Gravity.CENTER));
        page.addView(coverRoom);
        side = Parts.column(activity);
        side.setGravity(Gravity.CENTER);
        title = Parts.text(activity, 22, PanelStyle.TEXT);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        title.setGravity(Gravity.CENTER);
        title.setMaxLines(2);
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setLineSpacing(0, 1.1f);
        side.addView(title);
        artist = Parts.text(activity, 15, PanelStyle.TEXT_DIM);
        artist.setGravity(Gravity.CENTER);
        artist.setMaxLines(1);
        artist.setEllipsize(TextUtils.TruncateAt.END);
        side.addView(artist, Parts.spaced(activity, Parts.WRAP, Parts.WRAP, 0, 8));
        problem = Parts.text(activity, 14, PanelStyle.WARN);
        problem.setGravity(Gravity.CENTER);
        problem.setLineSpacing(0, 1.2f);
        side.addView(problem, Parts.spaced(activity, Parts.WRAP, Parts.WRAP, 0, 10));
        line = new SeekLine(activity, new SeekLine.Listener() {
            @Override
            public void onSeeking(long to) {
                now.setText(Clock.text(to));
            }

            @Override
            public void onSeek(long to) {
                Music music = Music.current();
                if (music != null) {
                    music.player().seekTo(to);
                }
            }
        });
        side.addView(line, Parts.spaced(activity, Parts.FILL, Parts.dp(this, 44), 0, 16));
        LinearLayout times = Parts.row(activity);
        now = Parts.text(activity, 12, PanelStyle.TEXT_DIM);
        whole = Parts.text(activity, 12, PanelStyle.TEXT_DIM);
        whole.setGravity(Gravity.END);
        times.addView(now, Parts.rest());
        times.addView(whole, Parts.rest());
        times.setPadding(Parts.dp(this, 7), 0, Parts.dp(this, 7), 0);
        side.addView(times, new LayoutParams(Parts.FILL, Parts.WRAP));
        LinearLayout keys = Parts.row(activity);
        shuffle = Parts.icon(activity, Glyph.SHUFFLE, "Shuffle", v -> with(Music::toggleShuffle));
        previous = key(Glyph.PREVIOUS, "Previous song", 26, Music::previous);
        play = key(Glyph.PLAY, "Play", 32, Music::toggle);
        next = key(Glyph.NEXT, "Next song", 26, Music::next);
        repeat = Parts.icon(activity, Glyph.REPEAT, "Repeat", v -> with(Music::nextRepeat));
        int large = Parts.dp(this, 68);
        FrameLayout heart = new FrameLayout(activity);
        play.setBackground(Parts.press(activity, PanelStyle.LIGHT, 34));
        heart.addView(play, Parts.placed(large, large, Gravity.CENTER));
        busy = new ProgressBar(activity);
        busy.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        heart.addView(busy, Parts.placed(Parts.dp(this, 80), Parts.dp(this, 80), Gravity.CENTER));
        for (View view : new View[]{shuffle, previous, heart, next, repeat}) {
            LinearLayout cell = Parts.row(activity);
            cell.setGravity(Gravity.CENTER);
            cell.addView(view);
            keys.addView(cell, new LayoutParams(0, Parts.WRAP, view == heart ? 1.6f : 1f));
        }
        side.addView(keys, Parts.spaced(activity, Parts.FILL, Parts.dp(this, 88), 0, 12));
        page.addView(side);
        arrange(getResources().getConfiguration());
    }

    private interface Doing {
        void run(Music music);
    }

    private static void with(Doing doing) {
        Music music = Music.current();
        if (music != null) {
            doing.run(music);
        }
    }

    private ImageView key(String glyph, String words, int size, Doing doing) {
        ImageView view = Parts.icon(getContext(), glyph, words, v -> with(doing));
        view.setImageDrawable(new Glyph(getContext(), glyph, size, PanelStyle.TEXT));
        return view;
    }

    private void arrange(Configuration look) {
        boolean wide = look.screenWidthDp > look.screenHeightDp;
        page.setOrientation(wide ? HORIZONTAL : VERTICAL);
        int pad = Parts.dp(this, 24);
        page.setPadding(pad, Parts.dp(this, 8), pad, pad);
        int size = Parts.dp(this, wide ? Math.max(120, Math.min(320, look.screenHeightDp - 130))
                : Math.max(140, Math.min(360, Math.min(look.screenWidthDp - 64, look.screenHeightDp - 440))));
        cover.setLayoutParams(Parts.placed(size, size, Gravity.CENTER));
        coverRoom.setLayoutParams(wide ? new LayoutParams(Parts.WRAP, Parts.WRAP) : new LayoutParams(Parts.FILL, Parts.WRAP));
        LayoutParams beside = new LayoutParams(wide ? 0 : Math.min(Parts.dp(this, 460), Parts.dp(this, look.screenWidthDp - 48)), Parts.WRAP, wide ? 1f : 0f);
        beside.leftMargin = wide ? Parts.dp(this, 40) : 0;
        beside.topMargin = wide ? 0 : Parts.dp(this, 28);
        side.setLayoutParams(beside);
    }

    @Override
    protected void onConfigurationChanged(Configuration look) {
        super.onConfigurationChanged(look);
        arrange(look);
    }

    @Override
    public void onMusicChanged() {
        Music music = Music.current();
        if (music == null) {
            post(close);
            return;
        }
        FileItem item = music.item();
        bar.words("Now playing", RemotePath.name(item.folder));
        cover.show(music.cover());
        title.setText(music.title());
        artist.setText(music.artist());
        problem.setText(music.problem());
        Parts.show(problem, music.problem() != null);
        boolean going = music.isPlaying();
        String wanted = going ? Glyph.PAUSE : Glyph.PLAY;
        if (!wanted.equals(playing)) {
            playing = wanted;
            Parts.change(play, wanted, going ? "Pause" : "Play");
            play.setImageDrawable(new Glyph(getContext(), wanted, 32, PanelStyle.TEXT_DARK));
        }
        Player player = music.player();
        Parts.show(busy, going && player.getPlaybackState() == Player.STATE_BUFFERING);
        mode(shuffle, Glyph.SHUFFLE, player.getShuffleModeEnabled(), player.getShuffleModeEnabled() ? "Shuffle is on" : "Shuffle is off");
        int mode = player.getRepeatMode();
        mode(repeat, mode == Player.REPEAT_MODE_ONE ? Glyph.REPEAT_ONE : Glyph.REPEAT, mode != Player.REPEAT_MODE_OFF,
                mode == Player.REPEAT_MODE_ONE ? "Repeats this song" : mode == Player.REPEAT_MODE_ALL ? "Repeats all songs" : "Repeat is off");
        next.setEnabled(player.hasNextMediaItem());
        next.setAlpha(player.hasNextMediaItem() ? 1f : 0.35f);
        showTime();
    }

    private void mode(ImageView view, String glyph, boolean on, String words) {
        if (words.contentEquals(String.valueOf(view.getContentDescription()))) {
            return;
        }
        Parts.change(view, glyph, words);
        view.setImageDrawable(new Glyph(getContext(), glyph, 22, on ? PanelStyle.TEXT_DARK : PanelStyle.TEXT));
        view.setBackground(Parts.press(getContext(), on ? PanelStyle.LIGHT : 0, 24));
    }

    private void showTime() {
        Music music = Music.current();
        if (music == null) {
            return;
        }
        Player player = music.player();
        long length = Math.max(0, player.getDuration());
        line.set(player.getCurrentPosition(), player.getBufferedPosition(), length);
        if (!line.isHolding()) {
            now.setText(Clock.text(player.getCurrentPosition()));
        }
        whole.setText(length > 0 ? Clock.text(length) : "");
    }

    private void showQueue() {
        Music music = Music.current();
        if (music == null) {
            return;
        }
        List<Integer> coming = music.upNext(UP_NEXT);
        Sheet sheet = actions.sheet().title("Up next");
        if (coming.isEmpty()) {
            sheet.text("This is the last song.");
        }
        for (int number : coming) {
            sheet.row(Glyph.MUSIC, RemotePath.stem(music.song(number).name), null, false, () -> {
                if (Music.current() == music) {
                    music.pick(number);
                }
            });
        }
        sheet.show();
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
