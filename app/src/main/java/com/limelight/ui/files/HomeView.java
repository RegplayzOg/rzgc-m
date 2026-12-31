package com.limelight.ui.files;

import android.content.Context;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.Space;
import android.widget.TextView;

import com.limelight.files.FileItem;
import com.limelight.files.PcMemory;
import com.limelight.files.RemoteFiles;
import com.limelight.files.RemotePath;
import com.limelight.files.Sizes;
import com.limelight.ui.keys.PanelStyle;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

final class HomeView extends ScrollView {
    interface Host {
        void go(String path);

        void open(FileItem item);

        void onRecent(FileItem item);

        void onPlace(String path);

        void clearRecent();
    }

    private static final int TILE_DP = 158;
    private static final int RECENT_DP = 148;
    private static final int MOST_RECENT = 12;

    private final LinearLayout page;
    private final Host host;
    private final PcMemory memory;
    private final Thumbs thumbs;
    private RemoteFiles.Places places;
    private int columns;

    HomeView(Context context, PcMemory memory, Thumbs thumbs, Host host) {
        super(context);
        this.memory = memory;
        this.thumbs = thumbs;
        this.host = host;
        page = Parts.column(context);
        int side = Parts.dp(this, 12);
        page.setPadding(side, Parts.dp(this, 4), side, Parts.dp(this, 24));
        addView(page);
    }

    void show(RemoteFiles.Places value) {
        places = value;
        columns = 0;
        fit(getWidth());
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        super.onSizeChanged(w, h, oldW, oldH);
        if (w != oldW) {
            post(() -> fit(w));
        }
    }

    private void fit(int width) {
        int wanted = Math.max(1, (width - Parts.dp(this, 24)) / Parts.dp(this, TILE_DP));
        if (places == null || width == 0 || wanted == columns) {
            return;
        }
        columns = wanted;
        page.removeAllViews();
        recent();
        List<View> tiles = new ArrayList<>();
        for (String path : memory.pins()) {
            tiles.add(pin(path));
        }
        section("Pinned", tiles, columns);
        tiles.clear();
        for (RemoteFiles.Place place : places.places) {
            tiles.add(tile(place));
        }
        section("Folders", tiles, columns);
        tiles.clear();
        for (RemoteFiles.Drive drive : places.drives) {
            tiles.add(drive(drive));
        }
        section("Drives", tiles, Math.max(1, columns / 2));
    }

    private void recent() {
        List<FileItem> items = memory.recent();
        if (items.isEmpty()) {
            return;
        }
        LinearLayout top = Parts.row(getContext());
        top.addView(Parts.heading(getContext(), "Recent"), Parts.rest());
        TextView clear = Parts.text(getContext(), 13, PanelStyle.TEXT_DIM);
        clear.setText("Clear");
        clear.setGravity(Gravity.CENTER);
        clear.setPadding(Parts.dp(this, 12), 0, Parts.dp(this, 12), 0);
        clear.setBackground(Parts.press(getContext(), 0, 12));
        clear.setFocusable(true);
        clear.setContentDescription("Clear the recent files");
        clear.setOnClickListener(v -> host.clearRecent());
        top.addView(clear, new LinearLayout.LayoutParams(Parts.WRAP, Parts.dp(this, 40)));
        page.addView(top, Parts.spaced(getContext(), Parts.FILL, Parts.WRAP, 4, 4));
        HorizontalScrollView scroll = new HorizontalScrollView(getContext());
        scroll.setHorizontalScrollBarEnabled(false);
        scroll.setClipToPadding(false);
        LinearLayout row = Parts.row(getContext());
        row.setGravity(Gravity.TOP);
        Map<String, Integer> percents = memory.percents();
        for (int i = 0; i < Math.min(MOST_RECENT, items.size()); i++) {
            row.addView(recent(items.get(i), percents.get(items.get(i).path())), new LinearLayout.LayoutParams(Parts.dp(this, RECENT_DP), Parts.WRAP));
        }
        scroll.addView(row);
        LinearLayout.LayoutParams wide = new LinearLayout.LayoutParams(Parts.FILL, Parts.WRAP);
        wide.leftMargin = -page.getPaddingLeft();
        wide.rightMargin = -page.getPaddingRight();
        scroll.setPadding(page.getPaddingLeft(), 0, page.getPaddingRight(), 0);
        page.addView(scroll, wide);
    }

    private View recent(FileItem item, Integer percent) {
        ItemView view = new ItemView(getContext(), ItemView.Look.VIDEOS);
        view.setPadding(Parts.dp(this, 4), Parts.dp(this, 4), Parts.dp(this, 4), Parts.dp(this, 8));
        view.fill(item, RemotePath.name(item.folder), percent == null ? 0 : percent, false, false);
        view.setBackground(Parts.press(getContext(), 0, 14));
        view.setFocusable(true);
        view.setOnClickListener(v -> host.open(item));
        view.setOnLongClickListener(v -> {
            host.onRecent(item);
            return true;
        });
        thumbs.show(view.picture, item, ItemView.GRID_THUMB);
        return view;
    }

