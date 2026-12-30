package com.limelight.ui.files;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.Switch;
import android.widget.TextView;

import com.limelight.files.FileKind;
import com.limelight.files.RemotePath;
import com.limelight.files.Transfer;
import com.limelight.files.TransferText;
import com.limelight.files.Transfers;
import com.limelight.ui.keys.PanelStyle;

import java.util.ArrayList;
import java.util.List;

final class TransfersView extends LinearLayout {
    interface Actions {
        void close();

        void open(Transfer transfer);
    }

    private final Transfers transfers;
    private final Actions actions;
    private final TextView clear;
    private final TextView empty;
    private List<Transfer> shown = new ArrayList<>();

    private final BaseAdapter adapter = new BaseAdapter() {
        @Override
        public int getCount() {
            return shown.size();
        }

        @Override
        public Object getItem(int position) {
            return shown.get(position);
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public View getView(int position, View old, ViewGroup parent) {
            Row row = old instanceof Row ? (Row) old : new Row(getContext());
            row.fill(shown.get(position));
            return row;
        }
    };

    private final class Row extends LinearLayout {
        private final ImageView icon;
        private final TextView name;
        private final TextView detail;
        private final ProgressBar bar;
        private final ImageView action;

        Row(Context context) {
            super(context);
            setGravity(Gravity.CENTER_VERTICAL);
            setMinimumHeight(Parts.dp(this, 64));
            setPadding(Parts.dp(this, 12), 0, 0, 0);
            icon = new ImageView(context);
            int side = Parts.dp(this, 40);
            addView(icon, new LayoutParams(side, side));
            LinearLayout words = Parts.column(context);
            name = Parts.line(context, 14, PanelStyle.TEXT, TextUtils.TruncateAt.MIDDLE);
            detail = Parts.text(context, 12, PanelStyle.TEXT_DIM);
            detail.setMaxLines(2);
            bar = Strip.bar(context, PanelStyle.ON);
            bar.setMax(1000);
            words.addView(name);
            words.addView(bar, Parts.spaced(context, Parts.FILL, Parts.dp(this, 4), 0, 6));
            words.addView(detail, Parts.spaced(context, Parts.FILL, Parts.WRAP, 0, 5));
            LayoutParams rest = Parts.rest();
            rest.leftMargin = Parts.dp(this, 12);
            addView(words, rest);
            action = Parts.icon(context, Glyph.CLOSE, "Cancel", null);
            action.setFocusable(false);
            addView(action);
        }

        void fill(Transfer transfer) {
            boolean folder = transfer.kind == Transfer.Kind.FOLDER;
            icon.setImageDrawable(new KindIcon(folder ? FileKind.FOLDER : FileKind.of(transfer.name),
                    folder ? "" : RemotePath.extension(transfer.name)));
            name.setText(transfer.name);
            detail.setText(TransferText.state(transfer));
            boolean failed = transfer.getState() == Transfer.State.FAILED;
            detail.setTextColor(failed ? Parts.WARN : PanelStyle.TEXT_DIM);
            Parts.show(bar, transfer.getState() == Transfer.State.RUNNING && !folder);
            bar.setProgress(transfer.getSize() == 0 ? 0 : (int) (transfer.getMoved() * 1000 / transfer.getSize()));
            action.setVisibility(failed || !transfer.isOver() ? VISIBLE : INVISIBLE);
            if (failed) {
                Parts.change(action, Glyph.RETRY, "Try again");
                action.setOnClickListener(v -> transfers.retry(transfer));
            } else {
                Parts.change(action, Glyph.CLOSE, "Cancel");
                action.setOnClickListener(v -> transfers.cancel(transfer));
            }
        }
    }

    TransfersView(Context context, Transfers transfers, SharedPreferences prefs, Actions actions) {
        super(context);
        this.transfers = transfers;
        this.actions = actions;
        setOrientation(VERTICAL);
        setBackgroundColor(Parts.BACK);
        setClickable(true);
        LinearLayout bar = Parts.row(context);
        bar.setBackgroundColor(Parts.BAR);
        bar.setMinimumHeight(Parts.dp(this, 56));
        bar.addView(Parts.icon(context, Glyph.BACK, "Close transfers", v -> actions.close()));
        TextView title = Parts.line(context, 17, PanelStyle.TEXT, TextUtils.TruncateAt.END);
        title.setText("Transfers");
        bar.addView(title, Parts.rest());
        clear = Parts.button(context, "Clear finished", false, v -> transfers.forgetFinished());
        LayoutParams end = Parts.spaced(context, Parts.WRAP, Parts.dp(this, 44), 8, 0);
        end.rightMargin = Parts.dp(this, 8);
        bar.addView(clear, end);
        addView(bar);
        addView(speedRow(context, prefs));
        FrameLayout frame = new FrameLayout(context);
        ListView list = new ListView(context);
        list.setDivider(null);
        list.setAdapter(adapter);
        list.setOnItemClickListener((parent, view, position, id) -> {
            Transfer transfer = shown.get(position);
            if (transfer.getState() == Transfer.State.DONE && transfer.getResult() != null) {
                actions.open(transfer);
            }
        });
        frame.addView(list);
        empty = Parts.text(context, 14, PanelStyle.TEXT_DIM);
        empty.setText("Nothing here yet. Files you download go to your phone's Downloads folder.");
        empty.setGravity(Gravity.CENTER);
        int side = Parts.dp(this, 32);
        empty.setPadding(side, side, side, side);
        frame.addView(empty, new FrameLayout.LayoutParams(Parts.FILL, Parts.WRAP, Gravity.CENTER));
        addView(frame, new LayoutParams(Parts.FILL, 0, 1f));
        update();
    }

    private View speedRow(Context context, SharedPreferences prefs) {
        LinearLayout row = Parts.row(context);
        row.setMinimumHeight(Parts.dp(this, 60));
        row.setPadding(Parts.dp(this, 16), Parts.dp(this, 8), Parts.dp(this, 16), Parts.dp(this, 8));
        LinearLayout words = Parts.column(context);
        TextView title = Parts.text(context, 14, PanelStyle.TEXT);
        title.setText("Full speed while streaming");
        TextView detail = Parts.text(context, 12, PanelStyle.TEXT_DIM);
        detail.setText("Off: files go slower while you stream, so the picture stays smooth");
        words.addView(title);
        words.addView(detail, Parts.spaced(context, Parts.FILL, Parts.WRAP, 0, 3));
        row.addView(words, Parts.rest());
        Switch toggle = new Switch(context);
        toggle.setChecked(prefs.getBoolean(Transfers.PREF_FULL_SPEED, false));
        toggle.setContentDescription("Full speed while streaming");
        toggle.setOnCheckedChangeListener((view, on) -> prefs.edit().putBoolean(Transfers.PREF_FULL_SPEED, on).apply());
        row.addView(toggle, Parts.spaced(context, Parts.WRAP, Parts.WRAP, 12, 0));
        row.setOnClickListener(v -> toggle.toggle());
        return row;
    }

    void update() {
        shown = transfers.list();
        adapter.notifyDataSetChanged();
        boolean over = false;
        for (Transfer transfer : shown) {
            over |= transfer.isOver();
        }
        Parts.show(clear, over);
        Parts.show(empty, shown.isEmpty());
    }
}
