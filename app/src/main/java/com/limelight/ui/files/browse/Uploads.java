package com.limelight.ui.files.browse;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.provider.OpenableColumns;

import com.limelight.LimeLog;
import com.limelight.files.PcLink;
import com.limelight.files.RemotePath;
import com.limelight.files.Transfer;
import com.limelight.files.Transfers;
import com.limelight.ui.files.Desk;
import com.limelight.ui.files.FileActions;

import java.util.ArrayList;
import java.util.List;

public final class Uploads {
    public static final int PICK_FILES = 1;

    private final Activity activity;
    private final PcLink pc;
    private final Desk desk;
    private final FileActions actions;

    public Uploads(Activity activity, PcLink pc, Desk desk, FileActions actions) {
        this.activity = activity;
        this.pc = pc;
        this.desk = desk;
        this.actions = actions;
    }

    public void pick() {
        actions.leaveStream("Your phone's file picker opens over the stream and closes it. The files still go to this folder on the PC.",
                "Choose files", () -> {
                    Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
                            .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
                    try {
                        activity.startActivityForResult(pick, PICK_FILES);
                    } catch (ActivityNotFoundException e) {
                        actions.toast("This phone has no file picker");
                    }
                });
    }

    public void onPicked(Intent data, String folder) {
        List<Uri> uris = new ArrayList<>();
        if (data.getClipData() != null) {
            for (int i = 0; i < data.getClipData().getItemCount(); i++) {
                uris.add(data.getClipData().getItemAt(i).getUri());
            }
        } else if (data.getData() != null) {
            uris.add(data.getData());
        }
        if (folder == null || uris.isEmpty()) {
            return;
        }
        desk.ask(remote -> {
            List<Transfer> wanted = new ArrayList<>();
            for (Uri uri : uris) {
                wanted.add(describe(uri, folder));
            }
            return wanted;
        }, wanted -> {
            Transfers.get(activity).add(wanted);
            actions.askToNotify();
        }, actions::complain);
    }

    private Transfer describe(Uri uri, String folder) {
        try {
            activity.getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } catch (SecurityException e) {
            LimeLog.info("The phone file can only be read for now");
        }
        String name = null;
        long size = -1;
        long modified = 0;
        try (Cursor cursor = activity.getContentResolver().query(uri, null, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                int at = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                name = at < 0 ? null : cursor.getString(at);
                at = cursor.getColumnIndex(OpenableColumns.SIZE);
                size = at < 0 || cursor.isNull(at) ? -1 : cursor.getLong(at);
                at = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED);
                modified = at < 0 || cursor.isNull(at) ? 0 : cursor.getLong(at);
            }
        } catch (RuntimeException e) {
            LimeLog.warning("The phone file has no details: " + e.getClass().getSimpleName());
        }
        return Transfer.upload(pc, uri, RemotePath.cleanName(name), size, modified, folder);
    }
}
