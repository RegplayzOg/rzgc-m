package com.limelight.ui.pad;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

final class PadLoadouts {
    static final int MAX = 12;
    static final int MAX_NAME = 24;
    static final int MIN_LOOK = 25;
    static final int MAX_LOOK = 300;
    static final int DEFAULT_LOOK = 100;

    static final class Loadout {
        String name;
        String base;
        int look;
        PadLayout layout;

        Loadout(String name, String base, int look, PadLayout layout) {
            this.name = name;
            this.base = PadPresets.known(base);
            this.look = clampLook(look);
            this.layout = layout;
        }
    }

    private final List<Loadout> list = new ArrayList<>();
    private int current;

    private PadLoadouts() {
    }

    static int clampLook(int percent) {
        return Math.max(MIN_LOOK, Math.min(MAX_LOOK, percent));
    }

    static PadLoadouts load(String json, String oldLayout, int oldLook) {
        PadLoadouts saved = fromJson(json);
        if (saved != null) {
            return saved;
        }
        PadLoadouts l = new PadLoadouts();
        if (oldLayout != null) {
            l.list.add(new Loadout("Loadout 1", PadPresets.MINECRAFT, oldLook, PadLayout.fromJson(oldLayout)));
        }
        l.list.add(new Loadout(PadPresets.name(PadPresets.MINECRAFT), PadPresets.MINECRAFT, oldLook,
                PadPresets.layout(PadPresets.MINECRAFT)));
        l.list.add(new Loadout(PadPresets.name(PadPresets.BLOX_FRUITS), PadPresets.BLOX_FRUITS, oldLook,
                PadPresets.layout(PadPresets.BLOX_FRUITS)));
        return l;
    }

    private static PadLoadouts fromJson(String json) {
        if (json == null) {
            return null;
        }
        try {
            JSONObject root = new JSONObject(json);
            JSONArray saved = root.getJSONArray("loadouts");
            PadLoadouts l = new PadLoadouts();
            int chosen = root.optInt("current", 0);
            for (int i = 0; i < saved.length() && l.list.size() < MAX; i++) {
                JSONObject o = saved.optJSONObject(i);
                PadLayout layout = o == null ? null : PadLayout.read(o.optJSONObject("layout"));
                if (layout == null) {
                    continue;
                }
                if (i == chosen) {
                    l.current = l.list.size();
                }
                l.list.add(new Loadout(l.freeName(o.optString("name", ""), null), o.optString("base", ""),
                        o.optInt("look", DEFAULT_LOOK), layout));
            }
            return l.list.isEmpty() ? null : l;
        } catch (JSONException e) {
            return null;
        }
    }

    String toJson() {
        try {
            JSONArray out = new JSONArray();
            for (Loadout loadout : list) {
                JSONObject o = new JSONObject();
                o.put("name", loadout.name);
                o.put("base", loadout.base);
                o.put("look", loadout.look);
                o.put("layout", loadout.layout.write());
                out.put(o);
            }
            JSONObject root = new JSONObject();
            root.put("version", 1);
            root.put("current", current);
            root.put("loadouts", out);
            return root.toString();
        } catch (JSONException e) {
            return null;
        }
    }

    int size() {
        return list.size();
    }

    int index() {
        return current;
    }

    Loadout current() {
        return list.get(current);
    }

    List<String> names() {
        List<String> names = new ArrayList<>();
        for (Loadout loadout : list) {
            names.add(loadout.name);
        }
        return names;
    }

    boolean select(int index) {
        if (index < 0 || index >= list.size() || index == current) {
            return false;
        }
        current = index;
        return true;
    }

    boolean canAdd() {
        return list.size() < MAX;
    }

    boolean addPreset(String key) {
        return add(PadPresets.name(key), key, PadPresets.layout(key));
    }

    boolean addCopy() {
        return add(current().name, current().base, PadLayout.fromJson(current().layout.toJson()));
    }

    private boolean add(String name, String base, PadLayout layout) {
        if (!canAdd()) {
            return false;
        }
        list.add(new Loadout(freeName(name, null), base, current().look, layout));
        current = list.size() - 1;
        return true;
    }

    void rename(String name) {
        current().name = freeName(name, current());
    }

    boolean canRemove() {
        return list.size() > 1;
    }

    boolean remove() {
        if (!canRemove()) {
            return false;
        }
        list.remove(current);
        current = Math.max(0, current - 1);
        return true;
    }

    private String freeName(String wanted, Loadout self) {
        String name = wanted.trim().replaceAll("\\s+", " ");
        if (name.isEmpty()) {
            name = self != null ? self.name : "Loadout";
        }
        name = shorten(name, MAX_NAME);
        if (!taken(name, self)) {
            return name;
        }
        String stem = name.replaceAll(" \\d{1,3}$", "");
        for (int n = 2; ; n++) {
            String end = " " + n;
            String next = shorten(stem, MAX_NAME - end.length()) + end;
            if (!taken(next, self)) {
                return next;
            }
        }
    }

    private static String shorten(String name, int limit) {
        if (name.length() <= limit) {
            return name;
        }
        int end = Character.isHighSurrogate(name.charAt(limit - 1)) ? limit - 1 : limit;
        return name.substring(0, end).trim();
    }

    private boolean taken(String name, Loadout self) {
        for (Loadout loadout : list) {
            if (loadout != self && loadout.name.equalsIgnoreCase(name)) {
                return true;
            }
        }
        return false;
    }
}
