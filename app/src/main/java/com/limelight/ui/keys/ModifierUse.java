package com.limelight.ui.keys;

import com.limelight.nvstream.input.KeyboardPacket;

import java.util.concurrent.atomic.AtomicIntegerArray;

final class ModifierUse implements KeySender.Host {
    private final KeySender.Host host;
    private final AtomicIntegerArray counts = new AtomicIntegerArray(8);

    ModifierUse(KeySender.Host host) {
        this.host = host;
    }

    int count(int modifierBit) {
        return counts.get(Integer.numberOfTrailingZeros(modifierBit));
    }

    @Override
    public boolean isReady() {
        return host.isReady();
    }

    @Override
    public int sendKey(short keyMap, byte direction, byte modifiers) {
        if (direction == KeyboardPacket.KEY_DOWN && KeyCodes.modifierBit(keyMap & 0xFF) == 0) {
            for (int i = 0; i < counts.length(); i++) {
                if ((modifiers & (1 << i)) != 0) {
                    counts.incrementAndGet(i);
                }
            }
        }
        return host.sendKey(keyMap, direction, modifiers);
    }

    @Override
    public int sendText(String text) {
        return host.sendText(text);
    }
}
