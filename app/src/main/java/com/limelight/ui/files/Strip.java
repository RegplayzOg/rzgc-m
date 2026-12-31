package com.limelight.ui.files;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.drawable.ClipDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.LayerDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import com.limelight.ui.keys.PanelStyle;

public final class Strip extends LinearLayout {
    private final TextView title;
    private final TextView detail;
    private final ProgressBar bar;
    private final TextView first;
    private final TextView second;

    public Strip(Context context) {
        super(context);
        setOrientation(VERTICAL);
        setBackgroundColor(Parts.BAR);
        bar = bar(context, PanelStyle.LIGHT);
        bar.setMax(100);
        addView(bar, new LayoutParams(Parts.FILL, Parts.dp(this, 3)));
        LinearLayout row = Parts.row(context);
        row.setMinimumHeight(Parts.dp(this, 56));
        row.setPadding(Parts.dp(this, 16), Parts.dp(this, 6), Parts.dp(this, 8), Parts.dp(this, 6));
        LinearLayout words = Parts.column(context);
        title = Parts.line(context, 14, PanelStyle.TEXT, TextUtils.TruncateAt.MIDDLE);
        detail = Parts.line(context, 12, PanelStyle.TEXT_DIM, TextUtils.TruncateAt.END);
        detail.setSingleLine(false);
        detail.setMaxLines(2);
        words.addView(title);
        words.addView(detail, Parts.spaced(context, Parts.FILL, Parts.WRAP, 0, 3));
        row.addView(words, Parts.rest());
        first = Parts.button(context, "", false, null);
        second = Parts.button(context, "", true, null);
        row.addView(first, Parts.spaced(context, Parts.WRAP, Parts.dp(this, 44), 8, 0));
        row.addView(second, Parts.spaced(context, Parts.WRAP, Parts.dp(this, 44), 8, 0));
        addView(row);
        setVisibility(GONE);
    }

    public static ProgressBar bar(Context context, int color) {
        ProgressBar bar = new ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal);
        LayerDrawable look = new LayerDrawable(new Drawable[]{
                Parts.round(context, PanelStyle.TRACK, 3),
                new ClipDrawable(Parts.round(context, color, 3), Gravity.START, ClipDrawable.HORIZONTAL)});
        look.setId(0, android.R.id.background);
        look.setId(1, android.R.id.progress);
        bar.setProgressDrawable(look);
        bar.setIndeterminateTintList(ColorStateList.valueOf(color));
        return bar;
    }

    public void words(String top, String below) {
        title.setText(top);
        detail.setText(below);
        Parts.show(detail, below != null && !below.isEmpty());
    }

    public void progress(int percent) {
        bar.setVisibility(percent < 0 ? INVISIBLE : VISIBLE);
        bar.setProgress(Math.max(0, percent));
    }

    public void buttons(String one, OnClickListener onOne, String two, OnClickListener onTwo) {
        set(first, one, onOne);
        set(second, two, onTwo);
    }

    private static void set(TextView button, String words, View.OnClickListener action) {
        Parts.show(button, words != null);
        if (words != null) {
            button.setText(words);
            button.setOnClickListener(action);
        }
    }
}
