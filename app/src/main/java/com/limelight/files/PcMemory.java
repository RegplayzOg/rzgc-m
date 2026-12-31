package com.limelight.files;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class PcMemory {
    static final int MOST_RECENT = 24;
    static final int MOST_SPOTS = 200;

    private static final String NOTES = "FilesMemory";
    private static final long FIRST_SECONDS_MS = 10_000;
    private static final long LAST_SECONDS_MS = 15_000;
    private static final int LAST_PART = 20;

    public static final class Spot {
        public final long position;
        public final long length;

        Spot(long position, long length) {
            this.position = position;
            this.length = length;
        }

        public int percent() {
            return length <= 0 ? 0 : (int) Math.min(100, position * 100 / length);
        }
    }

    private final Notes notes;
    private final String pc;

    PcMemory(Notes notes, String pc) {
        this.notes = notes;
        this.pc = pc;
    }

    public static PcMemory of(Context context, PcLink pc) {
        return new PcMemory(Notes.open(context, NOTES), pc.uuid);
    }

    private JSONArray read(String what) {
        String text = notes.read(what + "|" + pc);
        try {
            return text == null ? new JSONArray() : new JSONArray(text);
        } catch (JSONException e) {
            return new JSONArray();
        }
    }

    private void write(String what, JSONArray value) {
        notes.write(what + "|" + pc, value.length() == 0 ? null : value.toString());
    }

    private static JSONArray without(JSONArray list, String path, int most) {
        JSONArray out = new JSONArray();
        for (int i = 0; i < list.length() && out.length() < most; i++) {
            JSONObject entry = list.optJSONObject(i);
            if (entry != null && !path.equals(entry.optString("path"))) {
                out.put(entry);
            }
        }
        return out;
    }

    private void putFirst(String what, JSONObject entry, int most) throws JSONException {
        JSONArray out = new JSONArray().put(entry);
        JSONArray rest = without(read(what), entry.getString("path"), most - 1);
        for (int i = 0; i < rest.length(); i++) {
            out.put(rest.get(i));
        }
        write(what, out);
    }

    private JSONObject find(String what, String path) {
        JSONArray list = read(what);
        for (int i = 0; i < list.length(); i++) {
            JSONObject entry = list.optJSONObject(i);
            if (entry != null && path.equals(entry.optString("path"))) {
                return entry;
            }
        }
        return null;
    }

    public List<String> pins() {
        List<String> out = new ArrayList<>();
        JSONArray list = read("pins");
        for (int i = 0; i < list.length(); i++) {
            out.add(list.optJSONObject(i).optString("path"));
        }
        return out;
    }

    public boolean isPinned(String path) {
        return find("pins", path) != null;
    }

    public void pin(String path, boolean on) {
        try {
            JSONArray list = without(read("pins"), path, Integer.MAX_VALUE);
            write("pins", on ? list.put(new JSONObject().put("path", path)) : list);
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    public List<FileItem> recent() {
        List<FileItem> out = new ArrayList<>();
        JSONArray list = read("recent");
        for (int i = 0; i < list.length(); i++) {
            JSONObject entry = list.optJSONObject(i);
            String path = entry.optString("path");
            String folder = RemotePath.parent(path);
            if (folder != null) {
                out.add(new FileItem(folder, RemotePath.name(path), false, entry.optLong("size"),
                        entry.optLong("changed"), false, false, false));
            }
        }
        return out;
    }

    public void opened(FileItem item) {
        try {
            putFirst("recent", new JSONObject().put("path", item.path()).put("size", item.size)
                    .put("changed", item.modified), MOST_RECENT);
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    public void forget(String path) {
        write("recent", without(read("recent"), path, Integer.MAX_VALUE));
        write("spots", without(read("spots"), path, Integer.MAX_VALUE));
    }

    public void forgetRecent() {
        write("recent", new JSONArray());
    }

    public Map<String, Integer> percents() {
        Map<String, Integer> out = new HashMap<>();
        JSONArray list = read("spots");
        for (int i = 0; i < list.length(); i++) {
            JSONObject entry = list.optJSONObject(i);
            out.put(entry.optString("path"), new Spot(entry.optLong("at"), entry.optLong("of")).percent());
        }
        return out;
    }

    public Spot spot(String path) {
        JSONObject entry = find("spots", path);
        return entry == null ? null : new Spot(entry.optLong("at"), entry.optLong("of"));
    }

    public void stopped(String path, long position, long length) {
        boolean over = length > 0 && length - position < Math.max(1000, Math.min(LAST_SECONDS_MS, length / LAST_PART));
        if (over || position < Math.min(FIRST_SECONDS_MS, length / LAST_PART)) {
            if (find("spots", path) != null) {
                write("spots", without(read("spots"), path, Integer.MAX_VALUE));
            }
            return;
        }
        try {
            putFirst("spots", new JSONObject().put("path", path).put("at", position).put("of", length), MOST_SPOTS);
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }
}
