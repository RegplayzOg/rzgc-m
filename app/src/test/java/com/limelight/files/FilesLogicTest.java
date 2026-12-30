package com.limelight.files;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.concurrent.atomic.AtomicInteger;

public class FilesLogicTest {
    private static FileItem item(String name, boolean folder, long size, long modified) {
        return new FileItem("C:\\x", name, folder, size, modified, false, false, false);
    }

    private static List<String> sorted(FileOrder order, FileItem... items) {
        List<FileItem> list = new ArrayList<>(Arrays.asList(items));
        Collections.shuffle(list, new Random(4));
        Collections.sort(list, order);
        List<String> names = new ArrayList<>();
        for (FileItem item : list) {
            names.add(item.name);
        }
        return names;
    }

    @Test
    public void namesSortLikeWindows() {
        assertEquals(Arrays.asList("Zoo", "a1.txt", "A2.txt", "a10.txt", "a010.txt", "b.txt"),
                sorted(FileOrder.NAME, item("a10.txt", false, 1, 1), item("a010.txt", false, 1, 1), item("A2.txt", false, 1, 1),
                        item("Zoo", true, 0, 1), item("b.txt", false, 1, 1), item("a1.txt", false, 1, 1)));
    }

    @Test
    public void otherOrdersKeepFoldersFirst() {
        FileItem folder = item("old", true, 0, 1);
        FileItem big = item("big.bin", false, 900, 5);
        FileItem recent = item("new.zip", false, 3, 9);
        FileItem same = item("also.bin", false, 3, 5);
        assertEquals(Arrays.asList("old", "new.zip", "also.bin", "big.bin"), sorted(FileOrder.NEWEST, folder, big, recent, same));
        assertEquals(Arrays.asList("old", "also.bin", "big.bin", "new.zip"), sorted(FileOrder.OLDEST, folder, big, recent, same));
        assertEquals(Arrays.asList("old", "big.bin", "also.bin", "new.zip"), sorted(FileOrder.LARGEST, folder, big, recent, same));
        assertEquals(Arrays.asList("old", "also.bin", "big.bin", "new.zip"), sorted(FileOrder.TYPE, folder, big, recent, same));
        assertEquals(FileOrder.NAME, FileOrder.read("nonsense"));
        assertEquals(FileOrder.LARGEST, FileOrder.read("LARGEST"));
    }

    @Test
    public void pathsWorkForDrivesAndShares() {
        assertEquals("C:\\Users", RemotePath.join("C:\\", "Users"));
        assertEquals("C:\\Users\\me", RemotePath.join("C:\\Users", "me"));
        assertEquals("C:\\Users", RemotePath.parent("C:\\Users\\me"));
        assertEquals("C:\\", RemotePath.parent("C:\\Users"));
        assertNull(RemotePath.parent("C:\\"));
        assertEquals("\\\\nas\\films\\old", RemotePath.parent("\\\\nas\\films\\old\\x"));
        assertEquals("\\\\nas\\films", RemotePath.parent("\\\\nas\\films\\old"));
        assertNull(RemotePath.parent("\\\\nas\\films"));
        List<RemotePath.Crumb> crumbs = RemotePath.crumbs("C:\\Users\\me");
        assertEquals(3, crumbs.size());
        assertEquals("C:", crumbs.get(0).name);
        assertEquals("C:\\", crumbs.get(0).path);
        assertEquals("me", crumbs.get(2).name);
        assertEquals("\\\\nas\\films", RemotePath.crumbs("\\\\nas\\films\\a").get(0).name);
    }

    @Test
    public void namesAreChecked() {
        assertNull(RemotePath.nameProblem("photo (1).jpg"));
        for (String bad : new String[]{"", "  ", "a/b", "a\\b", "what?", "a:b", "tab\there", "dot.", "space ", " front"}) {
            assertNotNull(bad, RemotePath.nameProblem(bad));
        }
        assertEquals("IMG_12_30.jpg", RemotePath.cleanName("IMG:12/30.jpg"));
        assertEquals("Phone file", RemotePath.cleanName(null));
        assertEquals("Phone file", RemotePath.cleanName("..."));
        String longName = RemotePath.cleanName(new String(new char[400]).replace('\0', 'x') + ".jpg");
        assertTrue(longName.length() <= 200 && longName.endsWith(".jpg"));
    }

