package com.limelight.ui.pad;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;

public class PadLoadoutsTest {
    private static PadLoadouts fresh() {
        return PadLoadouts.load(null, null, 100);
    }

    private static PadLoadouts again(PadLoadouts l) {
        return PadLoadouts.load(l.toJson(), null, 100);
    }

    @Test
    public void startsWithReadyMadeLoadouts() {
        PadLoadouts l = fresh();
        assertEquals(Arrays.asList("Minecraft", "Blox Fruits"), l.names());
        assertEquals(PadLayout.defaults().toJson(), l.current().layout.toJson());
    }

    @Test
    public void oldLayoutAndSpeedAreKept() {
        PadLayout old = PadLayout.defaults();
        old.controls.remove(3);
        old.controls.get(1).setSize(99);
        PadLoadouts l = PadLoadouts.load(null, old.toJson(), 180);
        assertEquals(Arrays.asList("Loadout 1", "Minecraft", "Blox Fruits"), l.names());
        assertEquals(old.toJson(), l.current().layout.toJson());
        assertEquals(180, l.current().look);
        assertEquals(l.toJson(), again(l).toJson());
    }

    @Test
    public void oldLayoutWithoutAimGetsItOnLetters() {
        PadLoadouts l = PadLoadouts.load(null, "{\"controls\":[{\"key\":\"c\",\"size\":50,\"x\":60,\"y\":60},"
                + "{\"key\":\"space\",\"size\":50,\"x\":160,\"y\":60},{\"key\":\"wheel_up\",\"size\":50,\"x\":260,\"y\":60,\"look\":true}]}", 100);
        assertTrue(l.current().layout.controls.get(0).look);
        assertFalse(l.current().layout.controls.get(1).look);
        assertFalse(l.current().layout.controls.get(2).look);
    }

    @Test
    public void loadoutsStaySeparate() {
        PadLoadouts l = fresh();
        assertTrue(l.addCopy());
        assertEquals("Minecraft 2", l.current().name);
        l.current().layout.controls.clear();
        l.current().look = 200;
        l = again(l);
        assertEquals(2, l.index());
        assertEquals(0, l.current().layout.controls.size());
        assertEquals(200, l.current().look);
        assertTrue(l.select(0));
        assertEquals(14, l.current().layout.controls.size());
        assertEquals(100, l.current().look);
        assertFalse(l.select(0));
        assertFalse(l.select(9));
        assertFalse(l.select(-1));
        assertNotSame(PadPresets.layout(PadPresets.BASIC), PadPresets.layout(PadPresets.BASIC));
    }

    @Test
    public void namesAreCleanAndUnique() {
        PadLoadouts l = fresh();
        l.rename("  Blox   Fruits ");
        assertEquals("Blox Fruits 2", l.current().name);
        l.rename("   ");
        assertEquals("Blox Fruits 2", l.current().name);
        l.rename("Blox Fruits 2");
        assertEquals("Blox Fruits 2", l.current().name);
        l.rename("abcdefghijklmnopqrstuvwxyz");
        assertEquals("abcdefghijklmnopqrstuvwx", l.current().name);
        assertTrue(l.addCopy());
        assertEquals("abcdefghijklmnopqrstuv 2", l.current().name);
        assertTrue(l.addCopy());
        assertEquals("abcdefghijklmnopqrstuv 3", l.current().name);
        assertEquals(l.names(), again(l).names());
    }

    @Test
    public void limitsAndRemoving() {
        PadLoadouts l = fresh();
        while (l.canAdd()) {
            assertTrue(l.addPreset(PadPresets.BASIC));
        }
        assertEquals(PadLoadouts.MAX, l.size());
        assertFalse(l.addCopy());
        assertFalse(l.addPreset(PadPresets.BASIC));
        while (l.canRemove()) {
            assertTrue(l.remove());
            assertTrue(l.index() >= 0 && l.index() < l.size());
        }
        assertFalse(l.remove());
        assertEquals("Minecraft", l.current().name);
    }

    @Test
    public void brokenTextFallsBack() {
        for (String bad : new String[]{"", "{", "[]", "{\"loadouts\":3}", "{\"loadouts\":[]}", "{\"loadouts\":[null,4,{\"name\":\"x\"}]}"}) {
            assertEquals(fresh().toJson(), PadLoadouts.load(bad, null, 100).toJson());
        }
        PadLoadouts l = PadLoadouts.load("{\"current\":2,\"loadouts\":[null,{\"layout\":{\"controls\":[]}},"
                + "{\"name\":\"Two\",\"look\":9999,\"base\":\"?\",\"layout\":{\"controls\":[]}}]}", null, 100);
        assertEquals(Arrays.asList("Loadout", "Two"), l.names());
        assertEquals("Two", l.current().name);
        assertEquals(PadLoadouts.MAX_LOOK, l.current().look);
        assertEquals(PadPresets.MINECRAFT, l.current().base);
    }

    @Test
    public void changingAKeyKeepsThePlace() {
        PadControl jump = PadLayout.defaults().controls.get(1);
        PadControl c = jump.withKey("c");
        assertEquals("C", c.title());
        assertTrue(c.look);
        assertEquals(jump.x, c.x, 0);
        assertEquals(jump.size, c.size, 0);
        c.look = false;
        assertFalse(c.withKey("v").look);
        jump.look = true;
        assertTrue(jump.withKey("shift").look);
        assertFalse(jump.withKey("wheel_up").look);
    }

    @Test
    public void presetsFitWithoutTouching() {
        float[][] screens = {{640, 360}, {720, 360}, {800, 360}, {915, 412}, {1280, 800}};
        for (int p = 0; p < PadPresets.count(); p++) {
            PadLayout l = PadPresets.layout(PadPresets.key(p));
            for (PadControl c : l.controls) {
                assertTrue(c.key, c.code != PadKeys.INVALID);
            }
            for (float[] s : screens) {
                PadFit fit = new PadFit(l, s[0], s[1]);
                String where = PadPresets.name(p) + " " + s[0] + "x" + s[1];
                assertTrue(where + " scale " + fit.scale, fit.scale >= 0.95f);
                for (int i = 0; i < fit.x.length; i++) {
                    float r = l.controls.get(i).size * fit.scale / 2;
                    assertTrue(where, fit.x[i] >= r && fit.y[i] >= r && fit.x[i] <= s[0] - r && fit.y[i] <= s[1] - r);
                    for (int j = 0; j < i; j++) {
                        double gap = Math.hypot(fit.x[i] - fit.x[j], fit.y[i] - fit.y[j]) - r
                                - l.controls.get(j).size * fit.scale / 2;
                        assertTrue(where + " " + l.controls.get(i).key + "/" + l.controls.get(j).key + " " + gap, gap >= 1);
                    }
                }
            }
        }
    }
}
