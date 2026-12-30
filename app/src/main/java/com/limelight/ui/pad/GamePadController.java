package com.limelight.ui.pad;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Rect;
import android.os.Build;
import android.view.DisplayCutout;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.widget.FrameLayout;

import java.util.ArrayList;
import java.util.List;

public class GamePadController {
    public interface Host {
        void onPadKey(int vk, boolean down);

        void onPadMouseButton(byte button, boolean down);

        void onPadWheel(int steps);

        void onPadLook(float dx, float dy);
    }

    public interface Listener {
        void onPadStateChanged();
    }

    private static final String PREFS_NAME = "GamePad";
    private static final String PREF_ON = "on";
    private static final String PREF_OPACITY = "opacity";
    private static final String PREF_TOUCH_CLICK = "touch_click";
    private static final String PREF_LOADOUTS = "loadouts";
    private static final String PREF_OLD_LAYOUT = "layout";
    private static final String PREF_OLD_LOOK = "look_speed";
    private static final int DEFAULT_OPACITY = 55;
    private static final int MIN_OPACITY = 20;
    private static final int MAX_OPACITY = 100;
    private static final int MAX_POINTERS = 32;
    private static final float BETWEEN = 10;
    private static final float LOOK_SLOP = 6;
    private static final long WHEEL_DELAY = 350;
    private static final long WHEEL_INTERVAL = 110;
    private static final float NEW_BUTTON_SIZE = 52;
    private static final float NEW_STICK_SIZE = 136;
    private static final float SIZE_STEP = 6;
    private static final int[] STICK_KEYS = {'W', 'A', 'S', 'D'};

    private final Activity activity;
    private final FrameLayout parent;
    private final Host host;
    private final SharedPreferences prefs;
    private final float density;
    private final KeyCounter keys;
    private final PadLoadouts loadouts;
    private final List<PadControlView> views = new ArrayList<>();
    private final Rect insets = new Rect();
    private final Rect newInsets = new Rect();
    private final int[] location = new int[2];

    private final PadControlView[] owner = new PadControlView[MAX_POINTERS];
    private final PadControlView[] first = new PadControlView[MAX_POINTERS];
    private final PadControlView[] second = new PadControlView[MAX_POINTERS];
    private final boolean[] aiming = new boolean[MAX_POINTERS];
    private final boolean[] resting = new boolean[MAX_POINTERS];
    private final int[] sector = new int[MAX_POINTERS];
    private final float[] lastX = new float[MAX_POINTERS];
    private final float[] lastY = new float[MAX_POINTERS];

    private Listener listener;
    private PadLayout layout;
    private PadFit fit;
    private PadEditor editor;
    private boolean on;
    private boolean connected;
    private boolean hidden;
    private int opacity;
    private int fitWidth;
    private int fitHeight;
    private PadControlView wheelView;

    private PadControlView selected;
    private PadControlView dragged;
    private int dragPointer;
    private boolean dragMoved;
    private float dragStartX;
    private float dragStartY;
    private float dragOffsetX;
    private float dragOffsetY;

    private final Runnable fitTask = new Runnable() {
        @Override
        public void run() {
            fitIfChanged();
        }
    };

    private final Runnable wheelTask = new Runnable() {
        @Override
        public void run() {
            if (wheelView != null) {
                sendWheel(wheelView.control.code);
                parent.postDelayed(this, WHEEL_INTERVAL);
            }
        }
    };

