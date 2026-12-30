package com.limelight.files;

import java.util.HashMap;
import java.util.Map;

public enum FileKind {
    FOLDER("Folder", 0xFF4C8DEB),
    PICTURE("Picture", 0xFF2FA36B, "jpg jpeg jpe jfif png gif webp bmp heic heif avif tif tiff ico svg psd raw cr2 nef arw dng"),
    VIDEO("Video", 0xFFC2549B, "mp4 m4v mkv webm mov avi wmv flv mpg mpeg ts m2ts 3gp ogv"),
    SOUND("Sound", 0xFFD9822B, "mp3 m4a aac wav flac ogg oga opus wma mid midi aiff"),
    PDF("PDF", 0xFFD64545, "pdf"),
    DOCUMENT("Document", 0xFF3F7FEA, "doc docx odt rtf epub pages"),
    SHEET("Spreadsheet", 0xFF1E8E5A, "xls xlsx ods csv numbers"),
    SLIDES("Slides", 0xFFCF6A32, "ppt pptx odp key"),
    TEXT("Text", 0xFF7E8DBF, "txt log md ini cfg conf json jsonc xml yml yaml toml properties html htm css js jsx ts tsx java kt py lua luau rs go c h cpp hpp cs php rb sh bat cmd ps1 sql gradle env gitignore srt vtt reg inf nfo"),
    ARCHIVE("Archive", 0xFFB08A2E, "zip rar 7z tar gz bz2 xz zst cab iso img jar mrpack"),
    PROGRAM("Program", 0xFF6B5BD2, "exe msi msix appx lnk url apk dll sys"),
    OTHER("File", 0xFF53639A);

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
    public final int color;
    private final String[] extensions;

    FileKind(String label, int color) {
        this.label = label;
        this.color = color;
        extensions = new String[0];
    }

    FileKind(String label, int color, String extensions) {
        this.label = label;
        this.color = color;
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

    public boolean hasPreview() {
        return this == PICTURE || this == VIDEO || this == PDF;
    }
}
