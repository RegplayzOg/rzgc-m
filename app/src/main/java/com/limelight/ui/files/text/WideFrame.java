package com.limelight.ui.files.text;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.widget.HorizontalScrollView;

final class WideFrame extends HorizontalScrollView {
    private int room;

    WideFrame(Context context) {
        super(context);
    }

    void setRoom(int wanted) {
        if (room != wanted) {
            room = wanted;
            requestLayout();
        }
    }

    @Override
    protected void measureChildWithMargins(View child, int wide, int usedWide, int high, int usedHigh) {
        child.measure(MeasureSpec.makeMeasureSpec(Math.max(room, MeasureSpec.getSize(wide)), MeasureSpec.EXACTLY),
                getChildMeasureSpec(high, usedHigh, ViewGroup.LayoutParams.MATCH_PARENT));
    }
}
