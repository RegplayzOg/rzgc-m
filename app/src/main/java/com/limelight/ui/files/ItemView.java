package com.limelight.ui.files;

import android.content.Context;
import android.graphics.Outline;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.limelight.files.FileItem;
import com.limelight.ui.keys.PanelStyle;

final class ItemView extends LinearLayout {
    static final int LIST_THUMB = 128;
    static final int GRID_THUMB = 320;

    final boolean grid;
    final ImageView picture;
    final ImageView more;
    private final TextView name;
    private final TextView detail;
    private final ImageView mark;
    private boolean chosen;

    ItemView(Context context, boolean grid) {
        super(context);
        this.grid = grid;
        setOrientation(grid ? VERTICAL : HORIZONTAL);
        setGravity(Gravity.CENTER_VERTICAL);
        picture = new ImageView(context) {
            @Override
            protected void onMeasure(int width, int height) {
                super.onMeasure(width, grid ? width : height);
            }
        };
        picture.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        picture.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), Parts.dp(view, 8));
            }
        });
        picture.setClipToOutline(true);
        FrameLayout frame = new FrameLayout(context);
        mark = new ImageView(context);
        mark.setImageDrawable(new Glyph(context, Glyph.CHECK, 14, PanelStyle.TEXT_DARK));
        mark.setScaleType(ImageView.ScaleType.CENTER);
        mark.setBackground(Parts.round(context, PanelStyle.LIGHT, 11));
        mark.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        name = grid ? Parts.text(context, 12, PanelStyle.TEXT)
                : Parts.line(context, 15, PanelStyle.TEXT, TextUtils.TruncateAt.MIDDLE);
        detail = Parts.line(context, grid ? 11 : 12, PanelStyle.TEXT_DIM, TextUtils.TruncateAt.MIDDLE);
        int gap = Parts.dp(this, 8);
        int badge = Parts.dp(this, 22);
        if (grid) {
            setPadding(gap, gap, gap, gap);
            frame.addView(picture, new FrameLayout.LayoutParams(Parts.FILL, Parts.WRAP));
            name.setMaxLines(2);
            name.setMinLines(2);
            name.setEllipsize(TextUtils.TruncateAt.END);
            name.setGravity(Gravity.CENTER_HORIZONTAL);
            detail.setGravity(Gravity.CENTER_HORIZONTAL);
            addView(frame, new LayoutParams(Parts.FILL, Parts.WRAP));
            addView(name, Parts.spaced(context, Parts.FILL, Parts.WRAP, 0, 6));
            addView(detail, Parts.spaced(context, Parts.FILL, Parts.WRAP, 0, 2));
            more = null;
        } else {
            setMinimumHeight(Parts.dp(this, 60));
            setPadding(Parts.dp(this, 12), 0, 0, 0);
            int side = Parts.dp(this, 44);
            frame.addView(picture, new FrameLayout.LayoutParams(side, side));
            addView(frame);
            LinearLayout words = Parts.column(context);
            words.addView(name);
            words.addView(detail, Parts.spaced(context, Parts.FILL, Parts.WRAP, 0, 4));
            LayoutParams rest = Parts.rest();
            rest.leftMargin = Parts.dp(this, 12);
            addView(words, rest);
            more = Parts.icon(context, Glyph.MORE, "More", null);
            more.setFocusable(false);
            addView(more);
        }
        frame.addView(mark, new FrameLayout.LayoutParams(badge, badge, Gravity.TOP | Gravity.END));
        setLayoutParams(new android.widget.AbsListView.LayoutParams(Parts.FILL, Parts.WRAP));
        choose(false);
    }

    void fill(FileItem item, String words, boolean isChosen, boolean choosing) {
        name.setText(item.name);
        detail.setText(words);
        setContentDescription(item.name + ", " + item.kind().label + ", " + words);
        setAlpha(item.hidden ? 0.6f : 1f);
        if (more != null) {
            more.setVisibility(choosing ? INVISIBLE : VISIBLE);
            more.setContentDescription("More for " + item.name);
        }
        choose(isChosen);
    }

    private void choose(boolean on) {
        chosen = on;
        mark.setVisibility(on ? VISIBLE : GONE);
        setBackgroundColor(on ? 0x1FFFFFFF : 0);
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setSelected(chosen);
    }
}
