package com.limelight.ui.keys;

import android.os.Handler;
import android.os.Looper;

import com.limelight.nvstream.input.KeyboardPacket;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

public class KeySender {
    public interface Host {
        boolean isReady();

        void sendKey(short keyMap, byte direction, byte modifiers);

        void sendText(String text);
    }

    public interface Listener {
        void onKeyStateChanged();
    }

    private static final int[] MOD_BITS = {
            KeyboardPacket.MODIFIER_CTRL,
            KeyboardPacket.MODIFIER_SHIFT,
            KeyboardPacket.MODIFIER_ALT,
            KeyboardPacket.MODIFIER_META
    };

    private static final long REPEAT_DELAY_MS = 400;
    private static final long REPEAT_INTERVAL_MS = 50;
    private static final long COMBO_GAP_MS = 20;

    private final Host host;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final LinkedHashSet<Integer> held = new LinkedHashSet<>();
    private final List<Integer> comboDown = new ArrayList<>();
    private Listener listener;

    private int oneShot;
    private int locked;
    private int wireMods;

    private int repeatVk = -1;
    private int repeatTemp;
    private final Runnable repeatTick = new Runnable() {
        @Override
        public void run() {
            if (repeatVk >= 0) {
                raw(repeatVk, true, wireMods);
                handler.postDelayed(this, REPEAT_INTERVAL_MS);
            }
        }
    };

    private boolean comboActive;
    private int comboMask;
    private Runnable comboStep;

    public KeySender(Host host) {
        this.host = host;
    }

    public void setListener(Listener listener) {
        this.listener = listener;
    }

    private void notifyChanged() {
        if (listener != null) {
            listener.onKeyStateChanged();
        }
    }

    private void raw(int vk, boolean down, int mods) {
        if (!host.isReady()) {
            return;
        }
        host.sendKey((short) ((0x80 << 8) | vk),
                down ? KeyboardPacket.KEY_DOWN : KeyboardPacket.KEY_UP, (byte) mods);
    }

    private int acquire(int needed) {
        int temp = 0;
        for (int bit : MOD_BITS) {
            if ((needed & bit) != 0 && (wireMods & bit) == 0) {
                wireMods |= bit;
                raw(KeyCodes.vkForModifierBit(bit), true, wireMods);
                temp |= bit;
            }
        }
        return temp;
    }

    private void release(int temp) {
        for (int bit : MOD_BITS) {
            if ((temp & bit) != 0 && (wireMods & bit) != 0) {
                wireMods &= ~bit;
                raw(KeyCodes.vkForModifierBit(bit), false, wireMods);
            }
        }
    }

    private void consumeOneShot() {
        if (oneShot != 0) {
            oneShot = 0;
            notifyChanged();
        }
    }

    public int modifierState(int bit) {
        if ((locked & bit) != 0) {
            return 2;
        }
        if ((oneShot & bit) != 0) {
            return 1;
        }
        return 0;
    }

    public boolean isHeld(int vk) {
        return held.contains(vk);
    }

    public void modifierTap(int bit) {
        if ((locked & bit) != 0) {
            locked &= ~bit;
            release(bit);
        } else if ((oneShot & bit) != 0) {
            oneShot &= ~bit;
        } else {
            oneShot |= bit;
        }
        notifyChanged();
    }

    public void modifierLongPress(int bit) {
        if ((locked & bit) != 0) {
            locked &= ~bit;
            release(bit);
        } else {
            oneShot &= ~bit;
            locked |= bit;
            acquire(bit);
        }
        notifyChanged();
    }

    public void tap(int vk, int extraMods) {
        if (!host.isReady()) {
            return;
        }
        int temp = acquire(locked | oneShot | extraMods);
        int mods = wireMods;
        raw(vk, true, mods);
        raw(vk, false, mods);
        release(temp);
        consumeOneShot();
    }

