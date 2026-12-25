package com.limelight.ui.keys;

import android.content.Context;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

final class LoadoutList extends KeyGrid {
    interface Callbacks {
        void onLoadoutChosen(int index);

        void onPresetChosen(int preset);

        void onCopyChosen();
    }

    private final Callbacks callbacks;
    private final List<KeyButton> choices = new ArrayList<>();
    private List<String> names = new ArrayList<>();
    private List<String> presets = new ArrayList<>();
    private int current;
    private boolean canAdd;
    private boolean adding;

    LoadoutList(Context context, Callbacks callbacks) {
        super(context);
        this.callbacks = callbacks;
        setColumns(4, 2);
    }

    void show(List<String> newNames, int newCurrent, List<String> newPresets, boolean newCanAdd) {
        boolean same = names.equals(newNames) && presets.equals(newPresets) && canAdd == newCanAdd;
        names = newNames;
        current = newCurrent;
        presets = newPresets;
        canAdd = newCanAdd;
        if (!same) {
            adding = false;
            rebuild();
        }
        for (int i = 0; i < choices.size(); i++) {
            choices.get(i).setMark(i == current ? KeyButton.MARK_ON : KeyButton.MARK_NONE);
        }
    }

    void reset() {
        if (adding) {
            setAdding(false);
        }
    }

    private void setAdding(boolean value) {
        adding = value;
        rebuild();
    }

    private void rebuild() {
        removeAllViews();
        choices.clear();
        if (adding) {
            addView(choice("Copy of " + names.get(current), "Start from these", new Runnable() {
                @Override
                public void run() {
                    callbacks.onCopyChosen();
                }
            }));
            for (int i = 0; i < presets.size(); i++) {
                final int preset = i;
                addView(choice(presets.get(i), "Ready-made buttons", new Runnable() {
                    @Override
                    public void run() {
                        callbacks.onPresetChosen(preset);
                    }
                }));
            }
            addView(button("Cancel", KeyButton.TONE_SOFT, new Runnable() {
                @Override
                public void run() {
                    setAdding(false);
                }
            }));
            return;
        }
        for (int i = 0; i < names.size(); i++) {
            final int index = i;
            KeyButton choice = button(names.get(i), KeyButton.TONE_KEY, new Runnable() {
                @Override
                public void run() {
                    callbacks.onLoadoutChosen(index);
                }
            });
            choice.setMark(i == current ? KeyButton.MARK_ON : KeyButton.MARK_NONE);
            choices.add(choice);
            addView(choice);
        }
        if (canAdd) {
            KeyButton add = button("New loadout", KeyButton.TONE_SOFT, new Runnable() {
                @Override
                public void run() {
                    setAdding(true);
                }
            });
            add.setIcon(KeyIcon.PLUS, "New loadout");
            addView(add);
        }
    }

    private KeyButton choice(String label, String detail, Runnable action) {
        KeyButton button = button(label, KeyButton.TONE_KEY, action);
        button.setDetail(detail);
        return button;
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
}
