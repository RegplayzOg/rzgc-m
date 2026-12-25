package com.limelight.ui.pad;

final class PadControl {
    static final float MIN_BUTTON = 40;
    static final float MAX_BUTTON = 120;
    static final float MIN_STICK = 100;
    static final float MAX_STICK = 200;

    final String key;
    final int code;
    final String label;
    boolean toggle;
    boolean look;
    float size;
    boolean right;
    boolean bottom;
    float x;
    float y;

    PadControl(String key, String label, boolean toggle, float size, boolean right, float x, boolean bottom, float y) {
        this.key = key;
        this.code = PadKeys.code(key);
        this.label = label;
        this.toggle = toggle && canToggle();
        this.look = PadKeys.looks(code);
        this.right = right;
        this.x = x;
        this.bottom = bottom;
        this.y = y;
        setSize(size);
    }

    boolean isStick() {
        return code == PadKeys.CODE_STICK;
    }

    boolean canToggle() {
        return !isStick() && !PadKeys.isWheel(code);
    }

    boolean canLook() {
        return canToggle();
    }

    PadControl withKey(String newKey) {
        PadControl c = new PadControl(newKey, null, toggle, size, right, x, bottom, y);
        if (canLook() && look != PadKeys.looks(code)) {
            c.look = look && c.canLook();
        }
        return c;
    }

    void setSize(float value) {
        float min = isStick() ? MIN_STICK : MIN_BUTTON;
        float max = isStick() ? MAX_STICK : MAX_BUTTON;
        size = Math.max(min, Math.min(max, value));
    }

    String title() {
        return label != null ? label : PadKeys.label(key);
    }
}
