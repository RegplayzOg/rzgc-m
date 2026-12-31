package com.limelight.files;

import java.util.List;

public enum FolderLook {
    PLAIN,
    PICTURES,
    VIDEOS;

    private static final int FEWEST = 3;
    private static final int MOST_PERCENT = 70;

    public static FolderLook of(List<FileItem> items) {
        int files = 0;
        int folders = 0;
        int pictures = 0;
        int videos = 0;
        for (FileItem item : items) {
            if (item.isFolder) {
                folders++;
            } else if (!Subtitles.isSubtitle(item.name)) {
                files++;
                pictures += item.kind() == FileKind.PICTURE ? 1 : 0;
                videos += item.kind() == FileKind.VIDEO ? 1 : 0;
            }
        }
        int seen = pictures + videos;
        if (seen < FEWEST || seen * 100 < files * MOST_PERCENT || folders > seen) {
            return PLAIN;
        }
        return videos >= pictures ? VIDEOS : PICTURES;
    }
}
