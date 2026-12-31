package com.limelight.ui.files;

import android.Manifest;
import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.preference.PreferenceManager;
import android.widget.Toast;

import com.limelight.LimeLog;
import com.limelight.files.FileItem;
import com.limelight.files.FileProvider;
import com.limelight.files.PcLink;
import com.limelight.files.PhoneStore;
import com.limelight.files.Problems;
import com.limelight.files.Sizes;
import com.limelight.files.Transfer;
import com.limelight.files.Transfers;
import com.limelight.preferences.PreferenceConfiguration;
import com.limelight.ui.files.sheet.Sheet;
import com.limelight.ui.files.sheet.SheetAction;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

public final class FileActions {
    public static final int ASK_PERMISSION = 2;

    private static final String ASKED = "asked_to_notify";

    private final Activity activity;
    private final PcLink pc;
    private final Desk desk;
    private final boolean overStream;
    private final Transfers transfers;
    private final SharedPreferences prefs;
    private boolean canWrite;
    private boolean canOpen;
    private boolean barsHidden;
    private boolean quiet;
    private List<FileItem> waiting;

    public FileActions(Activity activity, PcLink pc, Desk desk, boolean overStream) {
        this.activity = activity;
        this.pc = pc;
        this.desk = desk;
        this.overStream = overStream;
        transfers = Transfers.get(activity);
        prefs = activity.getSharedPreferences(Transfers.PREFS, Context.MODE_PRIVATE);
    }

    public void setRights(boolean write, boolean open) {
        canWrite = write;
        canOpen = open;
    }

    public void setBarsHidden(boolean hidden) {
        barsHidden = hidden;
    }

    void setQuiet(boolean on) {
        quiet = on;
    }

    public boolean canWrite() {
        return canWrite;
    }

    public boolean canOpen() {
        return canOpen;
    }

    public Sheet sheet() {
        return new Sheet(activity).hideBars(barsHidden);
    }

    public void toast(String words) {
        Toast.makeText(activity, words, Toast.LENGTH_SHORT).show();
    }

    public void complain(Exception problem) {
        complain(Problems.code(problem));
    }

    public void complain(String code) {
        sheet().title(Problems.title(code)).text(Problems.text(code)).buttons(null, "OK", () -> {
        }).show();
    }

    public static String about(Context context, FileItem item) {
        String date = ItemAdapter.date(context, item.modified);
        return item.isFolder ? "Folder" + (date.isEmpty() ? "" : "  ·  " + date)
                : item.kind().label + "  ·  " + Sizes.size(item.size) + (date.isEmpty() ? "" : "\n" + date);
    }

    public void details(FileItem item) {
        Sheet sheet = sheet().title(item.name).fact("Kind", item.kind().label);
        if (!item.isFolder) {
            sheet.fact("Size", Sizes.size(item.size) + (item.size < 1024 ? "" : String.format(Locale.US, " (%,d bytes)", item.size)));
        }
        if (item.modified > 0) {
            sheet.fact("Last changed", ItemAdapter.date(activity, item.modified));
        }
        sheet.fact("Where it is", item.folder);
        if (item.hidden || item.onlineOnly) {
            sheet.fact("Good to know", (item.hidden ? "Hidden on the PC. " : "")
                    + (item.onlineOnly ? "Only online, not stored on the PC yet." : ""));
        }
        sheet.buttons(null, "OK", () -> {
        }).show();
    }

    public void copyPath(FileItem item) {
        ((ClipboardManager) activity.getSystemService(Context.CLIPBOARD_SERVICE))
                .setPrimaryClip(ClipData.newPlainText("PC path", item.path()));
        toast("Path copied");
    }

    public SheetAction downloading(FileItem item) {
        return new SheetAction(Glyph.DOWNLOAD, "Download", () -> {
            if (download(Collections.singletonList(item)) && !quiet) {
                toast("Downloading");
            }
        });
    }

    public SheetAction sharing(List<FileItem> items) {
        return new SheetAction(Glyph.SHARE, "Share", () -> share(items));
    }

    public SheetAction elsewhere(FileItem item) {
        return new SheetAction(Glyph.OUT, "Open in another app", () -> openElsewhere(item));
    }

    public SheetAction onPc(FileItem item) {
        return new SheetAction(Glyph.PC, "Open on the PC", () -> openOnPc(item));
    }

