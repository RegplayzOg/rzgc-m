package com.limelight.nvstream.clipboard;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.junit.Test;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;

public class ClipTextTest {
    private static String build(JSONArray parts) throws JSONException {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < parts.length(); i++) {
            JSONObject part = parts.getJSONObject(i);
            if (part.has("u16")) {
                JSONArray units = part.getJSONArray("u16");
                for (int j = 0; j < units.length(); j++) {
                    out.append((char) units.getInt(j));
                }
            } else {
                String text = part.getString("s");
                for (int j = 0; j < part.optInt("n", 1); j++) {
                    out.append(text);
                }
            }
        }
        return out.toString();
    }

    @Test
    public void matchesTheSharedVectors() throws Exception {
        JSONArray vectors;
        try (InputStream stream = ClipTextTest.class.getResourceAsStream("/clipboard-vectors.json")) {
            JSONObject root = new JSONObject(new String(stream.readAllBytes(), StandardCharsets.UTF_8));
            assertEquals(ClipText.MAX_BYTES, root.getInt("client_cap_bytes"));
            vectors = root.getJSONArray("vectors");
        }
        assertEquals(26, vectors.length());
        for (int i = 0; i < vectors.length(); i++) {
            JSONObject vector = vectors.getJSONObject(i);
            String name = vector.getString("name");
            String expected = build(vector.getJSONArray("canonical_parts"));
            ClipText actual = ClipText.of(build(vector.getJSONArray("input_parts")));
            assertEquals(name, expected, actual.text);
            assertArrayEquals(name, expected.getBytes(StandardCharsets.UTF_8), actual.bytes);
            assertEquals(name, vector.getInt("canonical_utf8_bytes"), actual.bytes.length);
            assertEquals(name, vector.getString("canonical_sha256"), actual.hash);
            assertEquals(name, vector.getBoolean("empty"), actual.isEmpty());
            assertEquals(name, vector.getBoolean("within_client_cap"), !actual.isTooLarge());
        }
    }
}