    private View pin(String path) {
        LinearLayout card = card(path, RemotePath.name(path) + ", pinned");
        card.addView(glyph(Glyph.PIN));
        TextView name = Parts.line(getContext(), 14, PanelStyle.TEXT, TextUtils.TruncateAt.MIDDLE);
        name.setText(RemotePath.name(path));
        LinearLayout.LayoutParams rest = Parts.rest();
        rest.leftMargin = Parts.dp(this, 12);
        card.addView(name, rest);
        return card;
    }

    private void section(String title, List<View> tiles, int across) {
        if (tiles.isEmpty()) {
            return;
        }
        LinearLayout.LayoutParams top = Parts.spaced(getContext(), Parts.FILL, Parts.WRAP, 4, 16);
        top.bottomMargin = Parts.dp(this, 4);
        page.addView(Parts.heading(getContext(), title), top);
        for (int i = 0; i < tiles.size(); i += across) {
            LinearLayout row = Parts.row(getContext());
            for (int j = i; j < i + across; j++) {
                View tile = j < tiles.size() ? tiles.get(j) : new Space(getContext());
                LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, Parts.FILL, 1f);
                int gap = Parts.dp(this, 4);
                params.setMargins(gap, gap, gap, gap);
                row.addView(tile, params);
            }
            page.addView(row, new LinearLayout.LayoutParams(Parts.FILL, Parts.WRAP));
        }
    }

    private static String[] look(String kind) {
        switch (kind) {
            case "home":
                return new String[]{Glyph.HOME, "Home"};
            case "desktop":
                return new String[]{Glyph.PC, "Desktop"};
            case "downloads":
                return new String[]{Glyph.DOWNLOAD, "Downloads"};
            case "documents":
                return new String[]{Glyph.DOCUMENTS, "Documents"};
            case "pictures":
                return new String[]{Glyph.PICTURES, "Pictures"};
            case "videos":
                return new String[]{Glyph.VIDEOS, "Videos"};
            case "music":
                return new String[]{Glyph.MUSIC, "Music"};
            case "onedrive":
                return new String[]{Glyph.CLOUD, "OneDrive"};
            default:
                return new String[]{Glyph.FOLDER, null};
        }
    }

    private LinearLayout card(String path, String words) {
        LinearLayout card = Parts.row(getContext());
        card.setBackground(Parts.press(getContext(), PanelStyle.ROW, 14));
        card.setMinimumHeight(Parts.dp(this, 56));
        int side = Parts.dp(this, 14);
        card.setPadding(side, Parts.dp(this, 10), side, Parts.dp(this, 10));
        card.setFocusable(true);
        card.setContentDescription(words);
        card.setOnClickListener(v -> host.go(path));
        card.setOnLongClickListener(v -> {
            host.onPlace(path);
            return true;
        });
        return card;
    }

    private ImageView glyph(String shape) {
        ImageView icon = new ImageView(getContext());
        icon.setImageDrawable(new Glyph(getContext(), shape, 24, PanelStyle.TEXT));
        return icon;
    }

    private View tile(RemoteFiles.Place place) {
        String[] look = look(place.kind);
        String title = look[1] == null ? RemotePath.name(place.path) : look[1];
        LinearLayout card = card(place.path, title);
        card.addView(glyph(look[0]));
        TextView name = Parts.line(getContext(), 14, PanelStyle.TEXT, TextUtils.TruncateAt.END);
        name.setText(title);
        LinearLayout.LayoutParams rest = Parts.rest();
        rest.leftMargin = Parts.dp(this, 12);
        card.addView(name, rest);
        return card;
    }

    private View drive(RemoteFiles.Drive drive) {
        String space = drive.total <= 0 ? "Empty" : Sizes.size(drive.free) + " free of " + Sizes.size(drive.total);
        LinearLayout card = card(drive.path, drive.title() + ", " + space);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.addView(glyph(Glyph.DRIVE));
        LinearLayout words = Parts.column(getContext());
        TextView name = Parts.line(getContext(), 14, PanelStyle.TEXT, TextUtils.TruncateAt.END);
        name.setText(drive.title());
        words.addView(name);
        if (drive.total > 0) {
            int used = (int) (1000 - drive.free * 1000 / drive.total);
            ProgressBar bar = Strip.bar(getContext(), used > 900 ? PanelStyle.WARN : PanelStyle.LIGHT);
            bar.setMax(1000);
            bar.setProgress(used);
            words.addView(bar, Parts.spaced(getContext(), Parts.FILL, Parts.dp(this, 5), 0, 7));
        }
        TextView detail = Parts.line(getContext(), 12, PanelStyle.TEXT_DIM, TextUtils.TruncateAt.END);
        detail.setText(space);
        words.addView(detail, Parts.spaced(getContext(), Parts.FILL, Parts.WRAP, 0, 6));
        LinearLayout.LayoutParams rest = Parts.rest();
        rest.leftMargin = Parts.dp(this, 14);
        card.addView(words, rest);
        return card;
    }
}
