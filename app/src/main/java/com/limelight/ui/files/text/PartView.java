package com.limelight.ui.files.text;

import android.content.Context;
import android.widget.TextView;

final class PartView extends TextView {
    int part = -1;

    PartView(Context context) {
        super(context);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        setEnabled(false);
        setEnabled(true);
    }
}
