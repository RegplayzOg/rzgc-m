package com.limelight.nvstream;

import java.util.LinkedHashSet;
import java.util.Set;

final class HeldInput {
    private final Set<Short> keys = new LinkedHashSet<>();
    private final Set<Byte> buttons = new LinkedHashSet<>();

    synchronized void key(short key, boolean down) {
        if (down) {
            keys.add(key);
        } else {
            keys.remove(key);
        }
    }

    synchronized void button(byte button, boolean down) {
        if (down) {
            buttons.add(button);
        } else {
            buttons.remove(button);
        }
    }

    synchronized short[] takeKeys() {
        short[] taken = new short[keys.size()];
        int at = 0;
        for (short key : keys) {
            taken[at++] = key;
        }
        keys.clear();
        return taken;
    }

    synchronized byte[] takeButtons() {
        byte[] taken = new byte[buttons.size()];
        int at = 0;
        for (byte button : buttons) {
            taken[at++] = button;
        }
        buttons.clear();
        return taken;
    }
}
