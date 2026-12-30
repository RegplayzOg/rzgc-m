package com.limelight.files;

import android.net.Uri;

public final class Transfer {
    public enum Kind {
        DOWNLOAD,
        FOLDER,
        UPLOAD
    }

    public enum State {
        WAITING,
        RUNNING,
        DONE,
        FAILED,
        CANCELLED
    }

    public final PcLink pc;
    public final Kind kind;
    public final String name;
    public final String remote;
    public final String phoneFolder;
    public final Uri source;
    public final long modified;
    volatile long size;
    volatile long moved;
    volatile State state = State.WAITING;
    volatile String problem;
    volatile Uri result;

    private Transfer(PcLink pc, Kind kind, String name, String remote, String phoneFolder, Uri source, long size,
                     long modified) {
        this.pc = pc;
        this.kind = kind;
        this.name = name;
        this.remote = remote;
        this.phoneFolder = phoneFolder;
        this.source = source;
        this.size = size;
        this.modified = modified;
    }

    public static Transfer download(PcLink pc, FileItem item, String phoneFolder) {
        return new Transfer(pc, item.isFolder ? Kind.FOLDER : Kind.DOWNLOAD, item.name, item.path(), phoneFolder, null,
                item.isFolder ? 0 : item.size, item.modified);
    }

    public static Transfer upload(PcLink pc, Uri source, String name, long size, long modified, String folder) {
        return new Transfer(pc, Kind.UPLOAD, name, folder, null, source, size, modified);
    }

    Transfer again() {
        return new Transfer(pc, kind, name, remote, phoneFolder, source, size, modified);
    }

    public long getSize() {
        return Math.max(size, 0);
    }

    public long getMoved() {
        return moved;
    }

    public State getState() {
        return state;
    }

    public String getProblem() {
        return problem;
    }

    public Uri getResult() {
        return result;
    }

    public boolean isOver() {
        return state == State.DONE || state == State.FAILED || state == State.CANCELLED;
    }
}
