package com.limelight.ui.files;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Outline;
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
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.limelight.ui.keys.PanelStyle;

public final class Parts {
    public static final int BACK = 0xFF0A0A0A;
    public static final int BAR = 0xFF161616;
    public static final int WARN = PanelStyle.WARN;
    public static final int SHEET = 0xFF1A1A1A;
    public static final int TILE = 0xFF262626;
    public static final int FILL = ViewGroup.LayoutParams.MATCH_PARENT;
    public static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;

    private static final int RIPPLE = 0x33FFFFFF;

    private Parts() {
    }

    public static int dp(View view, float value) {
        return PanelStyle.dp(view.getContext(), value);
    }

    public static TextView text(Context context, float sizeSp, int color) {
        TextView view = new TextView(context);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp);
        view.setTextColor(color);
        view.setIncludeFontPadding(false);
        return view;
    }

    public static TextView line(Context context, float sizeSp, int color, TextUtils.TruncateAt cut) {
        TextView view = text(context, sizeSp, color);
        view.setSingleLine(true);
        view.setEllipsize(cut);
        return view;
    }

    public static TextView heading(Context context, String words) {
        TextView view = text(context, 13, PanelStyle.TEXT_DIM);
        view.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        view.setText(words);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            view.setAccessibilityHeading(true);
        }
        return view;
    }

    public static GradientDrawable round(Context context, int color, float radiusDp) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(PanelStyle.dp(context, radiusDp));
        return shape;
    }

    public static Drawable press(Context context, int color, float radiusDp) {
        return new RippleDrawable(ColorStateList.valueOf(RIPPLE), color == 0 ? null : round(context, color, radiusDp),
                radiusDp == 0 ? new ColorDrawable(0xFFFFFFFF) : round(context, 0xFFFFFFFF, radiusDp));
    }

    public static ImageView icon(Context context, String shape, String words, View.OnClickListener action) {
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

    public static void change(ImageView view, String shape, String words) {
        view.setImageDrawable(new Glyph(view.getContext(), shape, 22, PanelStyle.TEXT));
        view.setContentDescription(words);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            view.setTooltipText(words);
        }
    }

    public static TextView button(Context context, String words, boolean main, View.OnClickListener action) {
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

    public static View tile(Context context, String shape, String words, int back, View.OnClickListener action) {
        LinearLayout tile = column(context);
        tile.setGravity(Gravity.CENTER_HORIZONTAL);
        tile.setPadding(PanelStyle.dp(context, 4), PanelStyle.dp(context, 12), PanelStyle.dp(context, 4), PanelStyle.dp(context, 8));
        tile.setBackground(press(context, back, 14));
        tile.setFocusable(true);
        tile.setContentDescription(words);
        ImageView icon = new ImageView(context);
        icon.setImageDrawable(new Glyph(context, shape, 22, PanelStyle.TEXT));
        tile.addView(icon, new LinearLayout.LayoutParams(WRAP, WRAP));
        TextView label = text(context, 12, PanelStyle.TEXT);
        label.setText(words);
        label.setGravity(Gravity.CENTER);
        label.setMaxLines(2);
        label.setEllipsize(TextUtils.TruncateAt.END);
        tile.addView(label, spaced(context, FILL, WRAP, 0, 7));
        tile.setOnClickListener(action);
        return tile;
    }

    public static FrameLayout.LayoutParams filled() {
        return new FrameLayout.LayoutParams(FILL, FILL);
    }

    public static FrameLayout.LayoutParams placed(int width, int height, int gravity) {
        return new FrameLayout.LayoutParams(width, height, gravity);
    }

    public static void roundCorners(View view, float radiusDp) {
        view.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View shape, Outline outline) {
                outline.setRoundRect(0, 0, shape.getWidth(), shape.getHeight(), dp(shape, radiusDp));
            }
        });
        view.setClipToOutline(true);
    }

    public static LinearLayout row(Context context) {
        LinearLayout row = new LinearLayout(context);
        row.setGravity(Gravity.CENTER_VERTICAL);
        return row;
    }

    public static LinearLayout column(Context context) {
        LinearLayout column = new LinearLayout(context);
        column.setOrientation(LinearLayout.VERTICAL);
        return column;
    }

    public static LinearLayout.LayoutParams rest() {
        return new LinearLayout.LayoutParams(0, WRAP, 1f);
    }

    public static LinearLayout.LayoutParams spaced(Context context, int width, int height, float left, float top) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(width, height);
        params.leftMargin = PanelStyle.dp(context, left);
        params.topMargin = PanelStyle.dp(context, top);
        return params;
    }

    public static void show(View view, boolean visible) {
        int wanted = visible ? View.VISIBLE : View.GONE;
        if (view.getVisibility() != wanted) {
            view.setVisibility(wanted);
        }
    }
}
