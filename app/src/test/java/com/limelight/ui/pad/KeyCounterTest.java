package com.limelight.ui.pad;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class KeyCounterTest {
    private final List<String> log = new ArrayList<>();
    private final KeyCounter keys = new KeyCounter(16, new KeyCounter.Sink() {
        @Override
        public void onKeyChanged(int code, boolean down) {
            log.add(code + (down ? "+" : "-"));
        }
    });

    @Test
    public void upOnlyWhenLastHolderLetsGo() {
        keys.press(3);
        keys.press(3);
        keys.release(3);
        assertTrue(keys.isDown(3));
        assertEquals(Arrays.asList("3+"), log);
        keys.release(3);
        assertFalse(keys.isDown(3));
        assertEquals(Arrays.asList("3+", "3-"), log);
    }

    @Test
    public void extraReleasesAreHarmless() {
        keys.release(3);
        keys.press(3);
        keys.release(3);
        keys.release(3);
        keys.releaseAll();
        keys.press(3);
        assertEquals(Arrays.asList("3+", "3-", "3+"), log);
    }

    @Test
    public void releaseAllSendsOneUpEach() {
        keys.press(1);
        keys.press(2);
        keys.press(2);
        log.clear();
        keys.releaseAll();
        keys.releaseAll();
        assertEquals(Arrays.asList("1-", "2-"), log);
    }
}
