package com.limelight.ui.pad;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class PadFitTest {
    private static final float[][] SCREENS = {{800, 360}, {640, 360}, {360, 800}, {360, 640}, {568, 320},
            {320, 568}, {915, 412}, {412, 915}, {1280, 800}, {740, 330}, {600, 300}};

    private static void check(PadLayout l, PadFit f, float w, float h) {
        String where = w + "x" + h + " scale " + f.scale;
        for (int i = 0; i < f.x.length; i++) {
            float r = l.controls.get(i).size * f.scale / 2;
            String name = where + " " + l.controls.get(i).title();
            assertTrue(name, f.x[i] >= r - 0.01f && f.x[i] <= w - r + 0.01f);
            assertTrue(name, f.y[i] >= r - 0.01f && f.y[i] <= h - r + 0.01f);
            for (int j = 0; j < i; j++) {
                float q = l.controls.get(j).size * f.scale / 2;
                double d = Math.hypot(f.x[i] - f.x[j], f.y[i] - f.y[j]);
                assertTrue(name + " over " + l.controls.get(j).title() + " " + (d - r - q), d >= r + q + 3.9);
            }
        }
    }

    @Test
    public void defaultFitsEveryScreen() {
        for (float[] s : SCREENS) {
            PadLayout l = PadLayout.defaults();
            PadFit f = new PadFit(l, s[0], s[1]);
            check(l, f, s[0], s[1]);
            assertTrue(s[0] + "x" + s[1] + " scale " + f.scale, f.scale >= 0.8f);
        }
    }

    @Test
    public void defaultKeepsFullSizeOnCommonPhones() {
        assertEquals(1, new PadFit(PadLayout.defaults(), 800, 360).scale, 0);
        assertEquals(1, new PadFit(PadLayout.defaults(), 640, 360).scale, 0);
        assertEquals(1, new PadFit(PadLayout.defaults(), 360, 800).scale, 0);
    }

    @Test
    public void defaultLeavesTheMiddleClear() {
        for (float w : new float[]{640, 800}) {
            PadLayout l = PadLayout.defaults();
            PadFit f = new PadFit(l, w, 360);
            for (int i = 0; i < f.x.length; i++) {
                float r = l.controls.get(i).size / 2;
                assertTrue(l.controls.get(i).title(), f.x[i] + r < w * 0.36f || f.x[i] - r > w * 0.64f);
            }
        }
    }

    @Test
    public void movedLayoutSurvivesTheRoundTripAndRotation() {
        PadLayout l = PadLayout.defaults();
        PadFit f = new PadFit(l, 800, 360);
        f.moveTo(1, 402, 181);
        f.moveTo(12, 600, 30);
        f.commit();
        PadLayout back = PadLayout.fromJson(l.toJson());
        PadFit same = new PadFit(back, 800, 360);
        for (int i = 0; i < f.x.length; i++) {
            assertEquals(f.x[i], same.x[i], 0.05f);
            assertEquals(f.y[i], same.y[i], 0.05f);
        }
        assertTrue(back.controls.get(12).right);
        assertFalse(back.controls.get(12).bottom);
        check(back, new PadFit(back, 360, 800), 360, 800);
        PadFit again = new PadFit(back, 800, 360);
        assertEquals(f.x[1], again.x[1], 0.05f);
    }

    @Test
    public void editsOnAScaledScreenStayWhereTheyWere() {
        PadLayout l = PadLayout.defaults();
        PadFit f = new PadFit(l, 320, 568);
        assertTrue(f.scale < 1);
        f.moveTo(1, 160, 200);
        f.commit();
        PadFit again = new PadFit(PadLayout.fromJson(l.toJson()), 320, 568);
        assertEquals(f.scale, again.scale, 0.001f);
        for (int i = 0; i < f.x.length; i++) {
            assertEquals(f.x[i], again.x[i], 0.05f);
            assertEquals(f.y[i], again.y[i], 0.05f);
        }
    }

    @Test
    public void draggingStaysOnScreenAndAligns() {
        PadLayout l = PadLayout.defaults();
        PadFit f = new PadFit(l, 800, 360);
        f.moveTo(1, 5000, -50);
        assertEquals(800 - 38, f.x[1], 0.01f);
        assertEquals(38, f.y[1], 0.01f);
        f.moveTo(1, 401, f.y[0] + 3);
        assertEquals(400, f.x[1], 0.01f);
        assertEquals(f.y[0], f.y[1], 0.01f);
    }

    @Test
    public void manyControlsStillFindRoom() {
        PadLayout l = PadLayout.defaults();
        PadFit f = new PadFit(l, 800, 360);
        f.commit();
        for (int i = 0; i < 10; i++) {
            l.controls.add(new PadControl("f" + (i + 1), null, false, 48, false, 400, false, 180));
            f = new PadFit(l, 800, 360);
            assertTrue(f.moveToFreeSpot(l.controls.size() - 1));
            f.commit();
        }
        check(l, new PadFit(l, 800, 360), 800, 360);
        check(l, new PadFit(l, 360, 800), 360, 800);
        check(l, new PadFit(l, 640, 360), 640, 360);
    }
}
