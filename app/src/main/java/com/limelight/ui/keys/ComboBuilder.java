package com.limelight.ui.keys;

import android.content.Context;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

class ComboBuilder extends LinearLayout {
    interface Callbacks {
        void onSave(String combo);

        void onCancel();
    }

    private static final List<String> MODIFIERS = Arrays.asList("ctrl", "shift", "alt", "win");
    private static final int MAX_KEYS = 6;

    private static final String[] WIDE = {
            "esc f1 f2 f3 f4 f5 f6 f7 f8 f9 f10 f11 f12 del",
            "` 1 2 3 4 5 6 7 8 9 0 - = bksp",
            "tab q w e r t y u i o p [ ] \\",
            "ctrl a s d f g h j k l ; ' enter*2",
            "shift z x c v b n m , . / home up end",
            "win alt space*4 prtsc ins pgup pgdn _ left down right"
    };

    private static final String[] NARROW = {
            "ctrl shift alt win esc",
            "tab enter space bksp del",
            "ins home end pgup pgdn prtsc",
            "f1 f2 f3 f4 f5 f6",
            "f7 f8 f9 f10 f11 f12",
            "1 2 3 4 5 6 7 8 9 0",
            "q w e r t y u i o p",
            "a s d f g h j k l",
            "z x c v b n m",
            "` - = [ ] \\ ; ' , . /",
            "left up down right"
    };

    private final Callbacks callbacks;
    private final TextView preview;
    private final KeyButton clear;
    private final KeyButton save;
    private final Set<String> chosen = new LinkedHashSet<>();
    private final Map<String, KeyButton> keys = new LinkedHashMap<>();

    ComboBuilder(Context context, Callbacks callbacks) {
        super(context);
        this.callbacks = callbacks;
        setOrientation(VERTICAL);
        setMotionEventSplittingEnabled(true);

        LinearLayout bar = new LinearLayout(context);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        preview = new TextView(context);
        preview.setSingleLine(true);
        preview.setEllipsize(TextUtils.TruncateAt.START);
        preview.setPadding(PanelStyle.dp(context, 8), 0, PanelStyle.dp(context, 8), 0);
        bar.addView(preview, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        clear = button("Clear", KeyButton.TONE_GHOST, new Runnable() {
            @Override
            public void run() {
                reset();
            }
        });
        bar.addView(clear);
        bar.addView(button("Cancel", KeyButton.TONE_KEY, new Runnable() {
            @Override
            public void run() {
                ComboBuilder.this.callbacks.onCancel();
            }
        }));
        save = button("Save", KeyButton.TONE_PRIMARY, new Runnable() {
            @Override
            public void run() {
                ComboBuilder.this.callbacks.onSave(combo());
            }
        });
        bar.addView(save);
        addView(bar, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, PanelStyle.dp(context, 42)));

        KeyGrid grid = new KeyGrid(context);
        for (String row : WIDE) {
            for (String token : row.split(" ")) {
                String name = token.length() > 1 && token.indexOf('*') > 0
                        ? token.substring(0, token.indexOf('*')) : token;
                if (!name.equals("_")) {
                    addKey(grid, name);
                }
            }
        }
        grid.setRows(WIDE, NARROW);
        ScrollView scroll = new ScrollView(context);
        scroll.setOverScrollMode(OVER_SCROLL_NEVER);
        scroll.setMotionEventSplittingEnabled(true);
        scroll.setVerticalFadingEdgeEnabled(true);
        scroll.addView(grid);
        addView(scroll, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        reset();
    }

    private KeyButton button(String label, int tone, final Runnable action) {
        KeyButton button = new KeyButton(getContext(), label, tone);
        button.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                action.run();
            }
        });
        return button;
    }

    private void addKey(KeyGrid grid, final String token) {
        boolean soft = token.length() == 1;
        KeyButton key = new KeyButton(getContext(), KeysPanelView.keyLabel(token),
                soft ? KeyButton.TONE_SOFT : KeyButton.TONE_KEY);
        KeysPanelView.decorate(key, token);
        key.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                if (!chosen.remove(token) && chosen.size() < MAX_KEYS) {
                    chosen.add(token);
                }
                refresh();
            }
        });
        keys.put(token, key);
        grid.add(token, key);
    }

    void reset() {
        chosen.clear();
        refresh();
    }

    String combo() {
        List<String> parts = new ArrayList<>();
        for (String modifier : MODIFIERS) {
            if (chosen.contains(modifier)) {
                parts.add(modifier);
            }
        }
        for (String key : chosen) {
            if (!MODIFIERS.contains(key)) {
                parts.add(key);
            }
        }
        return TextUtils.join("+", parts).toLowerCase(Locale.ROOT);
    }

    KeyButton key(String token) {
        return keys.get(token);
    }

    KeyButton saveButton() {
        return save;
    }

    private void refresh() {
        for (Map.Entry<String, KeyButton> entry : keys.entrySet()) {
            entry.getValue().setMark(chosen.contains(entry.getKey()) ? KeyButton.MARK_ON : KeyButton.MARK_NONE);
        }
        boolean empty = chosen.isEmpty();
        preview.setTextSize(TypedValue.COMPLEX_UNIT_SP, empty ? 13 : 16);
        preview.setTextColor(empty ? PanelStyle.TEXT_DIM : PanelStyle.TEXT);
        preview.setText(empty ? "Tap the keys for your combo" : KeyCodes.label(combo()).replace("+", " + "));
        save.setEnabled(!empty);
        clear.setVisibility(empty ? GONE : VISIBLE);
    }
}
