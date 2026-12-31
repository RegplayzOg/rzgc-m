package com.limelight.files;

import java.util.HashMap;
import java.util.Map;

public enum FileKind {
    FOLDER("Folder"),
    PICTURE("Picture", "jpg jpeg jpe jfif png gif webp bmp heic heif avif tif tiff ico svg psd raw cr2 nef arw dng"),
    VIDEO("Video", "mp4 m4v mkv webm mov avi wmv flv mpg mpeg ts m2ts 3gp ogv"),
    SOUND("Music", "mp3 m4a aac wav flac ogg oga opus wma mid midi aiff"),
    PDF("PDF", "pdf"),
    DOCUMENT("Document", "doc docx odt rtf epub pages"),
    SHEET("Spreadsheet", "xls xlsx ods csv numbers"),
    SLIDES("Slides", "ppt pptx odp key"),
    TEXT("Text", "txt log md ini cfg conf json jsonc xml yml yaml toml properties html htm css js jsx ts tsx java kt py lua luau rs go c h cpp hpp cs php rb sh bat cmd ps1 sql gradle env gitignore srt vtt reg inf nfo"),
    ARCHIVE("Archive", "zip rar 7z tar gz bz2 xz zst cab iso img jar mrpack"),
    PROGRAM("Program", "exe msi msix appx lnk url apk dll sys"),
    OTHER("File");

    private static final Map<String, FileKind> BY_EXTENSION = new HashMap<>();
    private static final String VIEWABLE = " jpg jpeg jpe jfif png gif webp bmp heic heif avif ";

    static {
        for (FileKind kind : values()) {
            for (String extension : kind.extensions) {
                if (!BY_EXTENSION.containsKey(extension)) {
                    BY_EXTENSION.put(extension, kind);
                }
            }
        }
    }

    public final String label;
    private final String[] extensions;

    FileKind(String label) {
        this.label = label;
        extensions = new String[0];
    }

    FileKind(String label, String extensions) {
        this.label = label;
        this.extensions = extensions.split(" ");
    }

    public static FileKind of(String name) {
        FileKind kind = BY_EXTENSION.get(RemotePath.extension(name));
        return kind == null ? OTHER : kind;
    }

    public static boolean isViewablePicture(String name) {
        String extension = RemotePath.extension(name);
        return !extension.isEmpty() && VIEWABLE.contains(" " + extension + " ");
    }

    public static boolean isReadable(String name) {
        FileKind kind = of(name);
        return kind == TEXT || kind == SHEET && RemotePath.extension(name).equals("csv");
    }

    public boolean hasPreview() {
        return this == PICTURE || this == VIDEO || this == PDF || this == SOUND;
    }

    public boolean mayHavePreview() {
        return hasPreview() || this == DOCUMENT || this == SHEET || this == SLIDES;
    }
}
