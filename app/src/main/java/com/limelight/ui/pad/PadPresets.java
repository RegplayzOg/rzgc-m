package com.limelight.ui.pad;

final class PadPresets {
    static final String MINECRAFT = "minecraft";
    static final String BLOX_FRUITS = "blox_fruits";
    static final String BASIC = "basic";
    private static final String[] KEYS = {MINECRAFT, BLOX_FRUITS, BASIC};
    private static final String[] NAMES = {"Minecraft", "Blox Fruits", "Basic"};

    private PadPresets() {
    }

    static int count() {
        return KEYS.length;
    }

    static String key(int index) {
        return KEYS[index];
    }

    static String name(int index) {
        return NAMES[index];
    }

    static String name(String key) {
        for (int i = 0; i < KEYS.length; i++) {
            if (KEYS[i].equals(key)) {
                return NAMES[i];
            }
        }
        return NAMES[0];
    }

    static String known(String key) {
        for (String k : KEYS) {
            if (k.equals(key)) {
                return k;
            }
        }
        return MINECRAFT;
    }

    static PadLayout layout(String key) {
        switch (known(key)) {
            case BLOX_FRUITS:
                return bloxFruits();
            case BASIC:
                return basic();
            default:
                return PadLayout.defaults();
        }
    }

    private static PadLayout bloxFruits() {
        PadLayout l = new PadLayout();
        l.add(PadKeys.STICK, null, false, 136, false, 84, true, 84);
        l.add("space", "Jump", false, 72, true, 50, true, 50);
        l.add(PadKeys.MOUSE_LEFT, null, false, 72, true, 124, true, 96);
        l.add(PadKeys.MOUSE_RIGHT, null, false, 48, true, 40, true, 118);
        l.add("q", "Dash", false, 52, true, 126, true, 31);
        l.add("z", null, false, 52, true, 188, true, 44);
        l.add("x", null, false, 52, true, 194, true, 104);
        l.add("c", null, false, 52, true, 172, true, 160);
        l.add("v", null, false, 52, true, 114, true, 178);
        l.add("f", null, false, 52, true, 56, true, 174);
        l.add("e", null, false, 44, true, 246, true, 40);
        l.add("r", null, false, 44, true, 250, true, 92);
        l.add("j", null, false, 44, true, 236, true, 146);
        l.add("1", null, false, 44, false, 36, true, 182);
        l.add("2", null, false, 44, false, 86, true, 182);
        l.add("3", null, false, 44, false, 136, true, 182);
        l.add("4", null, false, 44, false, 186, true, 182);
        l.add("shift", "Lock", false, 48, false, 184, true, 38);
        l.add("esc", null, false, 44, false, 36, false, 34);
        l.add("t", null, false, 44, false, 88, false, 34);
        l.add("/", "Chat", false, 44, false, 140, false, 34);
        return l;
    }

    private static PadLayout basic() {
        PadLayout l = new PadLayout();
        l.add(PadKeys.STICK, null, false, 136, false, 84, true, 84);
        l.add("space", "Jump", false, 76, true, 54, true, 54);
        l.add(PadKeys.MOUSE_LEFT, null, false, 64, true, 111, true, 109);
        l.add(PadKeys.MOUSE_RIGHT, null, false, 60, true, 46, true, 135);
        l.add("e", null, false, 48, true, 124, true, 40);
        l.add("esc", null, false, 44, false, 36, false, 34);
        return l;
    }
}
