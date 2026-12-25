package com.limelight.ui.pad;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class StickLogicTest {
    private static int at(double degrees, float distance, int previous) {
        double a = Math.toRadians(degrees);
        return StickLogic.sector((float) (Math.cos(a) * distance), (float) (Math.sin(a) * distance), 100, previous);
    }

    @Test
    public void eightDirections() {
        int[] want = {StickLogic.D, StickLogic.S | StickLogic.D, StickLogic.S, StickLogic.S | StickLogic.A,
                StickLogic.A, StickLogic.W | StickLogic.A, StickLogic.W, StickLogic.W | StickLogic.D};
        for (int i = 0; i < 8; i++) {
            assertEquals(want[i], StickLogic.mask(at(i * 45, 80, StickLogic.NONE)));
        }
    }

    @Test
    public void deadZoneHasHysteresis() {
        assertEquals(StickLogic.NONE, at(270, 22, StickLogic.NONE));
        assertEquals(6, at(270, 30, StickLogic.NONE));
        assertEquals(6, at(270, 22, 6));
        assertEquals(StickLogic.NONE, at(270, 10, 6));
        assertEquals(0, StickLogic.mask(StickLogic.NONE));
    }

    @Test
    public void angleIsStickyNearTheBorder() {
        assertEquals(7, at(294, 80, StickLogic.NONE));
        assertEquals(6, at(294, 80, 6));
        assertEquals(6, at(291, 80, StickLogic.NONE));
        assertEquals(7, at(291, 80, 7));
        assertEquals(7, at(301, 80, 6));
    }

    @Test
    public void wrapsAroundEast() {
        assertEquals(0, at(359, 80, StickLogic.NONE));
        assertEquals(0, at(335, 80, 0));
        assertEquals(7, at(325, 80, 0));
        assertEquals(4, at(180, 80, 0));
    }

    @Test
    public void followsFarOutside() {
        assertEquals(6, at(270, 5000, StickLogic.NONE));
    }
}
