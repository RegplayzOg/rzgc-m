package com.limelight.ui.pad;

import com.limelight.nvstream.input.MouseButtonPacket;
import com.limelight.ui.keys.KeyCodes;

final class PadKeys {
    static final String STICK = "stick";
    static final String MOUSE_LEFT = "mouse_left";
    static final String MOUSE_RIGHT = "mouse_right";
    static final String MOUSE_MIDDLE = "mouse_middle";
    static final String WHEEL_UP = "wheel_up";
    static final String WHEEL_DOWN = "wheel_down";

    static final int INVALID = -1;
    static final int MOUSE_BASE = 0x100;
    static final int CODE_COUNT = 0x110;
    static final int CODE_WHEEL_UP = 0x200;
    static final int CODE_WHEEL_DOWN = 0x201;
    static final int CODE_STICK = 0x300;

    private PadKeys() {
    }

    static int code(String key) {
        if (key == null) {
            return INVALID;
        }
        switch (key) {
            case STICK:
                return CODE_STICK;
            case MOUSE_LEFT:
                return MOUSE_BASE + MouseButtonPacket.BUTTON_LEFT;
            case MOUSE_RIGHT:
                return MOUSE_BASE + MouseButtonPacket.BUTTON_RIGHT;
            case MOUSE_MIDDLE:
                return MOUSE_BASE + MouseButtonPacket.BUTTON_MIDDLE;
            case WHEEL_UP:
                return CODE_WHEEL_UP;
            case WHEEL_DOWN:
                return CODE_WHEEL_DOWN;
            default:
                int[] vks = KeyCodes.parseCombo(key);
                return vks != null && vks.length == 1 ? vks[0] : INVALID;
        }
    }

    static boolean isWheel(int code) {
        return code == CODE_WHEEL_UP || code == CODE_WHEEL_DOWN;
    }

    static boolean isMouse(int code) {
        return code >= MOUSE_BASE && code < CODE_COUNT;
    }

    static boolean looks(int code) {
        return code == MOUSE_BASE + MouseButtonPacket.BUTTON_LEFT
                || code == MOUSE_BASE + MouseButtonPacket.BUTTON_RIGHT
                || code >= 'A' && code <= 'Z' || code >= '0' && code <= '9';
    }

    static String label(String key) {
        switch (key) {
            case STICK:
                return "WASD stick";
            case MOUSE_LEFT:
                return "Left click";
            case MOUSE_RIGHT:
                return "Right click";
            case MOUSE_MIDDLE:
                return "Middle click";
            case WHEEL_UP:
                return "Wheel up";
            case WHEEL_DOWN:
                return "Wheel down";
            case "backspace":
                return "Bksp";
            case "delete":
                return "Del";
            case "up":
                return "Up";
            default:
                return KeyCodes.label(key);
        }
    }
}
