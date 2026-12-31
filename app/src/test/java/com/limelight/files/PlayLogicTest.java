package com.limelight.files;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class PlayLogicTest {
    private static FileItem file(String name) {
        return new FileItem("D:\\Videos", name, false, 10, 20, false, false, false);
    }

    private static FileItem folder(String name) {
        return new FileItem("D:\\Videos", name, true, 0, 20, false, false, false);
    }

    private static List<FileItem> files(String... names) {
        List<FileItem> out = new ArrayList<>();
        for (String name : names) {
            out.add(name.endsWith("/") ? folder(name.substring(0, name.length() - 1)) : file(name));
        }
        return out;
    }

    static final class MapNotes implements Notes {
        final Map<String, String> values = new HashMap<>();

        @Override
        public String read(String key) {
            return values.get(key);
        }

        @Override
        public void write(String key, String value) {
            if (value == null) {
                values.remove(key);
            } else {
                values.put(key, value);
            }
        }

        @Override
        public List<String> keys() {
            return new ArrayList<>(values.keySet());
        }
    }

    private static List<String> found(String video, String... names) {
        List<String> out = new ArrayList<>();
        for (Subtitles.Found one : Subtitles.match(video, files(names))) {
            out.add(one.item.name + "|" + one.label + "|" + one.language);
        }
        return out;
    }

    @Test
    public void subtitlesWithTheSameName() {
        assertEquals(Arrays.asList("Holiday.srt|Subtitles|null", "Holiday.en.srt|English|en", "holiday.German.forced.ass|German forced|de"),
                found("Holiday.mp4", "Holiday.en.srt", "holiday.German.forced.ass", "Holiday.srt", "Holiday 2.srt.bak", "Other.srt", "Holiday.txt"));
        assertEquals(Collections.emptyList(), found("Holiday.mp4", "Holidays.srt", "Holi.srt", "Holiday.srt/"));
        assertEquals(Collections.singletonList("Show.S01E02.vtt|Subtitles|null"), found("Show.S01E02.mkv", "Show.S01E02.vtt", "Show.S01E03.vtt"));
        assertTrue(Subtitles.isSubtitle("a.SSA"));
        assertFalse(Subtitles.isSubtitle("srt"));
    }

    @Test
    public void remembersWhereAVideoStopped() {
        MapNotes notes = new MapNotes();
        PcMemory memory = new PcMemory(notes, "pc");
        memory.stopped("D:\\a.mp4", 60_000, 600_000);
        assertEquals(60_000, memory.spot("D:\\a.mp4").position);
        assertEquals(10, memory.spot("D:\\a.mp4").percent());
        assertEquals(Integer.valueOf(10), memory.percents().get("D:\\a.mp4"));
        assertNull(new PcMemory(notes, "other").spot("D:\\a.mp4"));
        memory.stopped("D:\\a.mp4", 598_000, 600_000);
        assertNull(memory.spot("D:\\a.mp4"));
        memory.stopped("D:\\a.mp4", 4000, 600_000);
        assertNull(memory.spot("D:\\a.mp4"));
        memory.stopped("D:\\short.mp4", 5000, 12_000);
        assertEquals(5000, memory.spot("D:\\short.mp4").position);
        for (int i = 0; i < PcMemory.MOST_SPOTS + 20; i++) {
            memory.stopped("D:\\" + i + ".mp4", 60_000, 600_000);
        }
        assertEquals(PcMemory.MOST_SPOTS, memory.percents().size());
        assertNull(memory.spot("D:\\short.mp4"));
    }

    @Test
    public void recentFilesAndPins() {
        PcMemory memory = new PcMemory(new MapNotes(), "pc");
        memory.opened(file("a.mp4"));
        memory.opened(file("b.pdf"));
        memory.opened(file("a.mp4"));
        List<FileItem> recent = memory.recent();
        assertEquals(2, recent.size());
        assertEquals("D:\\Videos\\a.mp4", recent.get(0).path());
        assertEquals(10, recent.get(0).size);
        for (int i = 0; i < 40; i++) {
            memory.opened(file(i + ".txt"));
        }
        assertEquals(PcMemory.MOST_RECENT, memory.recent().size());
        memory.forget("D:\\Videos\\39.txt");
        assertEquals("38.txt", memory.recent().get(0).name);
        memory.forgetRecent();
        assertTrue(memory.recent().isEmpty());
        memory.pin("D:\\Videos", true);
        memory.pin("E:\\", true);
        memory.pin("D:\\Videos", true);
        assertEquals(Arrays.asList("E:\\", "D:\\Videos"), memory.pins());
        memory.pin("E:\\", false);
        assertFalse(memory.isPinned("E:\\"));
        assertTrue(memory.isPinned("D:\\Videos"));
    }

    @Test
    public void damagedNotesAreEmpty() {
        MapNotes notes = new MapNotes();
        notes.write("recent|pc", "{oops");
        assertTrue(new PcMemory(notes, "pc").recent().isEmpty());
    }

    @Test
    public void chipsOnlyForMixedFolders() {
        List<FileItem> mixed = files("sub/", "a.mp4", "a.srt", "b.mkv", "c.jpg", "d.mp3", "e.pdf", "f.docx", "g.zip");
        assertEquals(Arrays.asList(FileGroup.VIDEOS, FileGroup.PICTURES, FileGroup.MUSIC, FileGroup.DOCUMENTS), FileGroup.choices(mixed));
        assertEquals(Integer.valueOf(2), FileGroup.count(mixed).get(FileGroup.VIDEOS));
        assertEquals(Integer.valueOf(2), FileGroup.count(mixed).get(FileGroup.DOCUMENTS));
        assertEquals(2, FileGroup.only(mixed, FileGroup.VIDEOS).size());
        assertEquals(mixed.size(), FileGroup.only(mixed, null).size());
        assertTrue(FileGroup.choices(files("a.mp4", "b.mp4", "c.mp4", "d.mp4")).isEmpty());
        assertTrue(FileGroup.choices(files("a.mp4", "b.jpg")).isEmpty());
        assertEquals(1, FileGroup.choices(files("a.mp4", "b.mp4", "c.zip", "d.zip")).size());
    }

    @Test
    public void folderLooks() {
        assertEquals(FolderLook.VIDEOS, FolderLook.of(files("a.mp4", "b.mp4", "c.mp4", "a.srt", "b.srt")));
        assertEquals(FolderLook.PICTURES, FolderLook.of(files("a.jpg", "b.png", "c.gif", "d.mp4", "x/")));
        assertEquals(FolderLook.PLAIN, FolderLook.of(files("a.jpg", "b.png")));
        assertEquals(FolderLook.PLAIN, FolderLook.of(files("a.jpg", "b.png", "c.jpg", "d.txt", "e.txt")));
        assertEquals(FolderLook.PLAIN, FolderLook.of(files("a.jpg", "b.png", "c.jpg", "1/", "2/", "3/", "4/")));
    }

    @Test
    public void textArrivesInWholeLines() {
        TextBytes bytes = new TextBytes();
        byte[] all = "eins\nzwei ü\ndrei €\nvier".getBytes(StandardCharsets.UTF_8);
        StringBuilder out = new StringBuilder();
        List<String> pieces = new ArrayList<>();
        for (int at = 0; at < all.length; at += 7) {
            byte[] part = Arrays.copyOfRange(all, at, Math.min(all.length, at + 7));
            pieces.add(bytes.next(part, part.length, at + 7 < all.length));
            out.append(pieces.get(pieces.size() - 1));
        }
        assertEquals("eins\nzwei ü\ndrei €\nvier", out.toString());
        assertEquals("eins\n", pieces.get(0));
    }

    @Test
    public void textPartsKeepEverything() {
        TextParts parts = new TextParts();
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < 3000; i++) {
            text.append("Line ").append(i).append(i % 100 == 0 ? " needle" : "").append(i == 2999 ? "" : "\r\n");
        }
        parts.add(text.toString());
        assertTrue(parts.count() > 5);
        StringBuilder back = new StringBuilder();
        for (int i = 0; i < parts.count(); i++) {
            back.append(i == 0 ? "" : "\n").append(parts.get(i));
            assertTrue(parts.get(i).length() <= 6000);
        }
        assertEquals(text.toString().replace("\r\n", "\n"), back.toString());
        assertEquals(30, parts.matches("NEEDLE", 1000).size());
        assertEquals(4, parts.matches("needle", 4).size());
        TextParts.Match last = parts.matches("needle", 1000).get(29);
        assertTrue(parts.get(last.part).startsWith("needle", last.start));
        assertTrue(parts.matches("", 5).isEmpty());
    }

    @Test
    public void oneVeryLongLineIsCut() {
        TextParts parts = new TextParts();
        char[] line = new char[20_000];
        Arrays.fill(line, 'x');
        parts.add(new String(line));
        int total = 0;
        for (int i = 0; i < parts.count(); i++) {
            total += parts.get(i).length();
        }
        assertEquals(20_000, total);
        assertEquals(4, parts.count());
    }

    @Test
    public void bytesOfASubtitleBecomeText() {
        assertArrayEquals("1\né".getBytes(StandardCharsets.UTF_8),
                TextBytes.decode(new byte[]{'1', '\n', (byte) 0xE9}, false).getBytes(StandardCharsets.UTF_8));
    }
}
