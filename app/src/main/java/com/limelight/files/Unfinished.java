package com.limelight.files;

import org.json.JSONException;
import org.json.JSONObject;

final class Unfinished {
    static final long KEEP_MS = 3L * 24 * 60 * 60 * 1000;

    private static final long BOOT_ROOM_MS = 5 * 60 * 1000;

    static final class Part {
        final String mark;
        final String tag;
        final Ranges done;

        Part(String mark, String tag, Ranges done) {
            this.mark = mark;
            this.tag = tag;
            this.done = done;
        }
    }

    interface Trash {
        void forget(String mark);
    }

    private final Notes notes;

    Unfinished(Notes notes) {
        this.notes = notes;
    }

    static String key(String pc, String path, String phoneFolder) {
        return pc + "|" + phoneFolder + "|" + path;
    }

    synchronized void save(String key, Part part, long now, long boot) {
        try {
            notes.write(key, new JSONObject().put("mark", part.mark).put("tag", part.tag).put("done", part.done.write())
                    .put("at", now).put("boot", boot).toString());
        } catch (JSONException e) {
            notes.write(key, null);
        }
    }

    synchronized Part take(String key, long boot, Trash trash) {
        String text = notes.read(key);
        if (text == null) {
            return null;
        }
        notes.write(key, null);
        try {
            JSONObject from = new JSONObject(text);
            Part part = new Part(from.getString("mark"), from.getString("tag"), Ranges.read(from.getString("done")));
            if (Math.abs(from.getLong("boot") - boot) < BOOT_ROOM_MS) {
                return part;
            }
            trash.forget(part.mark);
        } catch (JSONException | NumberFormatException e) {
            return null;
        }
        return null;
    }

    synchronized void forget(String key) {
        notes.write(key, null);
    }

    synchronized void clean(long now, Trash trash) {
        for (String key : notes.keys()) {
            try {
                JSONObject from = new JSONObject(notes.read(key));
                if (Math.abs(now - from.getLong("at")) > KEEP_MS) {
                    notes.write(key, null);
                    trash.forget(from.getString("mark"));
                }
            } catch (JSONException | NullPointerException e) {
                notes.write(key, null);
            }
        }
    }
}
