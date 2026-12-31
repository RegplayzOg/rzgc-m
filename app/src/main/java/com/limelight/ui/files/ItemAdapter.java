package com.limelight.ui.files;

import android.content.Context;
import android.text.format.DateUtils;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;

import com.limelight.files.FileItem;
import com.limelight.files.Sizes;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

final class ItemAdapter extends BaseAdapter {
    interface Menu {
        void onMore(FileItem item);
    }

    private final Context context;
    private final Thumbs thumbs;
    private final Set<String> chosen;
    private final Menu menu;
    private List<FileItem> items = new ArrayList<>();
    private Map<String, Integer> percents = new HashMap<>();
    private ItemView.Look look = ItemView.Look.LIST;
    private boolean results;

    ItemAdapter(Context context, Thumbs thumbs, Set<String> chosen, Menu menu) {
        this.context = context;
        this.thumbs = thumbs;
        this.chosen = chosen;
        this.menu = menu;
    }

    void show(List<FileItem> newItems, boolean asResults) {
        items = newItems;
        results = asResults;
        notifyDataSetChanged();
    }

    void setLook(ItemView.Look value) {
        look = value;
    }

    ItemView.Look getLook() {
        return look;
    }

    void setPercents(Map<String, Integer> value) {
        percents = value;
    }

    List<FileItem> getItems() {
        return items;
    }

    public static String date(Context context, long time) {
        return time <= 0 ? "" : DateUtils.formatDateTime(context, time, DateUtils.FORMAT_SHOW_DATE
                | DateUtils.FORMAT_SHOW_YEAR | DateUtils.FORMAT_ABBREV_MONTH | DateUtils.FORMAT_SHOW_TIME);
    }

    private String words(FileItem item) {
        if (results) {
            return item.folder;
        }
        if (look != ItemView.Look.LIST) {
            return item.isFolder ? "Folder" : Sizes.size(item.size);
        }
        String date = date(context, item.modified);
        String cloud = item.onlineOnly ? "  ·  Online only" : "";
        return (item.isFolder ? date : Sizes.size(item.size) + "  ·  " + date) + cloud;
    }

    @Override
    public View getView(int position, View old, ViewGroup parent) {
        ItemView view = old instanceof ItemView && ((ItemView) old).look == look ? (ItemView) old : new ItemView(context, look);
        FileItem item = items.get(position);
        Integer percent = percents.get(item.path());
        view.fill(item, words(item), percent == null ? 0 : percent, chosen.contains(item.path()), !chosen.isEmpty());
        if (view.more != null) {
            view.more.setOnClickListener(v -> menu.onMore(item));
        }
        thumbs.show(view.picture, item, view.thumb());
        return view;
    }

    @Override
    public int getCount() {
        return items.size();
    }

    @Override
    public FileItem getItem(int position) {
        return items.get(position);
    }

    @Override
    public long getItemId(int position) {
        return position;
    }
}
