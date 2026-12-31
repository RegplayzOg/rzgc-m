package com.limelight.ui.files;

import com.limelight.files.FileItem;
import com.limelight.files.FileKind;
import com.limelight.files.FileOrder;
import com.limelight.files.FileProvider;
import com.limelight.files.PcMemory;
import com.limelight.files.RemoteFiles;
import com.limelight.files.RemotePath;
import com.limelight.ui.files.sheet.Sheet;
import com.limelight.ui.files.sheet.SheetAction;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

final class FileMenus {
    interface Host {
        void open(FileItem item);

        void go(String path);

        void hold(List<FileItem> items, boolean move);

        void trash(List<FileItem> items);

        void pinned();

        boolean isSearch();
    }

    private static final long READABLE = 4L << 20;

    private final FilesActivity activity;
    private final Desk desk;
    private final Thumbs thumbs;
    private final FileActions actions;
    private final PcMemory memory;
    private final Viewers viewers;
    private final Host host;
    private final Runnable refresh;

    FileMenus(FilesActivity activity, Desk desk, Thumbs thumbs, FileActions actions, PcMemory memory, Viewers viewers,
              Host host, Runnable refresh) {
        this.activity = activity;
        this.desk = desk;
        this.thumbs = thumbs;
        this.actions = actions;
        this.memory = memory;
        this.viewers = viewers;
        this.host = host;
        this.refresh = refresh;
    }

    void show(FileItem item) {
        List<FileItem> one = Collections.singletonList(item);
        boolean known = item.isFolder || Viewers.canShow(item);
        List<SheetAction> main = new ArrayList<>();
        if (item.isFolder) {
            main.add(new SheetAction(Glyph.FOLDER, "Open", () -> host.go(item.path())));
        } else if (known) {
            main.add(new SheetAction(Viewers.glyph(item), Viewers.verb(item), () -> host.open(item)));
        } else {
            main.addAll(waysOut(item));
        }
        Sheet sheet = actions.sheet().file(item, FileActions.about(activity, item), thumbs, !known);
        for (int i = 0; i < Math.min(main.size(), 2); i++) {
            sheet.button(main.get(i), i == 0);
        }
        List<SheetAction> tiles = new ArrayList<>(main.size() > 2 ? main.subList(2, main.size()) : Collections.emptyList());
        if (known) {
            tiles.add(actions.downloading(item));
        }
        if (!item.isFolder && FileProvider.canLend()) {
            tiles.add(actions.sharing(one));
            if (known) {
                tiles.add(actions.elsewhere(item));
            }
        }
        if (known && actions.canOpen()) {
            tiles.add(actions.onPc(item));
        }
        if (item.kind() == FileKind.OTHER && item.size > 0 && item.size <= READABLE) {
            tiles.add(new SheetAction(Glyph.BOOK, "Read as text", () -> viewers.read(item)));
        }
        if (item.isFolder) {
            tiles.add(pinning(item.path()));
        }
        change(tiles, one);
        if (host.isSearch()) {
            tiles.add(new SheetAction(Glyph.FOLDER, "Show in its folder", () -> host.go(item.folder)));
        }
        tiles.add(new SheetAction(Glyph.PATH, "Copy its PC path", () -> actions.copyPath(item)));
        tiles.add(new SheetAction(Glyph.INFO, "Details", () -> actions.details(item)));
        sheet.tiles(tiles).show();
    }

    private List<SheetAction> waysOut(FileItem item) {
        List<SheetAction> out = actions.waysOut(item);
        String first = item.kind() == FileKind.PROGRAM ? "Open on the PC"
                : item.kind() == FileKind.ARCHIVE || item.kind() == FileKind.OTHER ? "Download" : "Open in another app";
        for (int i = 0; i < out.size(); i++) {
            if (out.get(i).label.equals(first)) {
                out.add(0, out.remove(i));
                break;
            }
        }
        return out;
    }

