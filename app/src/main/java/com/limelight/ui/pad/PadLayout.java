package com.limelight.ui.pad;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

final class PadLayout {
    static final int MAX_CONTROLS = 48;
    private static final float MAX_OFFSET = 4000;

    final List<PadControl> controls = new ArrayList<>();
    float refWidth;
    float refHeight;
    float refScale = 1;

    static PadLayout defaults() {
        PadLayout l = new PadLayout();
        l.add(PadKeys.STICK, null, false, 136, false, 84, true, 84);
        l.add("space", "Jump", false, 76, true, 54, true, 54);
        l.add(PadKeys.MOUSE_LEFT, null, false, 64, true, 111, true, 109);
        l.add(PadKeys.MOUSE_RIGHT, null, false, 60, true, 46, true, 135);
        l.add("e", null, false, 48, true, 124, true, 40);
        l.add("q", null, false, 48, true, 180, true, 40);
        l.add("f", null, false, 48, true, 173, true, 96);
        l.add(PadKeys.WHEEL_UP, "Prev", false, 48, true, 167, true, 152);
        l.add(PadKeys.WHEEL_DOWN, "Next", false, 48, true, 111, true, 174);
        l.add("shift", "Sneak", true, 52, false, 50, true, 184);
        l.add("ctrl", "Sprint", true, 52, false, 118, true, 184);
        l.add("esc", null, false, 44, false, 36, false, 34);
        l.add("tab", null, false, 44, false, 88, false, 34);
        l.add("t", "Chat", false, 44, false, 140, false, 34);
        return l;
    }

    void add(String key, String label, boolean toggle, float size,
             boolean right, float x, boolean bottom, float y) {
        controls.add(new PadControl(key, label, toggle, size, right, x, bottom, y));
    }

    boolean hasStick() {
        for (PadControl c : controls) {
            if (c.isStick()) {
                return true;
            }
        }
        return false;
    }

    boolean isReference(float width, float height) {
        return refWidth > 0 && Math.abs(refWidth - width) < 2 && Math.abs(refHeight - height) < 2;
    }

    String toJson() {
        JSONObject root = write();
        return root == null ? null : root.toString();
    }

    JSONObject write() {
        try {
            JSONArray list = new JSONArray();
            for (PadControl c : controls) {
                JSONObject o = new JSONObject();
                o.put("key", c.key);
                if (c.label != null) {
                    o.put("label", c.label);
                }
                o.put("toggle", c.toggle);
                o.put("look", c.look);
                o.put("size", round(c.size));
                o.put("right", c.right);
                o.put("x", round(c.x));
                o.put("bottom", c.bottom);
                o.put("y", round(c.y));
                list.put(o);
            }
            JSONObject root = new JSONObject();
            root.put("version", 1);
            root.put("width", round(refWidth));
            root.put("height", round(refHeight));
            root.put("scale", refScale);
            root.put("controls", list);
            return root;
        } catch (JSONException e) {
            return null;
        }
    }

    static PadLayout fromJson(String text) {
        try {
            PadLayout l = text == null ? null : read(new JSONObject(text));
            return l != null ? l : defaults();
        } catch (JSONException e) {
            return defaults();
        }
    }

    static PadLayout read(JSONObject root) {
        if (root == null) {
            return null;
        }
        try {
            JSONArray list = root.getJSONArray("controls");
            PadLayout l = new PadLayout();
            for (int i = 0; i < list.length() && l.controls.size() < MAX_CONTROLS; i++) {
                PadControl c = readControl(list.optJSONObject(i));
                if (c != null && !(c.isStick() && l.hasStick())) {
                    l.controls.add(c);
                }
            }
            if (l.controls.isEmpty() && list.length() > 0) {
                return null;
            }
            float width = (float) root.optDouble("width", 0);
            float height = (float) root.optDouble("height", 0);
            float scale = (float) root.optDouble("scale", 1);
            if (width > 0 && height > 0 && scale >= PadFit.MIN_SCALE - 0.01f && scale <= 1
                    && width < MAX_OFFSET && height < MAX_OFFSET) {
                l.refWidth = width;
                l.refHeight = height;
                l.refScale = scale;
            }
            return l;
        } catch (JSONException e) {
            return null;
        }
    }

    private static PadControl readControl(JSONObject o) {
        if (o == null) {
            return null;
        }
        String key = o.optString("key", "");
        double size = o.optDouble("size", Double.NaN);
        double x = o.optDouble("x", Double.NaN);
        double y = o.optDouble("y", Double.NaN);
        if (PadKeys.code(key) == PadKeys.INVALID || !usable(size) || !usable(x) || !usable(y)) {
            return null;
        }
        String label = o.optString("label", "");
        PadControl c = new PadControl(key, label.isEmpty() ? null : label, o.optBoolean("toggle"), (float) size,
                o.optBoolean("right"), (float) x, o.optBoolean("bottom"), (float) y);
        c.look = c.canLook() && o.optBoolean("look", c.look);
        return c;
    }

    private static boolean usable(double v) {
        return v >= 0 && v <= MAX_OFFSET;
    }

    private static double round(float v) {
        return Math.round(v * 100) / 100.0;
    }
}
