package com.limelight.ui.files;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.limelight.ui.keys.PanelStyle;

final class Parts {
    static final int BACK = 0xFF0A0A0A;
    static final int BAR = 0xFF161616;
    static final int WARN = PanelStyle.WARN;
    static final int FILL = ViewGroup.LayoutParams.MATCH_PARENT;
    static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;

    private static final int RIPPLE = 0x33FFFFFF;

    private Parts() {
    }

    static int dp(View view, float value) {
        return PanelStyle.dp(view.getContext(), value);
    }

    static TextView text(Context context, float sizeSp, int color) {
        TextView view = new TextView(context);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp);
        view.setTextColor(color);
        view.setIncludeFontPadding(false);
        return view;
    }

    static TextView line(Context context, float sizeSp, int color, TextUtils.TruncateAt cut) {
        TextView view = text(context, sizeSp, color);
        view.setSingleLine(true);
        view.setEllipsize(cut);
        return view;
    }

    static TextView heading(Context context, String words) {
        TextView view = text(context, 13, PanelStyle.TEXT_DIM);
        view.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        view.setText(words);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            view.setAccessibilityHeading(true);
        }
        return view;
    }

    static GradientDrawable round(Context context, int color, float radiusDp) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(PanelStyle.dp(context, radiusDp));
        return shape;
    }

    static Drawable press(Context context, int color, float radiusDp) {
        return new RippleDrawable(ColorStateList.valueOf(RIPPLE), color == 0 ? null : round(context, color, radiusDp),
                radiusDp == 0 ? new ColorDrawable(0xFFFFFFFF) : round(context, 0xFFFFFFFF, radiusDp));
    }

    static ImageView icon(Context context, String shape, String words, View.OnClickListener action) {
        ImageView view = new ImageView(context);
        view.setImageDrawable(new Glyph(context, shape, 22, PanelStyle.TEXT));
        view.setScaleType(ImageView.ScaleType.CENTER);
        view.setBackground(press(context, 0, 24));
        view.setContentDescription(words);
        view.setFocusable(true);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            view.setTooltipText(words);
        }
        view.setOnClickListener(action);
        int side = PanelStyle.dp(context, 48);
        view.setLayoutParams(new LinearLayout.LayoutParams(side, side));
        return view;
    }

    static void change(ImageView view, String shape, String words) {
        view.setImageDrawable(new Glyph(view.getContext(), shape, 22, PanelStyle.TEXT));
        view.setContentDescription(words);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            view.setTooltipText(words);
        }
    }

    static TextView button(Context context, String words, boolean main, View.OnClickListener action) {
        TextView view = line(context, 14, main ? PanelStyle.TEXT_DARK : PanelStyle.TEXT, TextUtils.TruncateAt.END);
        view.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        view.setText(words);
        view.setGravity(Gravity.CENTER);
        view.setMinHeight(PanelStyle.dp(context, 44));
        view.setPadding(PanelStyle.dp(context, 16), 0, PanelStyle.dp(context, 16), 0);
        view.setBackground(press(context, main ? PanelStyle.LIGHT : PanelStyle.KEY, 12));
        view.setFocusable(true);
        view.setOnClickListener(action);
        return view;
    }

    static LinearLayout row(Context context) {
        LinearLayout row = new LinearLayout(context);
        row.setGravity(Gravity.CENTER_VERTICAL);
        return row;
    }

    static LinearLayout column(Context context) {
        LinearLayout column = new LinearLayout(context);
        column.setOrientation(LinearLayout.VERTICAL);
        return column;
    }

    static LinearLayout.LayoutParams rest() {
        return new LinearLayout.LayoutParams(0, WRAP, 1f);
    }

    static LinearLayout.LayoutParams spaced(Context context, int width, int height, float left, float top) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(width, height);
        params.leftMargin = PanelStyle.dp(context, left);
        params.topMargin = PanelStyle.dp(context, top);
        return params;
    }

    static void show(View view, boolean visible) {
        int wanted = visible ? View.VISIBLE : View.GONE;
        if (view.getVisibility() != wanted) {
            view.setVisibility(wanted);
        }
    }
}
