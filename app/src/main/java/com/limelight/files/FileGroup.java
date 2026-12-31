package com.limelight.files;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

public enum FileGroup {
    VIDEOS("Videos"),
    PICTURES("Pictures"),
    MUSIC("Music"),
    DOCUMENTS("Documents");

    private static final int FEWEST_FILES = 4;

    public final String label;

    FileGroup(String label) {
        this.label = label;
    }

    public static FileGroup of(FileItem item) {
        switch (item.kind()) {
            case VIDEO:
                return VIDEOS;
            case PICTURE:
                return PICTURES;
            case SOUND:
                return MUSIC;
            case PDF:
            case DOCUMENT:
            case SHEET:
            case SLIDES:
            case TEXT:
                return Subtitles.isSubtitle(item.name) ? null : DOCUMENTS;
            default:
                return null;
        }
    }

    public static Map<FileGroup, Integer> count(List<FileItem> items) {
        Map<FileGroup, Integer> out = new EnumMap<>(FileGroup.class);
        for (FileItem item : items) {
            FileGroup group = of(item);
            if (group != null) {
                Integer before = out.get(group);
                out.put(group, before == null ? 1 : before + 1);
            }
        }
        return out;
    }

    public static List<FileGroup> choices(List<FileItem> items) {
        int files = 0;
        for (FileItem item : items) {
            files += item.isFolder ? 0 : 1;
        }
        Map<FileGroup, Integer> counts = count(items);
        int known = 0;
        for (int count : counts.values()) {
            known += count;
        }
        boolean mixed = counts.size() > 1 || counts.size() == 1 && known < items.size();
        return files >= FEWEST_FILES && mixed ? new ArrayList<>(counts.keySet()) : new ArrayList<>();
    }

    public static List<FileItem> only(List<FileItem> items, FileGroup group) {
        List<FileItem> out = new ArrayList<>();
        for (FileItem item : items) {
            if (group == null || of(item) == group) {
                out.add(item);
            }
        }
        return out;
    }
}
