package com.limelight.ui.pad;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.limelight.ui.keys.PanelStyle;

import java.util.ArrayList;
import java.util.List;

final class PadEditor {
    private static final int BUTTON_HEIGHT = 40;
    private static final int RESET_TIMEOUT = 3000;
    private static final int HINT_WIDTH = 250;
    private static final int[] OPACITY_STEPS = {20, 40, 55, 70, 85, 100};
    private static final String[] MOUSE = {PadKeys.MOUSE_LEFT, PadKeys.MOUSE_RIGHT, PadKeys.MOUSE_MIDDLE,
            PadKeys.WHEEL_UP, PadKeys.WHEEL_DOWN};
    private static final String[] SPECIAL = {"esc", "tab", "enter", "space", "shift", "ctrl", "alt", "win",
            "backspace", "delete", "up", "down", "left", "right"};
    private static final String[] SYMBOLS = {"/", "-", "=", ",", ".", ";", "'", "[", "]", "\\", "`"};

    private final Activity activity;
    private final FrameLayout parent;
    private final GamePadController pad;
    private final float density;
    private final View scrim;
    private final LinearLayout bar;
    private final LinearLayout rowOne;
    private final LinearLayout rowTwo;
    private final TextView hint;
    private final TextView add;
    private final TextView change;
    private final TextView smaller;
    private final TextView bigger;
    private final TextView mode;
    private final TextView look;
    private final TextView remove;
    private final TextView reset;
    private final TextView opacity;
    private final TextView done;
    private View picker;
    private boolean pickerChanges;
    private boolean resetArmed;
    private boolean fresh = true;
    private boolean picked;

    private final Runnable disarm = new Runnable() {
        @Override
        public void run() {
            setResetArmed(false);
        }
    };