    public void holdToggle(int vk) {
        if (held.contains(vk)) {
            held.remove(vk);
            raw(vk, false, wireMods);
        } else {
            if (!host.isReady()) {
                return;
            }
            held.add(vk);
            raw(vk, true, wireMods);
        }
        notifyChanged();
    }

    public void repeatBegin(int vk) {
        repeatEnd();
        if (!host.isReady()) {
            return;
        }
        repeatTemp = acquire(locked | oneShot);
        consumeOneShot();
        repeatVk = vk;
        raw(vk, true, wireMods);
        handler.postDelayed(repeatTick, REPEAT_DELAY_MS);
    }

    public void repeatEnd() {
        if (repeatVk < 0) {
            return;
        }
        handler.removeCallbacks(repeatTick);
        raw(repeatVk, false, wireMods);
        repeatVk = -1;
        release(repeatTemp);
        repeatTemp = 0;
    }

    public void typeChar(int codePoint) {
        int[] map = KeyCodes.forChar(codePoint);
        if (map != null) {
            tap(map[0], map[1] != 0 ? KeyboardPacket.MODIFIER_SHIFT : 0);
        } else if (host.isReady()) {
            host.sendText(new String(Character.toChars(codePoint)));
        }
    }

    public void typeText(CharSequence text) {
        if (text == null || !host.isReady()) {
            return;
        }
        String s = text.toString();
        StringBuilder pending = new StringBuilder();
        int i = 0;
        while (i < s.length()) {
            int cp = s.codePointAt(i);
            i += Character.charCount(cp);
            if (cp == 13) {
                continue;
            }
            if (KeyCodes.forChar(cp) != null) {
                if (pending.length() > 0) {
                    host.sendText(pending.toString());
                    pending.setLength(0);
                }
                typeChar(cp);
            } else {
                pending.appendCodePoint(cp);
            }
        }
        if (pending.length() > 0) {
            host.sendText(pending.toString());
        }
    }

    public void backspace(int count) {
        for (int i = 0; i < count; i++) {
            tap(KeyCodes.BACKSPACE, 0);
        }
    }

    public void combo(final int[] vks) {
        if (comboActive || vks == null || vks.length == 0 || !host.isReady()) {
            return;
        }
        comboActive = true;
        comboMask = 0;
        comboDown.clear();
        final int total = vks.length * 2;
        final int[] index = {0};
        comboStep = new Runnable() {
            @Override
            public void run() {
                int i = index[0]++;
                if (i < vks.length) {
                    int vk = vks[i];
                    comboMask |= KeyCodes.modifierBit(vk);
                    comboDown.add(vk);
                    raw(vk, true, comboMask | wireMods);
                } else {
                    int vk = vks[total - 1 - i];
                    raw(vk, false, comboMask | wireMods);
                    comboDown.remove(Integer.valueOf(vk));
                    comboMask &= ~KeyCodes.modifierBit(vk);
                }
                if (index[0] < total) {
                    handler.postDelayed(this, COMBO_GAP_MS);
                } else {
                    comboActive = false;
                    comboStep = null;
                }
            }
        };
        comboStep.run();
    }

    private void cancelCombo() {
        if (comboStep != null) {
            handler.removeCallbacks(comboStep);
            comboStep = null;
        }
        for (int i = comboDown.size() - 1; i >= 0; i--) {
            raw(comboDown.get(i), false, 0);
        }
        comboDown.clear();
        comboActive = false;
        comboMask = 0;
    }

    public void releaseAll() {
        repeatEnd();
        cancelCombo();
        for (int vk : held) {
            raw(vk, false, wireMods);
        }
        held.clear();
        for (int bit : MOD_BITS) {
            if ((wireMods & bit) != 0) {
                wireMods &= ~bit;
                raw(KeyCodes.vkForModifierBit(bit), false, wireMods);
            }
        }
        wireMods = 0;
        oneShot = 0;
        locked = 0;
        notifyChanged();
    }
}
