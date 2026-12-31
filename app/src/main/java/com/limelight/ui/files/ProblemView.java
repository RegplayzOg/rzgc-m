package com.limelight.ui.files;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.limelight.ui.files.sheet.SheetAction;
import com.limelight.ui.keys.PanelStyle;

import java.util.List;

public final class ProblemView extends ScrollView {
    private final LinearLayout column;
    private boolean lettingThrough;

    public ProblemView(Context context) {
        super(context);
        setFillViewport(true);
        column = Parts.column(context);
        column.setGravity(Gravity.CENTER);
        int side = Parts.dp(this, 32);
        column.setPadding(side, side, side, side);
        addView(column);
        setVisibility(GONE);
    }

    public void show(String glyph, String title, String text, List<SheetAction> ways) {
        column.removeAllViews();
        Context context = getContext();
        ImageView icon = new ImageView(context);
        icon.setImageDrawable(new Glyph(context, glyph, 34, PanelStyle.TEXT_DIM));
        column.addView(icon);
        TextView heading = Parts.text(context, 19, PanelStyle.TEXT);
        heading.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        heading.setGravity(Gravity.CENTER);
        heading.setLineSpacing(0, 1.1f);
        heading.setText(title);
        column.addView(heading, Parts.spaced(context, Parts.WRAP, Parts.WRAP, 0, 14));
        if (!TextUtils.isEmpty(text)) {
            TextView words = Parts.text(context, 14, PanelStyle.TEXT_DIM);
            words.setGravity(Gravity.CENTER);
            words.setLineSpacing(0, 1.25f);
            words.setMaxWidth(Parts.dp(this, 400));
            words.setText(text);
            column.addView(words, Parts.spaced(context, Parts.WRAP, Parts.WRAP, 0, 8));
        }
        boolean wide = getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
        LinearLayout buttons = wide ? Parts.row(context) : Parts.column(context);
        for (int i = 0; i < ways.size(); i++) {
            SheetAction way = ways.get(i);
            TextView button = Parts.button(context, way.label, i == 0, v -> way.action.run());
            button.setBackground(Parts.press(context, i == 0 ? PanelStyle.LIGHT : Parts.TILE, 14));
            buttons.addView(button, wide ? Parts.spaced(context, Parts.WRAP, Parts.dp(this, 48), i == 0 ? 0 : 10, 0)
                    : Parts.spaced(context, Parts.dp(this, 240), Parts.dp(this, 48), 0, i == 0 ? 0 : 10));
        }
        column.addView(buttons, Parts.spaced(context, Parts.WRAP, Parts.WRAP, 0, 24));
        scrollTo(0, 0);
        setVisibility(VISIBLE);
    }

    public void letThrough() {
        lettingThrough = true;
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        return (!lettingThrough || canScrollVertically(1) || canScrollVertically(-1)) && super.onTouchEvent(event);
    }

    public void hide() {
        setVisibility(GONE);
    }
}