    @Test
    public void kinds() {
        assertEquals(FileKind.PICTURE, FileKind.of("A.JPG"));
        assertEquals(FileKind.VIDEO, FileKind.of("clip.mp4"));
        assertEquals(FileKind.TEXT, FileKind.of("script.lua"));
        assertEquals(FileKind.OTHER, FileKind.of(".gitignore"));
        assertEquals(FileKind.OTHER, FileKind.of("noextension"));
        assertTrue(FileKind.isViewablePicture("a.webp"));
        assertFalse(FileKind.isViewablePicture("a.psd"));
        assertEquals(FileKind.FOLDER, item("a.jpg", true, 0, 0).kind());
    }

    @Test
    public void sizesReadWell() {
        assertEquals("0 B", Sizes.size(0));
        assertEquals("1023 B", Sizes.size(1023));
        assertEquals("1 KB", Sizes.size(1024));
        assertEquals("1.5 MB", Sizes.size(3 << 19));
        assertEquals("238 GB", Sizes.size(238L << 30));
        assertEquals("1 file", Sizes.count(1, "file"));
        assertEquals("2 min left", Sizes.timeLeft(100));
        assertEquals("1 h 5 min left", Sizes.timeLeft(3900));
    }

    @Test
    public void throttleHoldsTheSpeed() {
        Throttle throttle = new Throttle();
        long now = 10000;
        long start = now;
        for (int i = 0; i < 640; i++) {
            now += throttle.delay(64 << 10, 4 << 20, now);
        }
        assertEquals(10000 - 250, now - start, 20);
        assertEquals(0, throttle.delay(64 << 10, 0, now));
    }

    private static byte[] pattern(int size) {
        byte[] out = new byte[size];
        new Random(7).nextBytes(out);
        return out;
    }

    @Test
    public void blocksServeAnyRange() throws Exception {
        byte[] file = pattern(RemoteBlocks.BLOCK * 5 + 1234);
        AtomicInteger asked = new AtomicInteger();
        try (RemoteBlocks blocks = new RemoteBlocks((from, length) -> {
            asked.incrementAndGet();
            return Arrays.copyOfRange(file, (int) from, (int) from + length);
        }, file.length)) {
            Random random = new Random(3);
            for (int i = 0; i < 400; i++) {
                int from = random.nextInt(file.length);
                byte[] out = new byte[1 + random.nextInt(200000)];
                int got = blocks.read(from, out, out.length);
                assertEquals(Math.min(out.length, file.length - from), got);
                assertArrayEquals(Arrays.copyOfRange(file, from, from + got), Arrays.copyOf(out, got));
            }
            assertEquals(6, asked.get());
            assertEquals(0, blocks.read(file.length, new byte[10], 10));
            assertEquals(0, blocks.read(file.length + 5000, new byte[10], 10));
        }
    }

    @Test
    public void blocksTryAgainButNotForever() throws Exception {
        AtomicInteger asked = new AtomicInteger();
        try (RemoteBlocks blocks = new RemoteBlocks((from, length) -> {
            if (asked.incrementAndGet() < 3) {
                throw new IOException("gone");
            }
            return new byte[length];
        }, 100)) {
            assertEquals(100, blocks.read(0, new byte[100], 100));
        }
        AtomicInteger refused = new AtomicInteger();
        try (RemoteBlocks blocks = new RemoteBlocks((from, length) -> {
            refused.incrementAndGet();
            throw new RemoteFiles.Refused(409, RemoteFiles.CHANGED);
        }, 100)) {
            blocks.read(0, new byte[100], 100);
            fail();
        } catch (RemoteFiles.Refused e) {
            assertEquals(1, refused.get());
        }
    }

    @Test
    public void everyProblemHasWords() {
        for (String code : new String[]{"", "denied", "no_permission", "no_files", "disk_full", "in_use", "whatever"}) {
            assertFalse(Problems.title(code).isEmpty());
            assertFalse(Problems.text(code).isEmpty());
        }
        assertEquals("", Problems.code(new IOException("timeout")));
        assertFalse(Problems.isFinal(new IOException("timeout")));
        assertTrue(Problems.isFinal(new RemoteFiles.Refused(403, "denied")));
    }
}
