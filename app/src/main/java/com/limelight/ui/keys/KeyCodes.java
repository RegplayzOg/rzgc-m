package com.limelight.ui.keys;

import com.limelight.nvstream.input.KeyboardPacket;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

public final class KeyCodes {
    public static final int CTRL = 0xA2;
    public static final int SHIFT = 0xA0;
    public static final int ALT = 0xA4;
    public static final int WIN = 0x5B;
    public static final int ESC = 0x1B;
    public static final int TAB = 0x09;
    public static final int ENTER = 0x0D;
    public static final int BACKSPACE = 0x08;
    public static final int DELETE = 0x2E;
    public static final int INSERT = 0x2D;
    public static final int HOME = 0x24;
    public static final int END = 0x23;
    public static final int PGUP = 0x21;
    public static final int PGDN = 0x22;
    public static final int LEFT = 0x25;
    public static final int UP = 0x26;
    public static final int RIGHT = 0x27;
    public static final int DOWN = 0x28;
    public static final int SPACE = 0x20;
    public static final int PRTSC = 0x2C;
    public static final int F1 = 0x70;

    private static final Map<String, Integer> TOKENS = new HashMap<>();
    private static final Map<Character, int[]> CHARS = new HashMap<>();

    static {
        TOKENS.put("ctrl", CTRL);
        TOKENS.put("control", CTRL);
        TOKENS.put("shift", SHIFT);
        TOKENS.put("alt", ALT);
        TOKENS.put("win", WIN);
        TOKENS.put("meta", WIN);
        TOKENS.put("super", WIN);
        TOKENS.put("esc", ESC);
        TOKENS.put("escape", ESC);
        TOKENS.put("tab", TAB);
        TOKENS.put("enter", ENTER);
        TOKENS.put("return", ENTER);
        TOKENS.put("space", SPACE);
        TOKENS.put("backspace", BACKSPACE);
        TOKENS.put("bksp", BACKSPACE);
        TOKENS.put("delete", DELETE);
        TOKENS.put("del", DELETE);
        TOKENS.put("insert", INSERT);
        TOKENS.put("ins", INSERT);
        TOKENS.put("home", HOME);
        TOKENS.put("end", END);
        TOKENS.put("pgup", PGUP);
        TOKENS.put("pageup", PGUP);
        TOKENS.put("pgdn", PGDN);
        TOKENS.put("pagedown", PGDN);
        TOKENS.put("up", UP);
        TOKENS.put("down", DOWN);
        TOKENS.put("left", LEFT);
        TOKENS.put("right", RIGHT);
        TOKENS.put("prtsc", PRTSC);
        TOKENS.put("printscreen", PRTSC);
        for (int i = 1; i <= 12; i++) {
            TOKENS.put("f" + i, F1 + i - 1);
        }
        for (char c = 'a'; c <= 'z'; c++) {
            TOKENS.put(String.valueOf(c), 0x41 + (c - 'a'));
            CHARS.put(c, new int[]{0x41 + (c - 'a'), 0});
            char u = Character.toUpperCase(c);
            CHARS.put(u, new int[]{0x41 + (c - 'a'), 1});
        }
        for (char c = '0'; c <= '9'; c++) {
            TOKENS.put(String.valueOf(c), 0x30 + (c - '0'));
            CHARS.put(c, new int[]{0x30 + (c - '0'), 0});
        }
        String shiftedDigits = ")!@#$%^&*(";
        for (int i = 0; i < shiftedDigits.length(); i++) {
            CHARS.put(shiftedDigits.charAt(i), new int[]{0x30 + i, 1});
        }
        String oemPlain = ";=,-./`[\\]'";
        int[] oemVk = {0xBA, 0xBB, 0xBC, 0xBD, 0xBE, 0xBF, 0xC0, 0xDB, 0xDC, 0xDD, 0xDE};
        String oemShifted = ":+<_>?~{|}\"";
        for (int i = 0; i < oemPlain.length(); i++) {
            TOKENS.put(String.valueOf(oemPlain.charAt(i)), oemVk[i]);
            CHARS.put(oemPlain.charAt(i), new int[]{oemVk[i], 0});
            CHARS.put(oemShifted.charAt(i), new int[]{oemVk[i], 1});
        }
        CHARS.put(' ', new int[]{SPACE, 0});
        CHARS.put('\n', new int[]{ENTER, 0});
        CHARS.put('\t', new int[]{TAB, 0});
    }

    private KeyCodes() {
    }

    public static int[] forChar(int codePoint) {
        if (codePoint > 0xFFFF) {
            return null;
        }
        return CHARS.get((char) codePoint);
    }

    public static int[] parseCombo(String text) {
        if (text == null) {
            return null;
        }
        String[] parts = text.trim().toLowerCase(Locale.ROOT).split("\\+");
        int[] out = new int[parts.length];
        int n = 0;
        for (String part : parts) {
            String t = part.trim();
            if (t.isEmpty()) {
                continue;
            }
            Integer vk = TOKENS.get(t);
            if (vk == null) {
                return null;
            }
            out[n++] = vk;
        }
        if (n == 0) {
            return null;
        }
        int[] res = new int[n];
        System.arraycopy(out, 0, res, 0, n);
        return res;
    }

    public static String normalizeCombo(String text) {
        int[] vks = parseCombo(text);
        if (vks == null) {
            return null;
        }
        StringBuilder sb = new StringBuilder();
        String[] parts = text.trim().toLowerCase(Locale.ROOT).split("\\+");
        for (String part : parts) {
            String t = part.trim();
            if (t.isEmpty()) {
                continue;
            }
            if (sb.length() > 0) {
                sb.append('+');
            }
            sb.append(t);
        }
        return sb.toString();
    }

    public static String label(String combo) {
        StringBuilder sb = new StringBuilder();
        for (String part : combo.split("\\+")) {
            if (part.isEmpty()) {
                continue;
            }
            if (sb.length() > 0) {
                sb.append('+');
            }
            if (part.length() <= 3 && !part.equals("alt") && !part.equals("win") && !part.equals("esc") && !part.equals("tab")) {
                sb.append(part.toUpperCase(Locale.ROOT));
            } else {
                sb.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1));
            }
        }
        return sb.toString();
    }

    public static int modifierBit(int vk) {
        switch (vk) {
            case SHIFT:
                return KeyboardPacket.MODIFIER_SHIFT;
            case CTRL:
                return KeyboardPacket.MODIFIER_CTRL;
            case ALT:
                return KeyboardPacket.MODIFIER_ALT;
            case WIN:
                return KeyboardPacket.MODIFIER_META;
            default:
                return 0;
        }
    }

    public static int vkForModifierBit(int bit) {
        switch (bit) {
            case KeyboardPacket.MODIFIER_SHIFT:
                return SHIFT;
            case KeyboardPacket.MODIFIER_CTRL:
                return CTRL;
            case KeyboardPacket.MODIFIER_ALT:
                return ALT;
            default:
                return WIN;
        }
    }
}