    PadEditor(Activity activity, FrameLayout parent, final GamePadController pad) {
        this.activity = activity;
        this.parent = parent;
        this.pad = pad;
        this.density = activity.getResources().getDisplayMetrics().density;

        scrim = new View(activity);
        scrim.setBackgroundColor(0x66000000);
        scrim.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent event) {
                if (event.getActionMasked() == MotionEvent.ACTION_DOWN && !closePicker()) {
                    pad.select(null);
                }
                return true;
            }
        });

        bar = panel();
        bar.setPadding(dp(4), dp(4), dp(4), dp(4));
        rowOne = row();
        rowTwo = row();
        bar.addView(rowOne);
        bar.addView(rowTwo);

        add = button("Add key", 60, new Runnable() {
            @Override
            public void run() {
                togglePicker(false);
            }
        });
        change = button("Key", 46, new Runnable() {
            @Override
            public void run() {
                togglePicker(true);
            }
        });
        change.setContentDescription("Change key");
        smaller = button("\u2212", 40, new Runnable() {
            @Override
            public void run() {
                pad.resizeSelected(-1);
            }
        });
        smaller.setContentDescription("Smaller");
        smaller.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 20);
        bigger = button("+", 40, new Runnable() {
            @Override
            public void run() {
                pad.resizeSelected(1);
            }
        });
        bigger.setContentDescription("Bigger");
        bigger.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 20);
        mode = button("Hold", 54, new Runnable() {
            @Override
            public void run() {
                pad.toggleSelectedMode();
            }
        });
        look = button("Aim off", 56, new Runnable() {
            @Override
            public void run() {
                pad.toggleSelectedLook();
            }
        });
        remove = button("Remove", 58, new Runnable() {
            @Override
            public void run() {
                pad.removeSelected();
            }
        });
        reset = button("Reset", 50, new Runnable() {
            @Override
            public void run() {
                if (resetArmed) {
                    setResetArmed(false);
                    pad.resetLayout();
                } else {
                    setResetArmed(true);
                }
            }
        });
        opacity = button("", 48, new Runnable() {
            @Override
            public void run() {
                pad.setOpacity(nextOpacity(pad.getOpacity()));
            }
        });
        done = button("Done", 50, new Runnable() {
            @Override
            public void run() {
                pad.finishEditing();
            }
        });
        light(done);

        hint = new TextView(activity);
        hint.setTextColor(0xCCFFFFFF);
        hint.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12);
        hint.setGravity(Gravity.CENTER);
        hint.setPadding(0, dp(2), 0, dp(4));
        hint.setSingleLine(true);
        hint.setWidth(dp(HINT_WIDTH));
        hint.setEllipsize(TextUtils.TruncateAt.END);
        bar.addView(hint, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        refresh();
    }

    static int nextOpacity(int current) {
        for (int step : OPACITY_STEPS) {
            if (step > current) {
                return step;
            }
        }
        return OPACITY_STEPS[0];
    }

    private int dp(float v) {
        return Math.round(v * density);
    }

    private LinearLayout panel() {
        LinearLayout l = new LinearLayout(activity);
        l.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = background(0xF2101010);
        bg.setCornerRadius(dp(12));
        l.setBackground(bg);
        l.setClickable(true);
        l.setFocusable(false);
        l.setOutlineProvider(null);
        l.setElevation(dp(17));
        return l;
    }

    private LinearLayout row() {
        LinearLayout l = new LinearLayout(activity);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setBaselineAligned(false);
        l.setGravity(Gravity.CENTER_HORIZONTAL);
        return l;
    }

    private GradientDrawable background(int fill) {
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(8));
        bg.setColor(fill);
        return bg;
    }

    private void light(TextView view) {
        StateListDrawable bg = new StateListDrawable();
        bg.addState(new int[]{android.R.attr.state_pressed}, background(0xFFCFCFCF));
        bg.addState(new int[0], background(PanelStyle.LIGHT));
        view.setBackground(bg);
        view.setTextColor(PanelStyle.TEXT_DARK);
    }

    private void plain(TextView view) {
        StateListDrawable bg = new StateListDrawable();
        bg.addState(new int[]{android.R.attr.state_selected}, background(PanelStyle.LIGHT));
        bg.addState(new int[]{android.R.attr.state_pressed}, background(PanelStyle.ON));
        bg.addState(new int[0], background(PanelStyle.KEY));
        view.setBackground(bg);
        view.setTextColor(new ColorStateList(new int[][]{{android.R.attr.state_selected}, {}},
                new int[]{PanelStyle.TEXT_DARK, PanelStyle.TEXT}));
    }

    private TextView button(String label, int width, final Runnable action) {
        TextView v = new TextView(activity);
        v.setText(label);
        v.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
        v.setGravity(Gravity.CENTER);
        v.setSingleLine(true);
        v.setEllipsize(TextUtils.TruncateAt.END);
        v.setIncludeFontPadding(false);
        v.setSoundEffectsEnabled(false);
        plain(v);
        v.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                if (view.isEnabled()) {
                    action.run();
                }
            }
        });
        v.setFocusable(false);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(width), dp(BUTTON_HEIGHT));
        lp.setMargins(dp(2), dp(2), dp(2), dp(2));
        v.setLayoutParams(lp);
        return v;
    }

    void show() {
        parent.addView(scrim, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        parent.addView(bar, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.LEFT));
        place();
    }

    void raise() {
        bar.bringToFront();
        if (picker != null) {
            picker.bringToFront();
        }
    }

    void remove() {
        bar.removeCallbacks(disarm);
        closePicker();
        parent.removeView(bar);
        parent.removeView(scrim);
    }

    void onResized() {
        boolean open = picker != null;
        closePicker();
        fresh = true;
        place();
        if (open) {
            togglePicker(pickerChanges);
        }
    }

    void setDimmed(boolean dimmed) {
        bar.setAlpha(dimmed ? 0.25f : 1);
    }

    private void setResetArmed(boolean armed) {
        bar.removeCallbacks(disarm);
        resetArmed = armed;
        reset.setText(armed ? "Sure?" : "Reset");
        if (armed) {
            light(reset);
        } else {
            plain(reset);
        }
        if (armed) {
            bar.postDelayed(disarm, RESET_TIMEOUT);
        }
    }

    void refresh() {
        PadControl c = pad.selectedControl();
        if (picked != (c != null)) {
            picked = c != null;
            setResetArmed(false);
            fresh = true;
        }
        enable(change, c != null && !c.isStick());
        enable(mode, c != null && c.canToggle());
        mode.setText(c != null && c.toggle ? "Toggle" : "Hold");
        enable(look, c != null && c.canLook());
        look.setText(c != null && c.look ? "Aim on" : "Aim off");
        look.setSelected(c != null && c.look);
        opacity.setText(pad.getOpacity() + "%");
        opacity.setContentDescription("Opacity " + pad.getOpacity() + "%");
        hint.setText(hint(c));
        if (fresh) {
            place();
        }
    }

    private String hint(PadControl c) {
        if (c == null) {
            return pad.loadoutName() + ": drag to move, tap to change";
        }
        if (!c.canLook()) {
            return c.title() + ": drag to move";
        }
        return c.look ? "Aim on: hold it and drag to move the view"
                : "Aim off: dragging it does not move the view";
    }

    private static void enable(TextView v, boolean enabled) {
        v.setEnabled(enabled);
        v.setAlpha(enabled ? 1 : 0.4f);
    }

    private void arrange(boolean twoRows) {
        rowOne.removeAllViews();
        rowTwo.removeAllViews();
        rowTwo.setVisibility(twoRows ? View.VISIBLE : View.GONE);
        LinearLayout next = twoRows ? rowTwo : rowOne;
        rowOne.addView(add);
        if (picked) {
            rowOne.addView(change);
            rowOne.addView(smaller);
            rowOne.addView(bigger);
            next.addView(mode);
            next.addView(look);
            next.addView(remove);
        } else {
            rowOne.addView(opacity);
            next.addView(reset);
        }
        next.addView(done);
    }

    void place() {
        int width = parent.getWidth();
        int height = parent.getHeight();
        if (width == 0 || height == 0) {
            return;
        }
        Rect safe = pad.safeInsets();
        int free = width - safe.left - safe.right;
        int step = dp(8);
        if (!fresh && isClear((int) bar.getX(), (int) bar.getY(), bar.getMeasuredWidth(), bar.getMeasuredHeight())) {
            return;
        }
        fresh = false;
        for (int rows = 1; rows <= 2; rows++) {
            arrange(rows == 2);
            measureBar();
            int w = bar.getMeasuredWidth();
            int h = bar.getMeasuredHeight();
            int x = safe.left + (free - w) / 2;
            int lowest = rows == 1 ? safe.top + dp(4) : safe.top + (height - safe.top - safe.bottom) / 2 - h / 2;
            for (int y = safe.top + dp(4); y <= lowest && w <= free; y += step) {
                if (isClear(x, y, w, h)) {
                    bar.setX(x);
                    bar.setY(y);
                    return;
                }
            }
        }
        bar.setX(safe.left + (free - bar.getMeasuredWidth()) / 2f);
        bar.setY(safe.top + dp(4));
    }

    private void measureBar() {
        int any = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED);
        bar.measure(any, any);
    }

    private boolean isClear(int x, int y, int w, int h) {
        for (PadControlView v : pad.controlViews()) {
            float dx = Math.max(0, Math.max(x - v.centerX, v.centerX - x - w));
            float dy = Math.max(0, Math.max(y - v.centerY, v.centerY - y - h));
            float r = v.radius + dp(3);
            if (dx * dx + dy * dy < r * r) {
                return false;
            }
        }
        return true;
    }

    boolean closePicker() {
        if (picker == null) {
            return false;
        }
        parent.removeView(picker);
        picker = null;
        bar.setVisibility(View.VISIBLE);
        return true;
    }

    private void togglePicker(boolean changes) {
        if (closePicker()) {
            return;
        }
        pickerChanges = changes;
        Rect safe = pad.safeInsets();
        int freeWidth = parent.getWidth() - safe.left - safe.right;
        int freeHeight = parent.getHeight() - safe.top - safe.bottom;
        int padding = dp(8);
        int cell = dp(48);
        int columns = Math.max(4, Math.min(12, (freeWidth - dp(8) - 2 * padding) / cell));
        int width = columns * cell + 2 * padding;
        int scrollRoom = dp(6);

        LinearLayout box = panel();
        box.setPadding(padding, dp(4), padding - scrollRoom, padding);
        GradientDrawable solid = background(0xFF161616);
        solid.setCornerRadius(dp(12));
        box.setBackground(solid);
        LinearLayout header = row();
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(0, 0, scrollRoom, 0);
        TextView title = new TextView(activity);
        title.setText(changes ? "Change " + pad.selectedControl().title() + " to" : "Add a key");
        title.setTextColor(Color.WHITE);
        title.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
        title.setPadding(dp(4), 0, 0, 0);
        header.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        header.addView(button("Close", 58, new Runnable() {
            @Override
            public void run() {
                closePicker();
            }
        }));
        box.addView(header);

        ScrollView scroll = new ScrollView(activity);
        scroll.setFocusable(false);
        scroll.setScrollBarSize(dp(3));
        scroll.setScrollbarFadingEnabled(false);
        LinearLayout list = new LinearLayout(activity);
        list.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(list);
        box.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        List<String> mouse = new ArrayList<>();
        if (!changes && !pad.hasStick()) {
            mouse.add(PadKeys.STICK);
        }
        addAll(mouse, MOUSE);
        section(list, "Mouse", mouse, columns, 2);
        List<String> special = new ArrayList<>();
        addAll(special, SPECIAL);
        section(list, "Keys", special, columns, 1);
        List<String> letters = new ArrayList<>();
        for (char c = 'a'; c <= 'z'; c++) {
            letters.add(String.valueOf(c));
        }
        section(list, "Letters", letters, columns, 1);
        List<String> digits = new ArrayList<>();
        for (int i = 1; i <= 10; i++) {
            digits.add(String.valueOf(i % 10));
        }
        section(list, "Numbers", digits, columns, 1);
        List<String> functions = new ArrayList<>();
        for (int i = 1; i <= 12; i++) {
            functions.add("f" + i);
        }
        section(list, "F keys", functions, columns, 1);
        List<String> symbols = new ArrayList<>();
        addAll(symbols, SYMBOLS);
        section(list, "Symbols", symbols, columns, 1);

        int maxHeight = freeHeight - dp(16);
        box.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(maxHeight, View.MeasureSpec.AT_MOST));
        int h = Math.min(maxHeight, box.getMeasuredHeight());
        parent.addView(box, new FrameLayout.LayoutParams(width, h, Gravity.TOP | Gravity.LEFT));
        box.setX(safe.left + (freeWidth - width) / 2f);
        box.setY(safe.top + (freeHeight - h) / 2f);
        picker = box;
        bar.setVisibility(View.INVISIBLE);
    }

    private static void addAll(List<String> out, String[] keys) {
        for (String key : keys) {
            out.add(key);
        }
    }

    private void section(LinearLayout list, String name, List<String> keys, int columns, int span) {
        TextView title = new TextView(activity);
        title.setText(name);
        title.setTextColor(0xB3FFFFFF);
        title.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12);
        title.setPadding(dp(4), dp(6), 0, dp(2));
        list.addView(title);
        int perRow = columns / span;
        LinearLayout line = null;
        for (int i = 0; i < keys.size(); i++) {
            if (i % perRow == 0) {
                line = row();
                line.setGravity(Gravity.LEFT);
                list.addView(line);
            }
            final String key = keys.get(i);
            line.addView(button(PadKeys.label(key), 48 * span - 4, new Runnable() {
                @Override
                public void run() {
                    closePicker();
                    if (pickerChanges) {
                        pad.changeSelectedKey(key);
                    } else {
                        pad.addControl(key);
                    }
                }
            }));
        }
    }
}
