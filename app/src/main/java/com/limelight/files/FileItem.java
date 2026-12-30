package com.limelight.files;

public final class FileItem {
    public final String folder;
    public final String name;
    public final boolean isFolder;
    public final long size;
    public final long modified;
    public final boolean hidden;
    public final boolean link;
    public final boolean onlineOnly;

    public FileItem(String folder, String name, boolean isFolder, long size, long modified, boolean hidden,
                    boolean link, boolean onlineOnly) {
        this.folder = folder;
        this.name = name;
        this.isFolder = isFolder;
        this.size = size;
        this.modified = modified;
        this.hidden = hidden;
        this.link = link;
        this.onlineOnly = onlineOnly;
    }

    public String path() {
        return RemotePath.join(folder, name);
    }

    public FileKind kind() {
        return isFolder ? FileKind.FOLDER : FileKind.of(name);
    }
}
