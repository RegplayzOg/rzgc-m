package com.limelight.utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import com.limelight.nvstream.http.NvApp;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

public class DesktopAppTest {
    private static NvApp app(String name, int id) {
        return new NvApp(name, id, true);
    }

    @Test
    public void picksTheRealDesktop() {
        assertEquals(3, DesktopApp.pick(Arrays.asList(app("Virtual Desktop", 1), app("Steam", 2), app("desktop", 3)), 0).getAppId());
        assertEquals(7, DesktopApp.pick(Arrays.asList(app("Steam", 2), app("Low Res Desktop", 7)), 0).getAppId());
        assertNull(DesktopApp.pick(Arrays.asList(app("Steam", 2)), 0));
        assertNull(DesktopApp.pick(Collections.emptyList(), 0));
    }

    @Test
    public void goesBackToWhatIsRunning() {
        NvApp running = DesktopApp.pick(Arrays.asList(app("Desktop", 1), app("Steam", 2)), 2);
        assertEquals("Steam", running.getAppName());
        assertEquals(9, DesktopApp.pick(Collections.emptyList(), 9).getAppId());
    }
}
