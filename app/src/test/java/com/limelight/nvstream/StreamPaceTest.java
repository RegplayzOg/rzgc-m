package com.limelight.nvstream;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;

public class StreamPaceTest {
    private final List<Boolean> sent = new CopyOnWriteArrayList<>();

    private static void until(BooleanSupplier done) throws InterruptedException {
        for (int i = 0; i < 400 && !done.getAsBoolean(); i++) {
            Thread.sleep(5);
        }
        assertTrue(done.getAsBoolean());
    }

    @Test
    public void tellsThePcOncePerChange() throws Exception {
        StreamPace pace = new StreamPace(on -> sent.add(on), null, 5);
        pace.setBackground(false);
        Thread.sleep(40);
        assertEquals("[]", sent.toString());
        pace.setBackground(true);
        until(() -> sent.size() == 1);
        pace.setBackground(true);
        Thread.sleep(40);
        pace.setBackground(false);
        until(() -> sent.size() == 2);
        Thread.sleep(40);
        assertEquals("[true, false]", sent.toString());
    }

    @Test
    public void keepsTryingToSpeedUpAgain() throws Exception {
        AtomicInteger failures = new AtomicInteger(3);
        StreamPace pace = new StreamPace(on -> {
            sent.add(on);
            if (!on && failures.getAndDecrement() > 0) {
                throw new IOException("gone");
            }
            return true;
        }, null, 5);
        pace.setBackground(true);
        until(() -> sent.size() == 1);
        pace.setBackground(false);
        until(() -> sent.size() == 5);
        Thread.sleep(40);
        assertEquals("[true, false, false, false, false]", sent.toString());
    }

    @Test
    public void aFailedSlowDownIsUndone() throws Exception {
        CountDownLatch inside = new CountDownLatch(1);
        CountDownLatch go = new CountDownLatch(1);
        StreamPace pace = new StreamPace(on -> {
            sent.add(on);
            if (on) {
                inside.countDown();
                try {
                    go.await(2, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    throw new IOException(e);
                }
                throw new IOException("reply lost");
            }
            return true;
        }, null, 5);
        pace.setBackground(true);
        assertTrue(inside.await(2, TimeUnit.SECONDS));
        pace.setBackground(false);
        go.countDown();
        until(() -> sent.size() == 2);
        assertEquals("[true, false]", sent.toString());
    }

    @Test
    public void stopsAskingAPcThatDoesNotKnowIt() throws Exception {
        AtomicInteger told = new AtomicInteger();
        StreamPace pace = new StreamPace(on -> {
            sent.add(on);
            return false;
        }, told::incrementAndGet, 5);
        pace.setBackground(true);
        until(() -> told.get() == 1);
        pace.setBackground(false);
        pace.setBackground(true);
        Thread.sleep(40);
        assertTrue(pace.isUnsupported());
        assertEquals(1, sent.size());
        assertEquals(1, told.get());
    }

    @Test
    public void closingEndsTheRetries() throws Exception {
        StreamPace pace = new StreamPace(on -> {
            sent.add(on);
            throw new IOException("gone");
        }, null, 5);
        pace.setBackground(true);
        until(() -> sent.size() > 2);
        pace.close();
        Thread.sleep(30);
        int now = sent.size();
        Thread.sleep(60);
        assertEquals(now, sent.size());
    }

    @Test
    public void heldInputIsHandedOverOnce() {
        HeldInput held = new HeldInput();
        held.key((short) 0x41, true);
        held.key((short) 0x42, true);
        held.key((short) 0x41, true);
        held.key((short) 0x42, false);
        held.button((byte) 1, true);
        assertEquals(1, held.takeKeys().length);
        assertEquals(0, held.takeKeys().length);
        assertEquals(1, held.takeButtons().length);
        assertEquals(0, held.takeButtons().length);
    }
}
