package com.limelight.ui.keys;

import com.limelight.nvstream.input.KeyboardPacket;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

public class KeySender {
    public interface Host {
        boolean isReady();

        int sendKey(short keyMap, byte direction, byte modifiers);

        int sendText(String text);
    }

    public interface Listener {
        void onKeyStateChanged();
    }

    public interface Scheduler {
        void schedule(Runnable task, long delayMs);

        void cancel(Runnable task);
    }

    public interface ClipboardPaster {
        boolean setHostClipboard(String text);

        void cancel();
    }

    private static final int[] MOD_BITS = {
            KeyboardPacket.MODIFIER_CTRL,
            KeyboardPacket.MODIFIER_SHIFT,
            KeyboardPacket.MODIFIER_ALT,
            KeyboardPacket.MODIFIER_META
    };

    private static final int SHORTCUT_BITS = KeyboardPacket.MODIFIER_CTRL
            | KeyboardPacket.MODIFIER_ALT | KeyboardPacket.MODIFIER_META;

    private static final int VK_V = 0x56;

    private static final long REPEAT_DELAY_MS = 400;
    private static final long REPEAT_INTERVAL_MS = 50;
    private static final long COMBO_GAP_MS = 20;

    private final Host host;
    private final Scheduler scheduler;
    private final SendQueue queue;
    private final LinkedHashSet<Integer> held = new LinkedHashSet<>();
    private final LinkedHashSet<Integer> pressed = new LinkedHashSet<>();
    private int pressedMods;
    private Listener listener;
    private ClipboardPaster paster;
    private List<SendQueue.Op> captured;

    private boolean unicodeChars;
    private boolean shiftEnterNewline;

    private int oneShot;
    private int locked;
    private int wireMods;

    private int repeatVk = -1;
    private int repeatTemp;
    private final Runnable repeatTick = new Runnable() {
        @Override
        public void run() {
            if (repeatVk >= 0) {
                if (queue.isIdle()) {
                    raw(repeatVk, true, wireMods);
                }
                scheduler.schedule(this, REPEAT_INTERVAL_MS);
            }
        }
    };

    public KeySender(Host host, Scheduler scheduler) {
        this.host = host;
        this.scheduler = scheduler;
        this.queue = new SendQueue(host);
    }

    public void setListener(Listener listener) {
        this.listener = listener;
    }

    public void setClipboardPaster(ClipboardPaster paster) {
        this.paster = paster;
    }

    public void setUnicodeChars(boolean unicodeChars) {
        this.unicodeChars = unicodeChars;
    }

    public void setShiftEnterNewline(boolean shiftEnterNewline) {
        this.shiftEnterNewline = shiftEnterNewline;
    }

    boolean awaitIdle(long timeoutMs) {
        return queue.awaitIdle(timeoutMs);
    }

    public void shutdown(long timeoutMs) {
        queue.shutdown(timeoutMs);
    }

    private void notifyChanged() {
        if (listener != null) {
            listener.onKeyStateChanged();
        }
    }

    private void emit(SendQueue.Op op) {
        if (captured != null) {
            captured.add(op);
        } else {
            queue.add(op);
        }
    }

    private void raw(int vk, boolean down, int mods) {
        if (!host.isReady()) {
            return;
        }
        emit(SendQueue.Op.key((short) ((0x80 << 8) | vk),
                down ? KeyboardPacket.KEY_DOWN : KeyboardPacket.KEY_UP, (byte) mods));
    }

