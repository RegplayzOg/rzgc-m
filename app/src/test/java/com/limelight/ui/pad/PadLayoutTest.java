package com.limelight.ui.pad;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class PadLayoutTest {
    private static void assertDefault(String json) {
        assertEquals(PadLayout.defaults().toJson(), PadLayout.fromJson(json).toJson());
    }

    @Test
    public void badTextFallsBackToDefault() {
        assertDefault(null);
        assertDefault("");
        assertDefault("not json");
        assertDefault("{}");
        assertDefault("[]");
        assertDefault("{\"controls\":7}");
        assertDefault("{\"controls\":[null,3,{\"key\":\"zzz\",\"size\":50,\"x\":1,\"y\":1}]}");
        assertDefault("{\"controls\":[{\"key\":\"e\",\"size\":50}]}");
    }

    @Test
    public void badEntriesAreSkippedAndValuesLimited() {
        PadLayout l = PadLayout.fromJson("{\"width\":-3,\"controls\":[{\"key\":\"a+b\",\"size\":50,\"x\":1,\"y\":1},"
                + "{\"key\":\"e\",\"size\":999,\"x\":10,\"y\":20,\"toggle\":true},"
                + "{\"key\":\"wheel_up\",\"size\":1,\"x\":10,\"y\":20,\"toggle\":true},"
                + "{\"key\":\"stick\",\"size\":136,\"x\":10,\"y\":20},{\"key\":\"stick\",\"size\":136,\"x\":10,\"y\":20}]}");
        assertEquals(3, l.controls.size());
        assertEquals(PadControl.MAX_BUTTON, l.controls.get(0).size, 0);
        assertTrue(l.controls.get(0).toggle);
        assertFalse(l.controls.get(1).toggle);
        assertEquals(PadControl.MIN_BUTTON, l.controls.get(1).size, 0);
        assertEquals(0, l.refWidth, 0);
    }

    @Test
    public void emptyLayoutIsKept() {
        PadLayout l = PadLayout.defaults();
        l.controls.clear();
        assertEquals(0, PadLayout.fromJson(l.toJson()).controls.size());
    }

    @Test
    public void everyDefaultKeyIsKnown() {
        for (PadControl c : PadLayout.defaults().controls) {
            assertTrue(c.key, c.code != PadKeys.INVALID);
        }
    }
}
