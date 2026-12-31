package com.limelight.ui.files.video;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.limelight.ui.files.Clock;
import com.limelight.ui.files.Glyph;
import com.limelight.ui.files.Parts;
import com.limelight.ui.files.SeekLine;
import com.limelight.ui.keys.PanelStyle;

final class VideoControls extends FrameLayout {
    interface Actions {
        void back();

        void more();

        void toggle();

        void previous();

        void next();

        void jump(boolean forward);

        void seek(long to);

        void lock();

        void speed();

        void tracks();

        void fill();

        void turn();

        void window();

        void touched();
    }

    private final TextView name;
    private final TextView place;
    private final LinearLayout top;
    private final LinearLayout middle;
    private final LinearLayout bottom;
    private final ImageView play;
    private final ImageView previous;
    private final ImageView next;
    private final TextView now;
    private final TextView whole;
    private final SeekLine line;
    private final LinearLayout tools;
    private final View window;
    private final View turn;
    private final View fill;
    private final TextView speed;
    private String playing = "";

    VideoControls(Context context, Actions actions) {
        super(context);
        setBackgroundColor(0x59000000);
        setClickable(false);
        top = Parts.row(context);
        top.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xB3000000, 0}));
        top.addView(Parts.icon(context, Glyph.BACK, "Close video", v -> actions.back()));
        LinearLayout words = Parts.column(context);
        name = Parts.line(context, 16, PanelStyle.TEXT, TextUtils.TruncateAt.MIDDLE);
        place = Parts.line(context, 12, 0xFFC8C8C8, TextUtils.TruncateAt.END);
        words.addView(name);
        words.addView(place, Parts.spaced(context, Parts.FILL, Parts.WRAP, 0, 3));
        top.addView(words, Parts.rest());
        window = Parts.icon(context, Glyph.WINDOW, "Small window", v -> actions.window());
        top.addView(window);
        top.addView(Parts.icon(context, Glyph.MORE, "More", v -> actions.more()));
        addView(top, Parts.placed(Parts.FILL, Parts.WRAP, Gravity.TOP));

        middle = Parts.row(context);
        middle.setGravity(Gravity.CENTER);
        previous = round(Glyph.PREVIOUS, "Previous video", 48, 24, v -> actions.previous());
        next = round(Glyph.NEXT, "Next video", 48, 24, v -> actions.next());
        play = round(Glyph.PLAY, "Play", 72, 34, v -> actions.toggle());
        play.setBackground(Parts.press(context, 0x99161616, 36));
        add(previous);
        add(round(Glyph.BACK_TEN, "Back 10 seconds", 52, 30, v -> actions.jump(false)));
        add(play);
        add(round(Glyph.ON_TEN, "On 10 seconds", 52, 30, v -> actions.jump(true)));
        add(next);
        addView(middle, Parts.placed(Parts.FILL, Parts.WRAP, Gravity.CENTER));

        bottom = Parts.column(context);
        bottom.setBackground(new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP, new int[]{0xB3000000, 0}));
        LinearLayout times = Parts.row(context);
        now = Parts.text(context, 13, PanelStyle.TEXT);
        whole = Parts.text(context, 13, 0xFFC8C8C8);
        now.setMinWidth(Parts.dp(this, 44));
        now.setGravity(Gravity.END);
        whole.setMinWidth(Parts.dp(this, 44));
        line = new SeekLine(context, new SeekLine.Listener() {
            @Override
            public void onSeeking(long to) {
                now.setText(Clock.text(to));
                actions.touched();
            }

            @Override
            public void onSeek(long to) {
                actions.seek(to);
            }
        });
        times.addView(now);
        LinearLayout.LayoutParams rest = Parts.rest();
        rest.leftMargin = rest.rightMargin = Parts.dp(this, 6);
        times.addView(line, rest);
        times.addView(whole);
        bottom.addView(times, new LinearLayout.LayoutParams(Parts.FILL, Parts.dp(this, 44)));
        tools = new LinearLayout(context);
        tool(Glyph.LOCK, "Lock", v -> actions.lock());
        speed = label(tool(Glyph.SPEED, "Speed", v -> actions.speed()));
        tool(Glyph.CAPTIONS, "Subtitles", v -> actions.tracks());
        fill = tool(Glyph.SPREAD, "Fill", v -> actions.fill());
        turn = tool(Glyph.TURN, "Turn", v -> actions.turn());
        bottom.addView(tools, new LinearLayout.LayoutParams(Parts.FILL, Parts.WRAP));
        addView(bottom, Parts.placed(Parts.FILL, Parts.WRAP, Gravity.BOTTOM));
    }

    private void add(View view) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(Parts.WRAP, Parts.WRAP);
        params.leftMargin = params.rightMargin = Parts.dp(this, 5);
        middle.addView(view, params);
    }

    private ImageView round(String glyph, String words, int side, int size, View.OnClickListener action) {
        ImageView view = Parts.icon(getContext(), glyph, words, action);
        view.setImageDrawable(new Glyph(getContext(), glyph, size, PanelStyle.TEXT));
        view.setBackground(Parts.press(getContext(), 0, side / 2f));
        view.setLayoutParams(new LayoutParams(Parts.dp(this, side), Parts.dp(this, side), Gravity.CENTER));
        view.setMinimumWidth(Parts.dp(this, side));
        view.setMinimumHeight(Parts.dp(this, side));
        return view;
    }

    private View tool(String glyph, String words, View.OnClickListener action) {
        View tile = Parts.tile(getContext(), glyph, words, 0, action);
        tools.addView(tile, new LinearLayout.LayoutParams(0, Parts.WRAP, 1f));
        return tile;
    }

    private static TextView label(View tile) {
        return (TextView) ((LinearLayout) tile).getChildAt(1);
    }

    void edges(int left, int up, int right, int down) {
        int side = Parts.dp(this, 4);
        top.setPadding(left + side, up + side, right + side, Parts.dp(this, 20));
        bottom.setPadding(left + side * 3, Parts.dp(this, 16), right + side * 3, down + side);
    }

    int roomBelow() {
        return bottom.getHeight() - Parts.dp(this, 10);
    }

    void name(String words, String detail) {
        name.setText(words);
        place.setText(detail);
        Parts.show(place, !detail.isEmpty());
    }

    void neighbours(boolean before, boolean after, boolean any) {
        for (ImageView view : new ImageView[]{previous, next}) {
            boolean on = view == previous ? before : after;
            view.setVisibility(any ? VISIBLE : GONE);
            view.setEnabled(on);
            view.setAlpha(on ? 1f : 0.35f);
        }
    }

    void state(boolean isPlaying, boolean isOver) {
        String wanted = isOver ? Glyph.REFRESH : isPlaying ? Glyph.PAUSE : Glyph.PLAY;
        if (!wanted.equals(playing)) {
            playing = wanted;
            String words = isOver ? "Watch again" : isPlaying ? "Pause" : "Play";
            Parts.change(play, wanted, words);
            play.setImageDrawable(new Glyph(getContext(), wanted, 34, PanelStyle.TEXT));
        }
    }

    void time(long at, long loaded, long total) {
        line.set(at, loaded, total);
        if (!line.isHolding()) {
            now.setText(Clock.text(at));
        }
        whole.setText(total > 0 ? Clock.text(total) : "");
    }

    void canTurn(boolean can) {
        Parts.show(turn, can);
    }

    void canShrink(boolean can) {
        Parts.show(window, can);
    }

    void filled(boolean on, boolean can) {
        fill.setEnabled(can);
        fill.setAlpha(can ? 1f : 0.35f);
        ImageView icon = (ImageView) ((LinearLayout) fill).getChildAt(0);
        icon.setImageDrawable(new Glyph(getContext(), on ? Glyph.SHRINK : Glyph.SPREAD, 22, PanelStyle.TEXT));
        label(fill).setText(on ? "Fit" : "Fill");
        fill.setContentDescription(on ? "Show the whole picture" : "Fill the screen");
    }

    void speed(String words) {
        speed.setText(words);
    }

    void focusPlay() {
        play.requestFocus();
    }
}
