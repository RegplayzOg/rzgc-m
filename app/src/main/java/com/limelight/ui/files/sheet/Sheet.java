package com.limelight.ui.files.sheet;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Typeface;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.Space;
import android.widget.TextView;

import com.limelight.R;
import com.limelight.files.FileItem;
import com.limelight.ui.files.Edges;
import com.limelight.ui.files.Glyph;
import com.limelight.ui.files.Parts;
import com.limelight.ui.files.Thumbs;
import com.limelight.ui.keys.PanelStyle;

import java.util.List;

public final class Sheet {
    public interface Picked {
        void onPicked(int index);
    }

    public interface Typed {
        String onTyped(String words);
    }

    private static final int TILES_ACROSS = 4;
    private static final int SMALL_PREVIEW = 160;
    private static final int LARGE_PREVIEW = 768;

    private final Activity activity;
    private final Dialog dialog;
    private final SheetFrame frame;
    private final LinearLayout body;
    private boolean typing;
    private boolean hiddenBars;

    public Sheet(Activity activity) {
        this.activity = activity;
        dialog = new Dialog(activity, R.style.SheetTheme) {
            @Override
            public void onBackPressed() {
                close();
            }
        };
        frame = new SheetFrame(activity, () -> {
            if (!activity.isDestroyed() && dialog.isShowing()) {
                dialog.dismiss();
            }
        });
        body = frame.body;
    }

    public Sheet hideBars(boolean hide) {
        hiddenBars = hide;
        return this;
    }

    public Sheet onClosed(Runnable action) {
        dialog.setOnDismissListener(d -> action.run());
        return this;
    }

