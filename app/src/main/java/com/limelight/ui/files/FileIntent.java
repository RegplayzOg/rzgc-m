package com.limelight.ui.files;

import android.content.Intent;

import com.limelight.files.FileItem;
import com.limelight.files.RemotePath;

public final class FileIntent {
    private static final String PATH = "file_path";
    private static final String SIZE = "file_size";
    private static final String MODIFIED = "file_modified";
    private static final String WRITE = "may_write";
    private static final String OPEN = "may_open";

    private FileIntent() {
    }

    public static Intent put(Intent intent, FileItem item, FileActions actions) {
        return intent.putExtra(PATH, item.path()).putExtra(SIZE, item.size).putExtra(MODIFIED, item.modified)
                .putExtra(WRITE, actions.canWrite()).putExtra(OPEN, actions.canOpen());
    }

    public static FileItem item(Intent intent) {
        String path = intent.getStringExtra(PATH);
        String folder = path == null ? null : RemotePath.parent(path);
        return folder == null ? null : new FileItem(folder, RemotePath.name(path), false, intent.getLongExtra(SIZE, 0),
                intent.getLongExtra(MODIFIED, 0), false, false, false);
    }

    public static void rights(Intent intent, FileActions actions) {
        actions.setRights(intent.getBooleanExtra(WRITE, false), intent.getBooleanExtra(OPEN, false));
    }
}
