package com.limelight.ui.keys;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class GestureAndGeometryTest {
    private final Fakes.Scheduler scheduler = new Fakes.Scheduler();
    private final StringBuilder log = new StringBuilder();
    private final RepeatGesture gesture = new RepeatGesture(scheduler, new RepeatGesture.Target() {
        @Override
        public void begin() {
            log.append("begin;");
        }

        @Override
        public void end() {
            log.append("end;");
        }

        @Override
        public void tap() {
            log.append("tap;");
        }
    }, 8, 100);

    @Test
    public void quickPressIsOneTap() {
        gesture.down(0, 0);
        gesture.up();
        assertEquals("tap;", log.toString());
        assertEquals(0, scheduler.tasks.size());
    }

    @Test
    public void longPressRepeatsUntilLifted() {
        gesture.down(0, 0);
        scheduler.runNext();
        gesture.move(100, 0);
        gesture.up();
        assertEquals("begin;end;", log.toString());
    }

    @Test
    public void swipeOrCancelSendsNothing() {
        gesture.down(0, 0);
        gesture.move(20, 0);
        gesture.up();
        gesture.down(0, 0);
        gesture.cancel();
        assertEquals("", log.toString());
        assertEquals(0, scheduler.tasks.size());
    }

    @Test
    public void panelStaysAboveKeyboardAndReturns() {
        assertEquals(500f, PanelGeometry.panelY(500, 300, 1000, 0, 0, 0, 4), 0.01f);
        assertEquals(296f, PanelGeometry.panelY(500, 300, 1000, 0, 0, 400, 4), 0.01f);
        assertEquals(0f, PanelGeometry.panelY(500, 700, 1000, 0, 0, 400, 4), 0.01f);
        assertEquals(60f, PanelGeometry.panelY(0, 300, 1000, 60, 0, 0, 4), 0.01f);
    }

    @Test
    public void buttonStaysInsideSafeArea() {
        assertEquals(84f, PanelGeometry.within(0, 48, 1000, 80, 0, 4), 0.01f);
        assertEquals(868f, PanelGeometry.within(952, 48, 1000, 0, 80, 4), 0.01f);
    }
}
