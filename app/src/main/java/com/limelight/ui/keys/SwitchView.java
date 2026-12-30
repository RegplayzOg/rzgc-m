package com.limelight.ui.keys;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

class SwitchView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int width;
    private final int height;
    private boolean checked;

    SwitchView(Context context) {
        super(context);
        width = PanelStyle.dp(context, 42);
        height = PanelStyle.dp(context, 24);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    boolean isChecked() {
        return checked;
    }

    void setChecked(boolean value) {
        checked = value;
        invalidate();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        setMeasuredDimension(width, height);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float radius = height / 2f;
        paint.setColor(checked ? PanelStyle.LIGHT : PanelStyle.TRACK);
        canvas.drawRoundRect(0, 0, width, height, radius, radius, paint);
        paint.setColor(checked ? PanelStyle.TEXT_DARK : PanelStyle.TEXT_DIM);
        canvas.drawCircle(checked ? width - radius : radius, radius, radius * (checked ? 0.76f : 0.6f), paint);
    }
}
