package com.limelight.ui.files.sheet;

public final class SheetAction {
    public final String glyph;
    public final String label;
    public final Runnable action;

    public SheetAction(String glyph, String label, Runnable action) {
        this.glyph = glyph;
        this.label = label;
        this.action = action;
    }
}
