package com.limelight.ui.files;

import android.content.Context;
import android.text.TextUtils;
import android.view.Gravity;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.limelight.ui.keys.PanelStyle;

public final class ViewerBar extends LinearLayout {
    private final TextView name;
    private final TextView detail;

    public ViewerBar(Context context, String closeWords, Runnable close) {
        super(context);
        setGravity(Gravity.CENTER_VERTICAL);
        setMinimumHeight(Parts.dp(this, 56));
        setPadding(Parts.dp(this, 4), 0, Parts.dp(this, 4), 0);
        addView(Parts.icon(context, Glyph.BACK, closeWords, v -> close.run()));
        LinearLayout words = Parts.column(context);
        name = Parts.line(context, 16, PanelStyle.TEXT, TextUtils.TruncateAt.MIDDLE);
        detail = Parts.line(context, 12, PanelStyle.TEXT_DIM, TextUtils.TruncateAt.END);
        words.addView(name);
        words.addView(detail, Parts.spaced(context, Parts.FILL, Parts.WRAP, 0, 3));
        LayoutParams rest = Parts.rest();
        rest.leftMargin = Parts.dp(this, 4);
        addView(words, rest);
    }

    public ImageView button(String glyph, String words, Runnable action) {
        ImageView icon = Parts.icon(getContext(), glyph, words, v -> action.run());
        addView(icon);
        return icon;
    }

    public void words(String title, String about) {
        name.setText(title);
        detail.setText(about);
        Parts.show(detail, !TextUtils.isEmpty(about));
    }
}