    public GamePadController(Activity activity, FrameLayout parent, Host host) {
        this.activity = activity;
        this.parent = parent;
        this.host = host;
        this.density = activity.getResources().getDisplayMetrics().density;
        this.prefs = activity.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        this.keys = new KeyCounter(PadKeys.CODE_COUNT, new KeyCounter.Sink() {
            @Override
            public void onKeyChanged(int code, boolean down) {
                sendKey(code, down);
            }
        });
        on = readBoolean(PREF_ON, false);
        opacity = clampOpacity(readInt(PREF_OPACITY, DEFAULT_OPACITY));
        loadouts = PadLoadouts.load(readString(PREF_LOADOUTS), readString(PREF_OLD_LAYOUT),
                readInt(PREF_OLD_LOOK, PadLoadouts.DEFAULT_LOOK));
        layout = loadouts.current().layout;
        parent.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override
            public void onLayoutChange(View v, int l, int t, int r, int b, int ol, int ot, int or, int ob) {
                if (r - l != or - ol || b - t != ob - ot) {
                    requestFit();
                }
            }
        });
    }

    private boolean readBoolean(String name, boolean fallback) {
        try {
            return prefs.getBoolean(name, fallback);
        } catch (ClassCastException e) {
            return fallback;
        }
    }

    private int readInt(String name, int fallback) {
        try {
            return prefs.getInt(name, fallback);
        } catch (ClassCastException e) {
            return fallback;
        }
    }

    private String readString(String name) {
        try {
            return prefs.getString(name, null);
        } catch (ClassCastException e) {
            return null;
        }
    }

    public void setListener(Listener listener) {
        this.listener = listener;
    }

    private void notifyListener() {
        if (listener != null) {
            listener.onPadStateChanged();
        }
    }

    public boolean isOn() {
        return on;
    }

    public void setOn(boolean on) {
        if (this.on == on) {
            return;
        }
        this.on = on;
        prefs.edit().putBoolean(PREF_ON, on).apply();
        updateVisibility();
        notifyListener();
    }

    public void setConnected(boolean connected) {
        this.connected = connected;
        updateVisibility();
    }

    public void setHidden(boolean hidden) {
        this.hidden = hidden;
        updateVisibility();
    }

    public boolean isVisible() {
        return on && connected && !hidden;
    }

    private void updateVisibility() {
        boolean visible = isVisible();
        if (!visible) {
            releaseAll();
            finishEditing();
        } else if (fit == null) {
            build();
        }
        for (PadControlView v : views) {
            v.setVisibility(visible ? View.VISIBLE : View.GONE);
        }
        if (visible) {
            fitIfChanged();
        }
    }

    public void releaseAll() {
        stopWheel();
        for (int i = 0; i < MAX_POINTERS; i++) {
            forget(i);
        }
        for (PadControlView v : views) {
            v.clearState();
        }
        keys.releaseAll();
        endDrag();
    }

    public int getOpacity() {
        return opacity;
    }

    public void setOpacity(int percent) {
        int value = clampOpacity(percent);
        if (value == opacity) {
            return;
        }
        opacity = value;
        prefs.edit().putInt(PREF_OPACITY, value).apply();
        for (PadControlView v : views) {
            v.invalidate();
        }
        if (editor != null) {
            editor.refresh();
        }
        notifyListener();
    }

    public List<String> getLoadoutNames() {
        return loadouts.names();
    }

    public int getLoadout() {
        return loadouts.index();
    }

    public void selectLoadout(int index) {
        settle();
        if (loadouts.select(index)) {
            showLoadout();
        }
    }

    public static List<String> getPresetNames() {
        List<String> names = new ArrayList<>();
        for (int i = 0; i < PadPresets.count(); i++) {
            names.add(PadPresets.name(i));
        }
        return names;
    }

    public boolean canAddLoadout() {
        return loadouts.canAdd();
    }

    public void addLoadout(int preset) {
        settle();
        if (loadouts.addPreset(PadPresets.key(preset))) {
            showLoadout();
        }
    }

    public void copyLoadout() {
        settle();
        if (loadouts.addCopy()) {
            showLoadout();
        }
    }

    public void renameLoadout(String name) {
        loadouts.rename(name);
        persist();
        notifyListener();
    }

    public boolean canRemoveLoadout() {
        return loadouts.canRemove();
    }

    public void removeLoadout() {
        settle();
        if (loadouts.remove()) {
            showLoadout();
        }
    }

    private void settle() {
        finishEditing();
        releaseAll();
    }

    private void showLoadout() {
        layout = loadouts.current().layout;
        persist();
        if (fit != null) {
            build();
        }
        notifyListener();
    }

    public int getLookSpeed() {
        return loadouts.current().look;
    }

    public void setLookSpeed(int percent) {
        int value = PadLoadouts.clampLook(percent);
        if (value != loadouts.current().look) {
            loadouts.current().look = value;
            persist();
            notifyListener();
        }
    }

    public boolean isTouchClickOn() {
        return readBoolean(PREF_TOUCH_CLICK, true);
    }

    public void setTouchClickOn(boolean on) {
        prefs.edit().putBoolean(PREF_TOUCH_CLICK, on).apply();
    }

    private static int clampOpacity(int percent) {
        return Math.max(MIN_OPACITY, Math.min(MAX_OPACITY, percent));
    }

    public boolean isEditing() {
        return editor != null;
    }

    public void startEditing() {
        setOn(true);
        if (editor != null || !isVisible()) {
            return;
        }
        releaseAll();
        editor = new PadEditor(activity, parent, this);
        editor.show();
        raiseViews();
        notifyListener();
    }

    public boolean handleBack() {
        if (editor == null) {
            return false;
        }
        if (!editor.closePicker()) {
            finishEditing();
        }
        return true;
    }

    void finishEditing() {
        if (editor == null) {
            return;
        }
        endDrag();
        select(null);
        PadEditor closing = editor;
        editor = null;
        closing.remove();
        notifyListener();
    }

    private void sendKey(int code, boolean down) {
        if (PadKeys.isMouse(code)) {
            host.onPadMouseButton((byte) (code - PadKeys.MOUSE_BASE), down);
        } else {
            host.onPadKey(code, down);
        }
    }

    private void sendWheel(int code) {
        host.onPadWheel(code == PadKeys.CODE_WHEEL_UP ? 1 : -1);
    }

    private void stopWheel() {
        wheelView = null;
        parent.removeCallbacks(wheelTask);
    }

    private void build() {
        releaseAll();
        selected = null;
        for (PadControlView v : views) {
            parent.removeView(v);
        }
        views.clear();
        for (PadControl c : layout.controls) {
            views.add(createView(c));
        }
        fitNow();
        if (editor != null) {
            editor.refresh();
        }
    }

    private PadControlView createView(PadControl control) {
        PadControlView v = new PadControlView(activity, this, control);
        v.setVisibility(isVisible() ? View.VISIBLE : View.GONE);
        parent.addView(v, new FrameLayout.LayoutParams(0, 0, Gravity.TOP | Gravity.LEFT));
        return v;
    }

    private void raiseViews() {
        for (PadControlView v : views) {
            v.bringToFront();
        }
        if (editor != null) {
            editor.raise();
        }
    }

    void requestFit() {
        parent.removeCallbacks(fitTask);
        parent.post(fitTask);
    }

    private void fitIfChanged() {
        if (fit == null) {
            return;
        }
        readInsets(newInsets);
        if (parent.getWidth() != fitWidth || parent.getHeight() != fitHeight || !newInsets.equals(insets)) {
            releaseAll();
            fitNow();
            if (editor != null) {
                editor.onResized();
            }
        }
    }

    private void readInsets(Rect out) {
        out.setEmpty();
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            return;
        }
        WindowInsets root = parent.getRootWindowInsets();
        DisplayCutout cutout = root != null ? root.getDisplayCutout() : null;
        if (cutout == null) {
            return;
        }
        View window = parent.getRootView();
        parent.getLocationInWindow(location);
        out.left = Math.max(0, cutout.getSafeInsetLeft() - location[0]);
        out.top = Math.max(0, cutout.getSafeInsetTop() - location[1]);
        out.right = Math.max(0, cutout.getSafeInsetRight()
                - (window.getWidth() - location[0] - parent.getWidth()));
        out.bottom = Math.max(0, cutout.getSafeInsetBottom()
                - (window.getHeight() - location[1] - parent.getHeight()));
    }

    private void fitNow() {
        readInsets(insets);
        fitWidth = parent.getWidth();
        fitHeight = parent.getHeight();
        fit = new PadFit(layout, (fitWidth - insets.left - insets.right) / density,
                (fitHeight - insets.top - insets.bottom) / density);
        applyFit();
    }

    private void applyFit() {
        for (int i = 0; i < views.size(); i++) {
            applyFit(i);
        }
    }

    private void applyFit(int i) {
        PadControlView v = views.get(i);
        v.setGeometry(insets.left + fit.x[i] * density, insets.top + fit.y[i] * density,
                v.control.size * fit.scale * density / 2);
        int size = v.viewSize();
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) v.getLayoutParams();
        if (lp.width != size) {
            lp.width = size;
            lp.height = size;
            v.setLayoutParams(lp);
        }
    }

    private static float edgeDistance(PadControlView v, float x, float y) {
        float dx = x - v.centerX;
        float dy = y - v.centerY;
        return (float) Math.sqrt(dx * dx + dy * dy) - v.radius;
    }

    private PadControlView nearest(float x, float y, PadControlView except) {
        PadControlView best = null;
        float bestEdge = PadControlView.TOUCH_MARGIN * density;
        for (int i = 0; i < views.size(); i++) {
            PadControlView v = views.get(i);
            if (v == except || except != null && !pairs(v)) {
                continue;
            }
            float edge = edgeDistance(v, x, y);
            if (edge <= bestEdge) {
                bestEdge = edge;
                best = v;
            }
        }
        return best;
    }

    private static boolean pairs(PadControlView v) {
        return !v.control.isStick() && !PadKeys.isWheel(v.control.code);
    }

    boolean pointerDown(PadControlView view, int id, float x, float y) {
        if (id < 0 || id >= MAX_POINTERS || !isVisible()) {
            return false;
        }
        releasePointer(id);
        PadControlView hit = nearest(x, y, null);
        if (hit == null) {
            return false;
        }
        owner[id] = view;
        lastX[id] = x;
        lastY[id] = y;
        if (editor != null) {
            beginDrag(hit, id, x, y);
            return true;
        }
        first[id] = hit;
        hit.tick();
        if (hit.control.isStick()) {
            hit.fingers++;
            sector[id] = StickLogic.NONE;
            moveStick(hit, id, x, y);
            return true;
        }
        if (pairs(hit)) {
            PadControlView other = nearest(x, y, hit);
            if (other != null && edgeDistance(other, x, y) - edgeDistance(hit, x, y) <= BETWEEN * density) {
                second[id] = other;
            }
        }
        aiming[id] = hit.control.look || second[id] != null && second[id].control.look;
        resting[id] = !PadKeys.isMouse(hit.control.code)
                && (second[id] == null || !PadKeys.isMouse(second[id].control.code));
        press(hit);
        if (second[id] != null) {
            press(second[id]);
        }
        return true;
    }

    void pointerAim(PadControlView view, int id, float x, float y) {
        if (id < 0 || id >= MAX_POINTERS || editor != null || !isVisible()) {
            return;
        }
        owner[id] = view;
        aiming[id] = true;
        lastX[id] = x;
        lastY[id] = y;
    }

    void pointerMove(PadControlView view, int id, float x, float y) {
        if (id < 0 || id >= MAX_POINTERS || owner[id] != view) {
            return;
        }
        float dx = x - lastX[id];
        float dy = y - lastY[id];
        if (dx == 0 && dy == 0) {
            return;
        }
        if (editor == null && aiming[id] && resting[id]) {
            float slop = LOOK_SLOP * density;
            if (dx * dx + dy * dy < slop * slop) {
                return;
            }
            resting[id] = false;
            lastX[id] = x;
            lastY[id] = y;
            return;
        }
        lastX[id] = x;
        lastY[id] = y;
        if (editor != null) {
            if (dragged != null && dragPointer == id) {
                drag(x, y);
            }
        } else if (aiming[id]) {
            host.onPadLook(dx, dy);
        } else if (first[id] != null && first[id].control.isStick()) {
            moveStick(first[id], id, x, y);
        }
    }

    void pointerUp(PadControlView view, int id) {
        if (id >= 0 && id < MAX_POINTERS && owner[id] == view) {
            releasePointer(id);
        }
    }

    void dropPointers(PadControlView view) {
        for (int i = 0; i < MAX_POINTERS; i++) {
            if (owner[i] == view) {
                releasePointer(i);
            }
        }
    }

    private void forget(int id) {
        owner[id] = null;
        first[id] = null;
        second[id] = null;
        aiming[id] = false;
        resting[id] = false;
        sector[id] = StickLogic.NONE;
    }

    private void releasePointer(int id) {
        if (owner[id] == null) {
            return;
        }
        PadControlView a = first[id];
        PadControlView b = second[id];
        int held = StickLogic.mask(sector[id]);
        forget(id);
        if (dragged != null && dragPointer == id) {
            endDrag();
        }
        if (a == null) {
            return;
        }
        if (a.control.isStick()) {
            a.fingers--;
            changeStickKeys(held, 0);
            a.stickMask = stickMask(a);
            if (a.fingers == 0) {
                a.setKnob(0, 0);
            }
            a.invalidate();
        } else {
            lift(a);
            if (b != null) {
                lift(b);
            }
        }
    }

    private void press(PadControlView v) {
        v.invalidate();
        if (v.fingers++ > 0) {
            return;
        }
        int code = v.control.code;
        if (PadKeys.isWheel(code)) {
            sendWheel(code);
            stopWheel();
            wheelView = v;
            parent.postDelayed(wheelTask, WHEEL_DELAY);
        } else if (!v.control.toggle) {
            keys.press(code);
        } else if (v.latched) {
            v.latched = false;
            keys.release(code);
        } else {
            v.latched = true;
            keys.press(code);
        }
    }

    private void lift(PadControlView v) {
        v.invalidate();
        if (v.fingers == 0 || --v.fingers > 0) {
            return;
        }
        if (wheelView == v) {
            stopWheel();
        } else if (!v.control.toggle && !PadKeys.isWheel(v.control.code)) {
            keys.release(v.control.code);
        }
    }

    private void moveStick(PadControlView v, int id, float x, float y) {
        float dx = x - v.centerX;
        float dy = y - v.centerY;
        int before = sector[id];
        int now = StickLogic.sector(dx, dy, v.radius, before);
        if (now != before) {
            sector[id] = now;
            changeStickKeys(StickLogic.mask(before), StickLogic.mask(now));
            v.stickMask = stickMask(v);
        }
        v.setKnob(dx, dy);
    }

    private int stickMask(PadControlView v) {
        int mask = 0;
        for (int i = 0; i < MAX_POINTERS; i++) {
            if (first[i] == v) {
                mask |= StickLogic.mask(sector[i]);
            }
        }
        return mask;
    }

    private void changeStickKeys(int before, int now) {
        for (int i = 0; i < STICK_KEYS.length; i++) {
            if ((now & ~before & 1 << i) != 0) {
                keys.press(STICK_KEYS[i]);
            }
        }
        for (int i = 0; i < STICK_KEYS.length; i++) {
            if ((before & ~now & 1 << i) != 0) {
                keys.release(STICK_KEYS[i]);
            }
        }
    }

    private void beginDrag(PadControlView v, int id, float x, float y) {
        if (dragged != null) {
            return;
        }
        editor.closePicker();
        select(v);
        dragged = v;
        dragPointer = id;
        dragMoved = false;
        dragStartX = x;
        dragStartY = y;
        dragOffsetX = v.centerX - x;
        dragOffsetY = v.centerY - y;
    }

    private void drag(float x, float y) {
        float slop = 6 * density;
        if (!dragMoved) {
            if (Math.abs(x - dragStartX) < slop && Math.abs(y - dragStartY) < slop) {
                return;
            }
            dragMoved = true;
            editor.setDimmed(true);
        }
        int i = views.indexOf(dragged);
        fit.moveTo(i, (x + dragOffsetX - insets.left) / density, (y + dragOffsetY - insets.top) / density);
        applyFit(i);
    }

    private void endDrag() {
        if (dragged == null) {
            return;
        }
        dragged = null;
        if (dragMoved) {
            dragMoved = false;
            save();
            if (editor != null) {
                editor.setDimmed(false);
                editor.place();
            }
        }
    }

    private void save() {
        fit.commit();
        persist();
    }

    private void persist() {
        prefs.edit().putString(PREF_LOADOUTS, loadouts.toJson()).apply();
    }

    String loadoutName() {
        return loadouts.current().name;
    }

    void select(PadControlView v) {
        if (selected == v) {
            return;
        }
        if (selected != null) {
            selected.setPicked(false);
        }
        selected = v;
        if (v != null) {
            v.setPicked(true);
        }
        if (editor != null) {
            editor.refresh();
        }
    }

    PadControl selectedControl() {
        return selected == null ? null : selected.control;
    }

    List<PadControlView> controlViews() {
        return views;
    }

    Rect safeInsets() {
        return insets;
    }

    boolean hasStick() {
        return layout.hasStick();
    }

    boolean canAdd() {
        return layout.controls.size() < PadLayout.MAX_CONTROLS;
    }

    void addControl(String key) {
        if (!canAdd()) {
            return;
        }
        endDrag();
        fit.commit();
        boolean stick = PadKeys.STICK.equals(key);
        PadControl c = new PadControl(key, null, false, stick ? NEW_STICK_SIZE : NEW_BUTTON_SIZE,
                false, (fitWidth - insets.left - insets.right) / density / 2 / fit.scale,
                false, (fitHeight - insets.top - insets.bottom) / density / 2 / fit.scale);
        layout.controls.add(c);
        views.add(createView(c));
        fitNow();
        fit.moveToFreeSpot(views.size() - 1);
        applyFit();
        save();
        raiseViews();
        select(views.get(views.size() - 1));
        editor.place();
    }

    void removeSelected() {
        int i = views.indexOf(selected);
        if (i < 0) {
            return;
        }
        endDrag();
        fit.commit();
        parent.removeView(views.remove(i));
        layout.controls.remove(i);
        select(null);
        fitNow();
        save();
    }

    void resizeSelected(int direction) {
        int i = views.indexOf(selected);
        if (i < 0) {
            return;
        }
        endDrag();
        fit.commit();
        selected.control.setSize(selected.control.size + direction * SIZE_STEP);
        fitNow();
        save();
        editor.refresh();
        editor.place();
    }

    void toggleSelectedMode() {
        if (selected == null || !selected.control.canToggle()) {
            return;
        }
        selected.control.toggle = !selected.control.toggle;
        selected.invalidate();
        save();
        editor.refresh();
    }

    void toggleSelectedLook() {
        if (selected == null || !selected.control.canLook()) {
            return;
        }
        selected.control.look = !selected.control.look;
        save();
        editor.refresh();
    }

    void changeSelectedKey(String key) {
        int i = views.indexOf(selected);
        if (i < 0 || selected.control.isStick() || PadKeys.STICK.equals(key)) {
            return;
        }
        endDrag();
        fit.commit();
        PadControl changed = selected.control.withKey(key);
        select(null);
        parent.removeView(views.get(i));
        layout.controls.set(i, changed);
        views.set(i, createView(changed));
        applyFit(i);
        save();
        raiseViews();
        select(views.get(i));
    }

    void resetLayout() {
        endDrag();
        layout = PadPresets.layout(loadouts.current().base);
        loadouts.current().layout = layout;
        persist();
        build();
        raiseViews();
        editor.place();
    }
}