    private void text(String text) {
        if (host.isReady()) {
            emit(SendQueue.Op.text(text));
        }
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
            if ((temp & ~pressedMods & bit) != 0 && (wireMods & bit) != 0) {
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

    private boolean modifiersActive() {
        return (oneShot | locked | wireMods) != 0 || !held.isEmpty();
    }

    boolean shortcutActive() {
        return ((oneShot | locked) & SHORTCUT_BITS) != 0;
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
        if (held.remove(vk)) {
            raw(vk, false, wireMods);
            notifyChanged();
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

    public void press(int vk) {
        if (!host.isReady() || !pressed.add(vk)) {
            return;
        }
        int bit = KeyCodes.modifierBit(vk);
        if (bit != 0) {
            pressedMods |= bit;
            acquire(bit);
        } else if (!held.contains(vk)) {
            raw(vk, true, wireMods);
        }
    }

    public void unpress(int vk) {
        if (!pressed.remove(vk)) {
            return;
        }
        int bit = KeyCodes.modifierBit(vk);
        if (bit != 0) {
            pressedMods &= ~bit;
            release(bit & ~locked);
        } else if (!held.contains(vk)) {
            raw(vk, false, wireMods);
        }
    }

    public void repeatBegin(int vk) {
        repeatEnd();
        if (!host.isReady()) {
            return;
        }
        if (held.remove(vk)) {
            raw(vk, false, wireMods);
            notifyChanged();
        }
        repeatTemp = acquire(locked | oneShot);
        consumeOneShot();
        repeatVk = vk;
        raw(vk, true, wireMods);
        scheduler.schedule(repeatTick, REPEAT_DELAY_MS);
    }

    public void repeatEnd() {
        if (repeatVk < 0) {
            return;
        }
        scheduler.cancel(repeatTick);
        raw(repeatVk, false, wireMods);
        repeatVk = -1;
        release(repeatTemp & ~locked);
        repeatTemp = 0;
    }

    public void typeChar(int codePoint) {
        int[] map = KeyCodes.forChar(codePoint);
        boolean asText = unicodeChars && codePoint != '\n' && codePoint != '\t' && !modifiersActive();
        if (map != null && !asText) {
            tap(map[0], map[1] != 0 ? KeyboardPacket.MODIFIER_SHIFT : 0);
        } else if (host.isReady()) {
            text(new String(Character.toChars(codePoint)));
            consumeOneShot();
        }
    }

    static String normalizeNewlines(CharSequence text) {
        return text.toString().replace("\r\n", "\n").replace('\r', '\n').replace("\u0000", "");
    }

    public void typeText(CharSequence value) {
        if (value == null || !host.isReady()) {
            return;
        }
        String s = normalizeNewlines(value);
        if (s.isEmpty()) {
            return;
        }
        int start = 0;
        while (start < s.length() && modifiersActive()) {
            int cp = s.codePointAt(start);
            start += Character.charCount(cp);
            typeChar(cp);
        }
        if (start == 0 && s.codePointCount(0, s.length()) == 1) {
            typeChar(s.codePointAt(0));
            return;
        }
        for (int i = start; i <= s.length(); i++) {
            char c = i < s.length() ? s.charAt(i) : 0;
            if (i == s.length() || c == '\n' || c == '\t') {
                if (i > start) {
                    text(s.substring(start, i));
                }
                if (c == '\n') {
                    tap(KeyCodes.ENTER, shiftEnterNewline ? KeyboardPacket.MODIFIER_SHIFT : 0);
                } else if (c == '\t') {
                    tap(KeyCodes.TAB, 0);
                }
                start = i + 1;
            }
        }
    }

    public void paste(CharSequence value) {
        paste(value, false);
    }

    public void pasteClip(CharSequence value) {
        paste(value, true);
    }

    private void paste(CharSequence value, boolean singleLine) {
        if (value == null || !host.isReady()) {
            return;
        }
        String s = normalizeNewlines(value);
        boolean multiLine = s.length() > 1 && s.indexOf('\n') >= 0;
        if (paster == null || s.isEmpty() || !(singleLine || multiLine) || modifiersActive()) {
            typeText(s);
            return;
        }
        List<SendQueue.Op> fallback = new ArrayList<>();
        captured = fallback;
        typeText(s);
        List<SendQueue.Op> shortcut = new ArrayList<>();
        captured = shortcut;
        tap(VK_V, KeyboardPacket.MODIFIER_CTRL);
        captured = null;
        queue.add(SendQueue.Op.paste(s, paster, shortcut, fallback));
    }

    public void erase(int count, boolean withModifiers) {
        int saved = oneShot;
        if (!withModifiers) {
            oneShot = 0;
        }
        for (int i = 0; i < count; i++) {
            tap(KeyCodes.BACKSPACE, 0);
        }
        if (!withModifiers) {
            oneShot = saved;
        }
    }

    public void combo(int[] vks) {
        if (vks == null || vks.length == 0 || !host.isReady()) {
            return;
        }
        int temp = acquire(locked | oneShot);
        int mask = 0;
        List<Integer> pressed = new ArrayList<>();
        for (int vk : vks) {
            int bit = KeyCodes.modifierBit(vk);
            if ((wireMods & bit) != 0 || held.contains(vk)) {
                continue;
            }
            if (!pressed.isEmpty()) {
                emit(SendQueue.Op.delay(COMBO_GAP_MS));
            }
            mask |= bit;
            pressed.add(vk);
            raw(vk, true, mask | wireMods);
        }
        for (int i = pressed.size() - 1; i >= 0; i--) {
            int vk = pressed.get(i);
            emit(SendQueue.Op.delay(COMBO_GAP_MS));
            raw(vk, false, mask | wireMods);
            mask &= ~KeyCodes.modifierBit(vk);
        }
        release(temp);
        consumeOneShot();
    }

    public void releaseHeld() {
        repeatEnd();
        for (int vk : held) {
            if (!pressed.contains(vk)) {
                raw(vk, false, wireMods);
            }
        }
        held.clear();
        oneShot = 0;
        locked = 0;
        release(wireMods);
        notifyChanged();
    }

    public void releaseAll() {
        repeatEnd();
        for (int vk : held) {
            raw(vk, false, wireMods);
        }
        for (int vk : pressed) {
            if (KeyCodes.modifierBit(vk) == 0 && !held.contains(vk)) {
                raw(vk, false, wireMods);
            }
        }
        held.clear();
        pressed.clear();
        pressedMods = 0;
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
