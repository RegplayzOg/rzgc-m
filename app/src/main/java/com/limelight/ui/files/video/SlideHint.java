package com.limelight.ui.files.video;

import android.content.Context;
import android.view.Gravity;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.limelight.ui.files.Glyph;
import com.limelight.ui.files.Parts;
import com.limelight.ui.keys.PanelStyle;

final class SlideHint extends LinearLayout {
    private static final int STAY_MS = 700;

    private final ImageView icon;
    private final TextView words;
    private final Runnable leave = () -> animate().alpha(0).setDuration(160).withEndAction(() -> setVisibility(GONE));
    private String shown;

    SlideHint(Context context) {
        super(context);
        setGravity(Gravity.CENTER_VERTICAL);
        setBackground(Parts.round(context, 0xCC161616, 22));
        setPadding(Parts.dp(this, 16), 0, Parts.dp(this, 18), 0);
        setMinimumHeight(Parts.dp(this, 44));
        icon = new ImageView(context);
        addView(icon);
        words = Parts.text(context, 15, PanelStyle.TEXT);
        addView(words, Parts.spaced(context, Parts.WRAP, Parts.WRAP, 10, 0));
        setVisibility(GONE);
    }

    void show(String glyph, String text, boolean stay) {
        if (!glyph.equals(shown)) {
            shown = glyph;
            icon.setImageDrawable(new Glyph(getContext(), glyph, 22, PanelStyle.TEXT));
        }
        words.setText(text);
        removeCallbacks(leave);
        animate().cancel();
        setAlpha(1);
        setVisibility(VISIBLE);
        if (!stay) {
            postDelayed(leave, STAY_MS);
        }
    }

    void end() {
        removeCallbacks(leave);
        leave.run();
    }
}
