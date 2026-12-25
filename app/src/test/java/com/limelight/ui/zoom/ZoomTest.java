package com.limelight.ui.zoom;

import org.junit.Before;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class ZoomTest {
    private static final float EPS = 0.01f;

    private ZoomState state;
    private TwoFingerGesture gesture;

    @Before
    public void setUp() {
        state = new ZoomState();
        state.setSizes(2000, 1000, 1600, 1000);
        gesture = new TwoFingerGesture(40, 30);
    }

    @Test
    public void startsCentred() {
        assertEquals(1f, state.scale(), 0);
        assertEquals(200, state.x(), EPS);
        assertEquals(0, state.y(), EPS);
        assertFalse(state.isZoomed());
    }

    @Test
    public void keepsThePointUnderTheFingers() {
        float localX = state.toLocalX(1200);
        float localY = state.toLocalY(400);
        state.transform(1200, 400, 2, 0, 0);
        assertEquals(2, state.scale(), EPS);
        assertEquals(localX, state.toLocalX(1200), EPS);
        assertEquals(localY, state.toLocalY(400), EPS);
    }

    @Test
    public void neverShowsPastTheEdges() {
        state.transform(1000, 500, 2, 0, 0);
        state.transform(1000, 500, 1, 9000, 9000);
        assertEquals(0, state.x(), EPS);
        assertEquals(0, state.y(), EPS);
        state.transform(1000, 500, 1, -9000, -9000);
        assertEquals(2000 - 3200, state.x(), EPS);
        assertEquals(1000 - 2000, state.y(), EPS);
    }

    @Test
    public void limitsTheScale() {
        state.transform(1000, 500, 100, 0, 0);
        assertEquals(ZoomState.MAX_SCALE, state.scale(), 0);
        state.transform(1000, 500, 0.0001f, 0, 0);
        assertEquals(1f, state.scale(), 0);
        assertEquals(200, state.x(), EPS);
    }

    @Test
    public void settlesBackToNormalWhenAlmostUnzoomed() {
        state.transform(1000, 500, 1.04f, 0, 0);
        state.settle();
        assertFalse(state.isZoomed());
        assertEquals(200, state.x(), EPS);
    }

    @Test
    public void keyboardOnlyMovesTheViewWhenItHidesTheSpot() {
        state.transform(1000, 200, 2, 0, 0);
        float y = state.y();
        state.setCovered(500, state.toLocalY(300), 40);
        assertEquals(y, state.y(), EPS);
        state.setCovered(0, -1, 40);

        float low = state.toLocalY(900);
        state.setCovered(500, low, 40);
        assertEquals(460, state.y() + low * state.scale(), EPS);
        state.setCovered(0, -1, 40);
        assertEquals(y, state.y(), EPS);
    }

    @Test
    public void keyboardLiftsTheUnzoomedPicture() {
        state.setCovered(400, 950, 40);
        assertEquals(560 - 950, state.y(), EPS);
        assertEquals(1f, state.scale(), 0);
        state.setCovered(0, -1, 40);
        assertEquals(0, state.y(), EPS);
    }

    @Test
    public void panningWhileTypingIsKept() {
        state.transform(1000, 500, 2, 0, 0);
        state.setCovered(500, state.toLocalY(900), 40);
        state.transform(1000, 200, 1, 0, 50);
        float y = state.y();
        state.setCovered(520, state.toLocalY(100), 40);
        assertEquals(y, state.y(), EPS);
        state.setCovered(0, -1, 40);
        assertEquals(y, state.y(), EPS);
    }

    @Test
    public void rotationKeepsTheCentre() {
        state.transform(1400, 700, 3, 0, 0);
        float centreX = state.toLocalX(1000) / 1600;
        state.setSizes(1000, 2000, 1000, 625);
        assertEquals(centreX, state.toLocalX(500) / 1000, EPS);
        assertEquals(3, state.scale(), EPS);
    }

    @Test
    public void cursorStaysInTheVisiblePart() {
        state.transform(1000, 500, 4, 0, 0);
        assertEquals(state.toLocalX(2000), state.clampVisibleX(99999), EPS);
        assertEquals(state.toLocalX(0), state.clampVisibleX(-5), EPS);
        state.setCovered(400, -1, 0);
        assertEquals(state.toLocalY(600), state.clampVisibleY(99999), EPS);
    }

    @Test
    public void spreadingIsAPinch() {
        gesture.begin(900, 500, 1100, 500);
        assertEquals(TwoFingerGesture.Kind.UNDECIDED, gesture.move(890, 500, 1110, 500, false));
        assertEquals(TwoFingerGesture.Kind.VIEW, gesture.move(870, 500, 1130, 500, false));
        assertEquals(1f, gesture.ratio(), 0);
        gesture.move(740, 500, 1260, 500, false);
        assertEquals(2f, gesture.ratio(), EPS);
        assertEquals(1000, gesture.focusX(), EPS);
    }

    @Test
    public void movingTogetherScrollsOrPans() {
        gesture.begin(900, 500, 1100, 500);
        assertEquals(TwoFingerGesture.Kind.SCROLL, gesture.move(900, 540, 1100, 540, false));
        assertEquals(TwoFingerGesture.Kind.SCROLL, gesture.move(700, 540, 1300, 540, false));

        gesture.begin(900, 500, 1100, 500);
        assertEquals(TwoFingerGesture.Kind.VIEW, gesture.move(900, 540, 1100, 540, true));
        gesture.move(920, 560, 1120, 560, true);
        assertEquals(20, gesture.dx(), EPS);
        assertEquals(20, gesture.dy(), EPS);
        assertEquals(1f, gesture.ratio(), EPS);
    }

    @Test
    public void aTwoFingerTapStaysUndecided() {
        gesture.begin(900, 500, 1100, 500);
        assertEquals(TwoFingerGesture.Kind.UNDECIDED, gesture.move(905, 503, 1096, 505, true));
        gesture.clear();
        assertTrue(gesture.move(700, 500, 1300, 500, true) == TwoFingerGesture.Kind.NONE);
    }
}
