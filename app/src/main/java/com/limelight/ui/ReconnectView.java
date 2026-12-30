package com.limelight.ui;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.limelight.R;

public class ReconnectView extends FrameLayout {
    private final float dp;

    public ReconnectView(Context context, String pcName, Bitmap picture, Runnable onStop) {
        super(context);
        dp = getResources().getDisplayMetrics().density;
        setClickable(true);
        setElevation(100 * dp);
        if (picture != null) {
            ImageView last = new ImageView(context);
            last.setImageBitmap(picture);
            last.setScaleType(ImageView.ScaleType.FIT_CENTER);
            addView(last, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        }
        View shade = new View(context);
        shade.setBackground(new ColorDrawable(Night.alpha(Night.DEEP, 0xB8)));
        addView(shade, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        addView(message(pcName, onStop), new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER));
    }

    private View message(String pcName, Runnable onStop) {
        LinearLayout column = new LinearLayout(getContext());
        column.setOrientation(LinearLayout.VERTICAL);
        column.setGravity(Gravity.CENTER_HORIZONTAL);
        column.setPadding(px(24), px(16), px(24), px(16));
        StatusView mark = new StatusView(getContext());
        mark.show(StatusView.SEARCHING);
        column.addView(mark, new LinearLayout.LayoutParams(px(40), px(40)));
        column.addView(text(getContext().getString(R.string.reconnecting_title), 20, Night.TEXT, true), below(20));
        column.addView(text(getContext().getString(R.string.reconnecting_text, pcName), 15, Night.DIM, false), below(4));
        TextView stop = text(getContext().getString(R.string.reconnecting_stop), 16, Night.TEXT, true);
        stop.setBackground(quietButton());
        stop.setMinHeight(px(48));
        stop.setMinWidth(px(160));
        stop.setPadding(px(20), 0, px(20), 0);
        stop.setOnClickListener(v -> onStop.run());
        column.addView(stop, below(18));
        return column;
    }

    private TextView text(String value, int sp, int color, boolean medium) {
        TextView view = new TextView(getContext());
        view.setText(value);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        view.setTextColor(color);
        view.setGravity(Gravity.CENTER);
        if (medium) {
            view.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        }
        return view;
    }

    private RippleDrawable quietButton() {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(Night.RAISED);
        shape.setCornerRadius(px(14));
        return new RippleDrawable(ColorStateList.valueOf(0x30FFFFFF), shape, null);
    }

    private LinearLayout.LayoutParams below(int gap) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = px(gap);
        return params;
    }

    private int px(float value) {
        return Math.round(value * dp);
    }

    public void leave() {
        setClickable(false);
        animate().alpha(0).setDuration(180).withEndAction(() -> {
            if (getParent() != null) {
                ((ViewGroup) getParent()).removeView(this);
            }
        });
    }
}