    public List<SheetAction> waysOut(FileItem item) {
        List<SheetAction> out = new ArrayList<>();
        if (FileProvider.canLend()) {
            out.add(elsewhere(item));
        }
        if (canOpen) {
            out.add(onPc(item));
        }
        out.add(downloading(item));
        return out;
    }

    public void viewerMenu(FileItem item, Thumbs thumbs, List<SheetAction> extra) {
        List<SheetAction> tiles = new ArrayList<>(extra);
        tiles.add(downloading(item));
        if (FileProvider.canLend()) {
            tiles.add(sharing(Collections.singletonList(item)));
            tiles.add(elsewhere(item));
        }
        if (canOpen) {
            tiles.add(onPc(item));
        }
        tiles.add(new SheetAction(Glyph.INFO, "Details", () -> details(item)));
        sheet().file(item, about(activity, item), thumbs, false).tiles(tiles).show();
    }

    public void check(Desk.Then<Boolean> reached) {
        desk.ask(remote -> remote.places() != null, reached, problem -> reached.done(false));
    }

    public void openOnPc(FileItem item) {
        desk.ask(remote -> {
            remote.openOnPc(item.path());
            return true;
        }, done -> toast("Opened on the PC"), this::complain);
    }

    private boolean mayStore(List<FileItem> wanted) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q || Build.VERSION.SDK_INT < Build.VERSION_CODES.M
                || activity.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED) {
            return true;
        }
        waiting = wanted;
        activity.requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE}, ASK_PERMISSION);
        return false;
    }

    public void onPermission(int[] results) {
        List<FileItem> wanted = waiting;
        waiting = null;
        if (wanted == null) {
            return;
        }
        if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) {
            download(wanted);
        } else {
            toast("Allow storage first, so the file can be saved");
        }
    }

    public void askToNotify() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && activity.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                && !prefs.getBoolean(ASKED, false)) {
            prefs.edit().putBoolean(ASKED, true).apply();
            activity.requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, ASK_PERMISSION);
        }
    }

    public boolean download(List<FileItem> items) {
        if (!mayStore(items)) {
            return false;
        }
        List<Transfer> wanted = new ArrayList<>();
        for (FileItem item : items) {
            wanted.add(Transfer.download(pc, item, ""));
        }
        transfers.add(wanted);
        askToNotify();
        return true;
    }

    public void leaveStream(String why, String button, Runnable action) {
        if (!overStream || PreferenceConfiguration.backgroundMinutes(
                PreferenceManager.getDefaultSharedPreferences(activity)) != PreferenceConfiguration.BACKGROUND_OFF) {
            action.run();
            return;
        }
        sheet().title("This ends the stream").text(why).buttons("Cancel", button, action).show();
    }

    private void launch(Intent intent, String missing) {
        try {
            activity.startActivity(intent);
        } catch (ActivityNotFoundException | SecurityException e) {
            LimeLog.warning("No app took the file: " + e.getClass().getSimpleName());
            toast(missing);
        }
    }

    public void view(Uri uri, String name) {
        launch(new Intent(Intent.ACTION_VIEW).setDataAndType(uri, PhoneStore.mimeType(name))
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "No app on this phone opens that kind of file");
    }

    public void openElsewhere(FileItem item) {
        leaveStream("Opening " + item.name + " in another app closes the stream. You can also download it and open it later.",
                "Open", () -> view(FileProvider.pcFile(activity, pc, item), item.name));
    }

    public void share(List<FileItem> items) {
        leaveStream("Sharing to another app closes the stream.", "Share", () -> {
            ArrayList<Uri> uris = new ArrayList<>();
            String type = null;
            for (FileItem item : items) {
                String mime = PhoneStore.mimeType(item.name);
                type = type == null || type.equals(mime) ? mime : "*/*";
                uris.add(FileProvider.pcFile(activity, pc, item));
            }
            Intent send = new Intent(uris.size() == 1 ? Intent.ACTION_SEND : Intent.ACTION_SEND_MULTIPLE).setType(type)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            ClipData clip = ClipData.newRawUri(null, uris.get(0));
            for (int i = 1; i < uris.size(); i++) {
                clip.addItem(new ClipData.Item(uris.get(i)));
            }
            send.setClipData(clip);
            if (uris.size() == 1) {
                send.putExtra(Intent.EXTRA_STREAM, uris.get(0));
            } else {
                send.putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris);
            }
            launch(Intent.createChooser(send, null), "No app on this phone takes that");
        });
    }
}
