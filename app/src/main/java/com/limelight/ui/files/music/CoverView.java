package com.limelight.ui.files.music;

import android.content.Context;
import android.graphics.Bitmap;
import android.widget.ImageView;

import com.limelight.ui.files.Glyph;
import com.limelight.ui.files.Parts;
import com.limelight.ui.keys.PanelStyle;

final class CoverView extends ImageView {
    private final int glyphSize;
    private Bitmap shown;

    CoverView(Context context, int glyphSize, float radius) {
        super(context);
        this.glyphSize = glyphSize;
        setBackgroundColor(0xFF242424);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        Parts.roundCorners(this, radius);
        empty();
    }

    private void empty() {
        setScaleType(ScaleType.CENTER);
        setImageDrawable(new Glyph(getContext(), Glyph.MUSIC, glyphSize, PanelStyle.TEXT_DIM));
    }

    void show(Bitmap cover) {
        if (cover == shown) {
            return;
        }
        shown = cover;
        if (cover == null) {
            empty();
        } else {
            setScaleType(ScaleType.CENTER_CROP);
            setImageBitmap(cover);
        }
    }
}