    SheetAction pinning(String path) {
        boolean pinned = memory.isPinned(path);
        return new SheetAction(Glyph.PIN, pinned ? "Unpin" : "Pin to start", () -> {
            memory.pin(path, !pinned);
            actions.toast(pinned ? "Not pinned any more" : "Pinned. You find it on the first page");
            host.pinned();
        });
    }

    private void change(List<SheetAction> tiles, List<FileItem> items) {
        if (!actions.canWrite()) {
            return;
        }
        tiles.add(new SheetAction(Glyph.COPY, "Copy", () -> host.hold(items, false)));
        tiles.add(new SheetAction(Glyph.MOVE, "Move", () -> host.hold(items, true)));
        if (items.size() == 1) {
            FileItem only = items.get(0);
            tiles.add(new SheetAction(Glyph.PEN, "Rename", () -> askName("Rename", only.name, only.isFolder, "Rename",
                    (remote, name) -> remote.rename(only.path(), name))));
        }
        tiles.add(new SheetAction(Glyph.TRASH, "Delete", () -> host.trash(items)));
    }

    void showChosen(List<FileItem> items) {
        if (items.size() == 1) {
            show(items.get(0));
            return;
        }
        boolean folders = false;
        for (FileItem item : items) {
            folders |= item.isFolder;
        }
        List<SheetAction> tiles = new ArrayList<>();
        tiles.add(new SheetAction(Glyph.DOWNLOAD, "Download", () -> actions.download(items)));
        if (!folders && FileProvider.canLend()) {
            tiles.add(actions.sharing(items));
        }
        change(tiles, items);
        actions.sheet().title(items.size() + " selected").tiles(tiles).show();
    }

    interface Naming {
        void use(RemoteFiles remote, String name) throws IOException;
    }

    private void askName(String heading, String old, boolean folder, String button, Naming naming) {
        String extension = folder ? "" : RemotePath.extension(old);
        int selected = extension.isEmpty() ? old.length() : old.length() - extension.length() - 1;
        actions.sheet().title(heading).field("Name", old, selected, false, button, name -> {
            String problem = RemotePath.nameProblem(name);
            if (problem != null) {
                return problem;
            }
            if (!name.equals(old)) {
                desk.ask(remote -> {
                    naming.use(remote, name);
                    return true;
                }, done -> refresh.run(), e -> {
                    actions.complain(e);
                    refresh.run();
                });
            }
            return null;
        }).show();
    }

    void showAdd(String folder, Runnable pick) {
        actions.sheet().title("Add to " + RemotePath.name(folder))
                .row(Glyph.UPLOAD, "Send files from this phone", "Pictures, videos or anything else", false, pick)
                .row(Glyph.NEW_FOLDER, "New folder", null, false, () -> askName("New folder", "", true, "Create",
                        (remote, name) -> remote.makeFolder(folder, name))).show();
    }

    interface Ordered {
        void use(FileOrder order);
    }

    void showOrders(FileOrder now, Ordered ordered) {
        FileOrder[] orders = FileOrder.values();
        String[] labels = new String[orders.length];
        for (int i = 0; i < labels.length; i++) {
            labels[i] = orders[i].label;
        }
        actions.sheet().title("Sort by").choices(labels, now.ordinal(), index -> ordered.use(orders[index])).show();
    }

    void showRecent(FileItem item) {
        actions.sheet().file(item, item.folder, thumbs, false)
                .button(new SheetAction(Viewers.glyph(item), Viewers.verb(item), () -> viewers.openAlone(item)), true)
                .row(new SheetAction(Glyph.FOLDER, "Show in its folder", () -> host.go(item.folder)))
                .row(new SheetAction(Glyph.CLOSE, "Remove from Recent", () -> {
                    memory.forget(item.path());
                    host.pinned();
                })).show();
    }

    void showPlace(String path) {
        actions.sheet().title(RemotePath.name(path)).row(new SheetAction(Glyph.FOLDER, "Open", () -> host.go(path)))
                .row(pinning(path)).show();
    }
}
