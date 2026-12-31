package com.limelight.ui.files.browse;

import android.content.Context;
import android.view.Gravity;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.limelight.files.FileGroup;
import com.limelight.ui.files.Parts;
import com.limelight.ui.keys.PanelStyle;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public final class ChipRow extends HorizontalScrollView {
    public interface Listener {
        void onGroup(FileGroup group);
    }

    private final LinearLayout row;
    private final Listener listener;
    private List<Object> shown = new ArrayList<>();

    public ChipRow(Context context, Listener listener) {
        super(context);
        this.listener = listener;
        setHorizontalScrollBarEnabled(false);
        row = Parts.row(context);
        row.setPadding(Parts.dp(this, 12), 0, Parts.dp(this, 4), 0);
        addView(row);
    }

    public void show(List<FileGroup> choices, Map<FileGroup, Integer> counts, FileGroup chosen) {
        List<Object> wanted = new ArrayList<>(choices);
        wanted.add(counts);
        wanted.add(String.valueOf(chosen));
        if (wanted.equals(shown)) {
            return;
        }
        shown = wanted;
        row.removeAllViews();
        chip("All", null, chosen == null);
        for (FileGroup group : choices) {
            chip(group.label + "  " + counts.get(group), group, group == chosen);
        }
    }

    private void chip(String words, FileGroup group, boolean on) {
        TextView chip = Parts.text(getContext(), 13, on ? PanelStyle.TEXT_DARK : PanelStyle.TEXT);
        chip.setText(words);
        chip.setGravity(Gravity.CENTER);
        chip.setPadding(Parts.dp(this, 16), 0, Parts.dp(this, 16), 0);
        chip.setBackground(Parts.press(getContext(), on ? PanelStyle.LIGHT : Parts.TILE, 18));
        chip.setFocusable(true);
        chip.setSelected(on);
        chip.setOnClickListener(v -> listener.onGroup(group));
        LinearLayout.LayoutParams place = new LinearLayout.LayoutParams(Parts.WRAP, Parts.dp(this, 36));
        place.rightMargin = Parts.dp(this, 8);
        row.addView(chip, place);
    }
}