    public void show() {
        if (activity.isFinishing() || activity.isDestroyed()) {
            return;
        }
        dialog.setContentView(frame, Parts.filled());
        Window window = dialog.getWindow();
        window.setLayout(Parts.FILL, Parts.FILL);
        window.setGravity(Gravity.FILL);
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                | (typing ? WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE : WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN));
        Edges.follow(window, frame, frame::edges);
        if (hiddenBars) {
            window.addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);
        }
        dialog.show();
        if (hiddenBars) {
            Edges.setBars(window, false);
            window.clearFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);
        }
        frame.come();
    }

    public void close() {
        if (typing) {
            ((InputMethodManager) activity.getSystemService(Context.INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(frame.getWindowToken(), 0);
        }
        frame.leave();
    }

    public boolean isShowing() {
        return dialog.isShowing();
    }

    private View.OnClickListener then(Runnable action) {
        return v -> {
            close();
            action.run();
        };
    }

    public Sheet title(String words) {
        dialog.setTitle(words);
        TextView title = Parts.text(activity, 19, PanelStyle.TEXT);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        title.setText(words);
        title.setLineSpacing(0, 1.1f);
        title.setMaxLines(4);
        title.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        body.addView(title, Parts.spaced(activity, Parts.FILL, Parts.WRAP, 0, 6));
        return this;
    }

    public Sheet text(String words) {
        TextView text = Parts.text(activity, 15, PanelStyle.TEXT_DIM);
        text.setText(words);
        text.setLineSpacing(0, 1.25f);
        body.addView(text, Parts.spaced(activity, Parts.FILL, Parts.WRAP, 0, 10));
        return this;
    }

    public Sheet heading(String words) {
        body.addView(Parts.heading(activity, words), Parts.spaced(activity, Parts.FILL, Parts.WRAP, 0, 18));
        return this;
    }

    public Sheet fact(String label, String value) {
        LinearLayout row = Parts.column(activity);
        TextView top = Parts.text(activity, 12, PanelStyle.TEXT_DIM);
        top.setText(label);
        TextView below = Parts.text(activity, 15, PanelStyle.TEXT);
        below.setText(value);
        below.setLineSpacing(0, 1.15f);
        below.setTextIsSelectable(true);
        row.addView(top);
        row.addView(below, Parts.spaced(activity, Parts.FILL, Parts.WRAP, 0, 3));
        body.addView(row, Parts.spaced(activity, Parts.FILL, Parts.WRAP, 0, 14));
        return this;
    }

    public Sheet file(FileItem item, String detail, Thumbs thumbs, boolean large) {
        dialog.setTitle(item.name);
        ImageView picture = new ImageView(activity);
        picture.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        Parts.roundCorners(picture, large ? 14 : 10);
        TextView name = Parts.text(activity, 17, PanelStyle.TEXT);
        name.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        name.setText(item.name);
        name.setMaxLines(3);
        name.setLineSpacing(0, 1.1f);
        name.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        TextView about = Parts.text(activity, 13, PanelStyle.TEXT_DIM);
        about.setText(detail);
        about.setLineSpacing(0, 1.15f);
        LinearLayout words = Parts.column(activity);
        words.addView(name);
        words.addView(about, Parts.spaced(activity, Parts.FILL, Parts.WRAP, 0, 5));
        if (large) {
            LinearLayout.LayoutParams place = Parts.spaced(activity, Parts.FILL, Parts.dp(body, 96), 0, 6);
            body.addView(picture, place);
            thumbs.large(picture, item, LARGE_PREVIEW, () -> {
                place.height = Parts.dp(body, activity.getResources().getConfiguration().screenHeightDp < 480 ? 120 : 220);
                picture.setBackground(Parts.round(activity, 0xFF101010, 14));
                picture.requestLayout();
            });
            name.setGravity(Gravity.CENTER_HORIZONTAL);
            about.setGravity(Gravity.CENTER_HORIZONTAL);
            body.addView(words, Parts.spaced(activity, Parts.FILL, Parts.WRAP, 0, 14));
        } else {
            LinearLayout row = Parts.row(activity);
            int side = Parts.dp(body, 64);
            row.addView(picture, new LinearLayout.LayoutParams(side, side));
            thumbs.show(picture, item, SMALL_PREVIEW);
            LinearLayout.LayoutParams rest = Parts.rest();
            rest.leftMargin = Parts.dp(body, 14);
            row.addView(words, rest);
            body.addView(row, Parts.spaced(activity, Parts.FILL, Parts.WRAP, 0, 4));
        }
        return this;
    }

    public Sheet button(SheetAction action, boolean main) {
        LinearLayout button = Parts.row(activity);
        button.setGravity(Gravity.CENTER);
        button.setMinimumHeight(Parts.dp(body, 52));
        button.setBackground(Parts.press(activity, main ? PanelStyle.LIGHT : Parts.TILE, 16));
        button.setFocusable(true);
        button.setContentDescription(action.label);
        int color = main ? PanelStyle.TEXT_DARK : PanelStyle.TEXT;
        if (action.glyph != null) {
            ImageView icon = new ImageView(activity);
            icon.setImageDrawable(new Glyph(activity, action.glyph, 20, color));
            button.addView(icon);
        }
        TextView label = Parts.line(activity, 16, color, TextUtils.TruncateAt.END);
        label.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        label.setText(action.label);
        button.addView(label, Parts.spaced(activity, Parts.WRAP, Parts.WRAP, action.glyph == null ? 0 : 10, 0));
        button.setOnClickListener(then(action.action));
        boolean first = body.getChildCount() > 0 && "button".equals(body.getChildAt(body.getChildCount() - 1).getTag());
        button.setTag("button");
        body.addView(button, Parts.spaced(activity, Parts.FILL, Parts.WRAP, 0, first ? 8 : 18));
        return this;
    }

    public Sheet tiles(List<SheetAction> actions) {
        int across = activity.getResources().getConfiguration().fontScale > 1.4f ? TILES_ACROSS - 1 : TILES_ACROSS;
        for (int i = 0; i < actions.size(); i += across) {
            LinearLayout row = new LinearLayout(activity);
            row.setBaselineAligned(false);
            for (int j = i; j < i + across; j++) {
                LinearLayout.LayoutParams place = new LinearLayout.LayoutParams(0, Parts.FILL, 1f);
                View tile = j >= actions.size() ? new Space(activity)
                        : Parts.tile(activity, actions.get(j).glyph, actions.get(j).label, 0, then(actions.get(j).action));
                row.addView(tile, place);
            }
            body.addView(row, Parts.spaced(activity, Parts.FILL, Parts.WRAP, 0, i == 0 ? 12 : 2));
        }
        return this;
    }

    public Sheet row(SheetAction action) {
        return row(action.glyph, action.label, null, false, action.action);
    }

    public Sheet row(String glyph, String label, String detail, boolean chosen, Runnable action) {
        LinearLayout row = Parts.row(activity);
        row.setMinimumHeight(Parts.dp(body, 52));
        row.setPadding(Parts.dp(body, 10), Parts.dp(body, 6), Parts.dp(body, 10), Parts.dp(body, 6));
        row.setBackground(Parts.press(activity, 0, 12));
        row.setFocusable(true);
        if (glyph != null) {
            ImageView icon = new ImageView(activity);
            icon.setImageDrawable(new Glyph(activity, glyph, 22, PanelStyle.TEXT));
            LinearLayout.LayoutParams place = new LinearLayout.LayoutParams(Parts.WRAP, Parts.WRAP);
            place.rightMargin = Parts.dp(body, 16);
            row.addView(icon, place);
        }
        LinearLayout words = Parts.column(activity);
        TextView name = Parts.text(activity, 16, PanelStyle.TEXT);
        name.setText(label);
        name.setMaxLines(2);
        name.setEllipsize(TextUtils.TruncateAt.END);
        words.addView(name);
        if (detail != null && !detail.isEmpty()) {
            TextView about = Parts.line(activity, 13, PanelStyle.TEXT_DIM, TextUtils.TruncateAt.END);
            about.setText(detail);
            words.addView(about, Parts.spaced(activity, Parts.FILL, Parts.WRAP, 0, 3));
        }
        row.addView(words, Parts.rest());
        if (chosen) {
            ImageView mark = new ImageView(activity);
            mark.setImageDrawable(new Glyph(activity, Glyph.CHECK, 20, PanelStyle.LIGHT));
            row.addView(mark);
            row.setSelected(true);
        }
        row.setContentDescription(label + (detail == null || detail.isEmpty() ? "" : ", " + detail) + (chosen ? ", chosen" : ""));
        row.setOnClickListener(then(action));
        boolean first = body.getChildCount() == 0 || !"row".equals(body.getChildAt(body.getChildCount() - 1).getTag());
        row.setTag("row");
        LinearLayout.LayoutParams place = Parts.spaced(activity, Parts.FILL, Parts.WRAP, -10, first ? 6 : 0);
        place.rightMargin = -Parts.dp(body, 10);
        body.addView(row, place);
        return this;
    }

    public Sheet choices(String[] labels, int chosen, Picked picked) {
        for (int i = 0; i < labels.length; i++) {
            int index = i;
            row(null, labels[i], null, i == chosen, () -> picked.onPicked(index));
        }
        return this;
    }

    public Sheet buttons(String quiet, String main, Runnable action) {
        LinearLayout row = Parts.row(activity);
        if (quiet != null) {
            row.addView(big(quiet, false, v -> close()), new LinearLayout.LayoutParams(0, Parts.dp(body, 50), 1f));
            row.addView(new Space(activity), new LinearLayout.LayoutParams(Parts.dp(body, 10), 1));
        }
        row.addView(big(main, true, then(action)), new LinearLayout.LayoutParams(0, Parts.dp(body, 50), 1f));
        body.addView(row, Parts.spaced(activity, Parts.FILL, Parts.WRAP, 0, 22));
        return this;
    }

    private TextView big(String words, boolean main, View.OnClickListener action) {
        TextView button = Parts.button(activity, words, main, action);
        button.setTextSize(15);
        button.setBackground(Parts.press(activity, main ? PanelStyle.LIGHT : Parts.TILE, 16));
        return button;
    }

    public Sheet field(String hint, String words, int selected, boolean number, String main, Typed typed) {
        typing = true;
        EditText field = new EditText(activity);
        field.setSingleLine(true);
        field.setTextSize(17);
        field.setTextColor(PanelStyle.TEXT);
        field.setHintTextColor(PanelStyle.TEXT_HINT);
        field.setHint(hint);
        field.setInputType(number ? InputType.TYPE_CLASS_NUMBER : InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        field.setImeOptions(EditorInfo.IME_ACTION_DONE | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        field.setBackground(Parts.round(activity, PanelStyle.FIELD, 14));
        int side = Parts.dp(body, 16);
        field.setPadding(side, Parts.dp(body, 14), side, Parts.dp(body, 14));
        field.setText(words);
        field.setSelection(0, selected);
        body.addView(field, Parts.spaced(activity, Parts.FILL, Parts.WRAP, 0, 14));
        TextView problem = Parts.text(activity, 13, PanelStyle.WARN);
        problem.setVisibility(View.GONE);
        body.addView(problem, Parts.spaced(activity, Parts.FILL, Parts.WRAP, 0, 8));
        field.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                problem.setVisibility(View.GONE);
            }
        });
        Runnable done = () -> {
            String wrong = typed.onTyped(field.getText().toString());
            if (wrong == null) {
                close();
            } else {
                problem.setText(wrong);
                problem.setVisibility(View.VISIBLE);
            }
        };
        field.setOnEditorActionListener((view, action, event) -> {
            done.run();
            return true;
        });
        LinearLayout row = Parts.row(activity);
        row.addView(big("Cancel", false, v -> close()), new LinearLayout.LayoutParams(0, Parts.dp(body, 50), 1f));
        row.addView(new Space(activity), new LinearLayout.LayoutParams(Parts.dp(body, 10), 1));
        row.addView(big(main, true, v -> done.run()), new LinearLayout.LayoutParams(0, Parts.dp(body, 50), 1f));
        body.addView(row, Parts.spaced(activity, Parts.FILL, Parts.WRAP, 0, 18));
        field.requestFocus();
        return this;
    }
}
