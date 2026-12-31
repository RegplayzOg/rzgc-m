package com.limelight.ui.files;

import android.content.Context;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.AbsListView;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import com.limelight.files.FileItem;
import com.limelight.files.FileKind;
import com.limelight.ui.keys.PanelStyle;

public final class ItemView extends LinearLayout {
    enum Look {
        LIST,
        GRID,
        PICTURES,
        VIDEOS
    }

    public static final int LIST_THUMB = 128;
    public static final int GRID_THUMB = 320;
    public static final int LARGE_THUMB = 512;

    final Look look;
    final ImageView picture;
    final ImageView more;
    private final TextView name;
    private final TextView detail;
    private final ImageView mark;
    private final ImageView play;
    private final ProgressBar seen;
    private boolean chosen;
    private boolean video;

    ItemView(Context context, Look look) {
        super(context);
        this.look = look;
        boolean list = look == Look.LIST;
        setOrientation(list ? HORIZONTAL : VERTICAL);
        setGravity(Gravity.CENTER_VERTICAL);
        play = new ImageView(context);
        picture = new ImageView(context) {
            @Override
            protected void onMeasure(int width, int height) {
                super.onMeasure(width, look == Look.LIST ? height : look == Look.VIDEOS
                        ? MeasureSpec.makeMeasureSpec(MeasureSpec.getSize(width) * 9 / 16, MeasureSpec.EXACTLY) : width);
            }

            @Override
            public void setImageDrawable(Drawable drawable) {
                super.setImageDrawable(drawable);
                Parts.show(play, video && drawable instanceof BitmapDrawable);
            }
        };
        picture.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        FrameLayout frame = new FrameLayout(context);
        Parts.roundCorners(frame, look == Look.PICTURES ? 4 : look == Look.VIDEOS ? 12 : 8);
        int playSide = Parts.dp(this, list ? 20 : look == Look.VIDEOS ? 40 : 32);
        play.setImageDrawable(new Glyph(context, Glyph.PLAY, list ? 11 : look == Look.VIDEOS ? 20 : 16, PanelStyle.TEXT));
        play.setScaleType(ImageView.ScaleType.CENTER);
        play.setBackground(Parts.round(context, 0xA6000000, 24));
        play.setVisibility(GONE);
        play.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        mark = new ImageView(context);
        mark.setImageDrawable(new Glyph(context, Glyph.CHECK, 14, PanelStyle.TEXT_DARK));
        mark.setScaleType(ImageView.ScaleType.CENTER);
        mark.setBackground(Parts.round(context, PanelStyle.LIGHT, 11));
        mark.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        seen = Strip.bar(context, PanelStyle.LIGHT);
        seen.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        name = list || look == Look.PICTURES || look == Look.VIDEOS
                ? Parts.line(context, list ? 15 : look == Look.VIDEOS ? 14 : 12, PanelStyle.TEXT, TextUtils.TruncateAt.MIDDLE)
                : Parts.text(context, 12, PanelStyle.TEXT);
        detail = Parts.line(context, list || look == Look.VIDEOS ? 12 : 11, PanelStyle.TEXT_DIM, TextUtils.TruncateAt.MIDDLE);
        int gap = Parts.dp(this, 8);
        int badge = Parts.dp(this, 22);
        switch (look) {
            case PICTURES:
                int line = Parts.dp(this, 2);
                setPadding(line, line, line, line);
                fill(frame);
                name.setBackground(new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP, new int[]{0xCC000000, 0}));
                name.setGravity(Gravity.CENTER);
                name.setPadding(Parts.dp(this, 6), Parts.dp(this, 14), Parts.dp(this, 6), Parts.dp(this, 8));
                frame.addView(name, Parts.placed(Parts.FILL, Parts.WRAP, Gravity.BOTTOM));
                more = null;
                break;
            case VIDEOS:
                setPadding(gap, gap, gap, gap);
                fill(frame);
                addView(name, Parts.spaced(context, Parts.FILL, Parts.WRAP, 0, 8));
                addView(detail, Parts.spaced(context, Parts.FILL, Parts.WRAP, 0, 4));
                more = null;
                break;
            case GRID:
                setPadding(gap, gap, gap, gap);
                fill(frame);
                name.setMaxLines(2);
                name.setMinLines(2);
                name.setEllipsize(TextUtils.TruncateAt.END);
                name.setGravity(Gravity.CENTER_HORIZONTAL);
                detail.setGravity(Gravity.CENTER_HORIZONTAL);
                addView(name, Parts.spaced(context, Parts.FILL, Parts.WRAP, 0, 6));
                addView(detail, Parts.spaced(context, Parts.FILL, Parts.WRAP, 0, 2));
                more = null;
                break;
            default:
                setMinimumHeight(Parts.dp(this, 64));
                setPadding(Parts.dp(this, 12), 0, 0, 0);
                int side = Parts.dp(this, 48);
                frame.addView(picture, new FrameLayout.LayoutParams(side, side));
                addView(frame);
                LinearLayout words = Parts.column(context);
                words.addView(name);
                words.addView(detail, Parts.spaced(context, Parts.FILL, Parts.WRAP, 0, 4));
                LayoutParams rest = Parts.rest();
                rest.leftMargin = Parts.dp(this, 14);
                addView(words, rest);
                more = Parts.icon(context, Glyph.MORE, "More", null);
                more.setFocusable(false);
                addView(more);
                break;
        }
        frame.addView(play, Parts.placed(playSide, playSide, Gravity.CENTER));
        frame.addView(seen, Parts.placed(Parts.FILL, Parts.dp(this, 3), Gravity.BOTTOM));
        FrameLayout.LayoutParams corner = Parts.placed(badge, badge, Gravity.TOP | Gravity.END);
        corner.setMargins(0, list ? 0 : gap / 2, list ? 0 : gap / 2, 0);
        frame.addView(mark, corner);
        setLayoutParams(new AbsListView.LayoutParams(Parts.FILL, Parts.WRAP));
        choose(false);
    }

    private void fill(FrameLayout frame) {
        frame.setBackgroundColor(look == Look.GRID ? 0 : 0xFF161616);
        frame.addView(picture, Parts.placed(Parts.FILL, Parts.WRAP, Gravity.CENTER));
        addView(frame, new LayoutParams(Parts.FILL, Parts.WRAP));
    }

    void fill(FileItem item, String words, int percent, boolean isChosen, boolean choosing) {
        video = item.kind() == FileKind.VIDEO;
        name.setText(item.name);
        Parts.show(name, look != Look.PICTURES || item.kind() != FileKind.PICTURE);
        detail.setText(words);
        Parts.show(seen, percent > 0);
        seen.setProgress(percent);
        setContentDescription(item.name + ", " + item.kind().label + ", " + words + (percent > 0 ? ", watched " + percent + " percent" : ""));
        setAlpha(item.hidden ? 0.6f : 1f);
        if (more != null) {
            more.setVisibility(choosing ? INVISIBLE : VISIBLE);
            more.setContentDescription("More for " + item.name);
        }
        choose(isChosen);
    }

    int thumb() {
        return look == Look.LIST ? LIST_THUMB : look == Look.VIDEOS ? LARGE_THUMB : GRID_THUMB;
    }

    private void choose(boolean on) {
        chosen = on;
        mark.setVisibility(on ? VISIBLE : GONE);
        setBackgroundColor(on ? 0x2BFFFFFF : 0);
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setSelected(chosen);
    }
}
