package com.limelight.ui.keys;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Insets;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.DisplayCutout;
import android.view.Gravity;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.RoundedCorner;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.WindowInsets;
import android.view.inputmethod.InputMethodManager;
import android.widget.FrameLayout;
import android.widget.ImageView;

import com.limelight.R;

import java.util.ArrayList;
import java.util.List;

public class FloatingKeysController implements KeysPanelView.Callbacks {
    private static final String PREFS_NAME = "FloatingKeys";
    private static final String PREF_BUTTON_FX = "button_fx";
    private static final String PREF_BUTTON_FY = "button_fy";
    private static final String PREF_DOCK_TOP = "dock_top";
    private static final int MAX_PANEL_DP = 720;
    private static final int BUTTON_DP = 48;
    private static final long KEYBOARD_GONE_MS = 150;

    private final Activity activity;
    private final View streamView;
    private final SharedPreferences prefs;
    private final KeySender sender;
    private final View overlay;
    private final ImageView button;
    private final KeysPanelView panel;
    private final float density;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private PanelActions actions;
    private boolean connected;
    private boolean hidden;
    private boolean panelOpen;
    private boolean dockTop;
    private boolean typeRequested;
    private boolean keysRequested;
    private int imeBottom;
    private int coveredBottom;
    private boolean buttonDragging;
    private final Rect safeInsets = new Rect();

    private final Runnable layoutTask = new Runnable() {
        @Override
        public void run() {
            updateImeOverlap();
            layoutOverlayChildren();
        }
    };
    private final Runnable showKeyboard = new Runnable() {
        @Override
        public void run() {
            InputMethodManager imm = inputMethodManager();
            if (panelOpen && typeRequested && imm != null) {
                imm.showSoftInput(panel.getInput(), 0);
            }
        }
    };
    private final Runnable keyboardGone = new Runnable() {
        @Override
        public void run() {
            if (imeBottom == 0 && panelOpen) {
                stopTyping();
            }
        }
    };

    private static final class MainScheduler implements KeySender.Scheduler {
        private final Handler handler = new Handler(Looper.getMainLooper());

        @Override
        public void schedule(Runnable task, long delayMs) {
            handler.postDelayed(task, delayMs);
        }

        @Override
        public void cancel(Runnable task) {
            handler.removeCallbacks(task);
        }
    }

    public FloatingKeysController(Activity activity, View streamView, KeySender.Host host) {
        this.activity = activity;
        this.streamView = streamView;
        this.density = activity.getResources().getDisplayMetrics().density;
        this.prefs = activity.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        this.dockTop = prefs.getBoolean(PREF_DOCK_TOP, false);
        KeySender.Scheduler scheduler = new MainScheduler();
        ModifierUse use = new ModifierUse(host);
        this.sender = new KeySender(use, scheduler);

        overlay = new View(activity) {
            @Override
            public boolean dispatchTouchEvent(MotionEvent event) {
                if (panelOpen && event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                    panel.forgetSentText();
                }
                return false;
            }
        };
        overlay.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);

        panel = new KeysPanelView(activity, sender, scheduler, use, prefs, this);
        panel.setVisibility(View.GONE);

        button = new ImageView(activity);
        button.setImageResource(R.drawable.ic_floating_keys);
        button.setContentDescription("Keys");
        button.setPadding(dp(12), dp(12), dp(12), dp(12));
        button.setScaleType(ImageView.ScaleType.FIT_CENTER);
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        bg.setColor(0xA60E1630);
        bg.setStroke(dp(1), 0x80FFFFFF);
        button.setBackground(bg);
        button.setClickable(true);
        button.setVisibility(View.GONE);
        button.setOnTouchListener(new DragListener());
        button.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                togglePanel();
            }
        });

        overlay.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override
            public void onLayoutChange(View v, int l, int t, int r, int b, int ol, int ot, int or, int ob) {
                if (r - l != or - ol || b - t != ob - ot) {
                    handler.post(layoutTask);
                }
            }
        });
        panel.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override
            public void onLayoutChange(View v, int l, int t, int r, int b, int ol, int ot, int or, int ob) {
                positionPanel();
            }
        });
        overlay.getViewTreeObserver().addOnGlobalLayoutListener(new ViewTreeObserver.OnGlobalLayoutListener() {
            @Override
            public void onGlobalLayout() {
                updateImeOverlap();
            }
        });
        overlay.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override
            public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !panel.isNaming()) {
                    setImeBottom(Math.max(insetImeOverlap(insets), geometricImeOverlap()));
                }
                handler.post(layoutTask);
                return v.onApplyWindowInsets(insets);
            }
        });

        ViewGroup content = activity.findViewById(android.R.id.content);
        content.setMotionEventSplittingEnabled(true);
        addLayer(content, overlay, 40, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        addLayer(content, panel, 41, dp(420), ViewGroup.LayoutParams.WRAP_CONTENT);
        addLayer(content, button, 42, dp(BUTTON_DP), dp(BUTTON_DP));
    }

    private void addLayer(ViewGroup content, View view, int elevationDp, int width, int height) {
        view.setOutlineProvider(null);
        view.setElevation(dp(elevationDp));
        content.addView(view, new FrameLayout.LayoutParams(width, height, Gravity.TOP | Gravity.LEFT));
    }

    private int dp(int v) {
        return Math.round(v * density);
    }

    public void setClipboardPaster(KeySender.ClipboardPaster paster) {
        sender.setClipboardPaster(paster);
    }

    public void setActions(PanelActions newActions) {
        actions = newActions;
        panel.setActions(newActions);
        if (newActions != null && coveredBottom != 0) {
            newActions.onPanelAreaChanged(coveredBottom);
        }
    }

    public void refreshActions() {
        panel.refreshActions();
    }

    public boolean isPanelOpen() {
        return panelOpen;
    }

    public KeySender getSender() {
        return sender;
    }

    KeysPanelView getPanel() {
        return panel;
    }

    View getButton() {
        return button;
    }

    public void onConnected() {
        connected = true;
        updateButtonVisibility(true);
        layoutOverlayChildren();
    }

    public void onDisconnected() {
        panel.cancelTouches();
        sender.releaseAll();
        closePanel();
        connected = false;
        updateButtonVisibility(true);
        excludeFromGestures(button.getX(), button.getY());
        sender.shutdown(300);
    }

    public void setHidden(boolean hidden) {
        this.hidden = hidden;
        if (hidden) {
            panel.cancelTouches();
        }
        panel.setVisibility(panelOpen && !hidden ? View.VISIBLE : View.GONE);
        updateButtonVisibility(true);
        layoutOverlayChildren();
        reportCovered();
    }

    private void updateButtonVisibility(boolean fits) {
        button.setVisibility(!connected || hidden ? View.GONE : fits ? View.VISIBLE : View.INVISIBLE);
    }

    public void onPause() {
        panel.cancelTouches();
        sender.releaseAll();
        closePanel();
    }

    public boolean handleBack(KeyEvent event) {
        if (!panelOpen || event.getKeyCode() != KeyEvent.KEYCODE_BACK || isPointerOrGamepadBack(event)) {
            return false;
        }
        if (event.getAction() == KeyEvent.ACTION_UP && !panel.goBack()) {
            closePanel();
        }
        return true;
    }

    private static boolean isPointerOrGamepadBack(KeyEvent event) {
        if ((event.getFlags() & KeyEvent.FLAG_VIRTUAL_HARD_KEY) != 0) {
            return false;
        }
        int source = event.getSource();
        if (source == InputDevice.SOURCE_MOUSE || source == InputDevice.SOURCE_MOUSE_RELATIVE) {
            return true;
        }
        InputDevice device = event.getDevice();
        return device != null
                && ((device.getSources() & InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD
                || device.getMotionRange(MotionEvent.AXIS_X, InputDevice.SOURCE_JOYSTICK) != null);
    }

    @Override
    public void onCloseRequested() {
        closePanel();
    }

    @Override
    public void onTypeRequested() {
        if (!panelOpen) {
            return;
        }
        typeRequested = true;
        keysRequested = false;
        layoutOverlayChildren();
        panel.getInput().requestFocus();
        handler.removeCallbacks(showKeyboard);
        handler.post(showKeyboard);
    }

    @Override
    public void onKeysRequested() {
        hideKeyboard();
        if (imeBottom == 0) {
            stopTyping();
        } else {
            keysRequested = true;
        }
    }

    @Override
    public void onDockRequested(boolean top) {
        dockTop = top;
        prefs.edit().putBoolean(PREF_DOCK_TOP, top).apply();
        layoutOverlayChildren();
    }

    @Override
    public void onReleaseRequested() {
        panel.cancelTouches();
        panel.forgetSentText();
        sender.releaseHeld();
    }

    @Override
    public void onShapeChanged() {
        layoutOverlayChildren();
    }

    private void stopTyping() {
        typeRequested = false;
        keysRequested = false;
        focusStream();
        layoutOverlayChildren();
    }

    private void focusStream() {
        panel.getInput().clearFocus();
        if (!streamView.hasFocus()) {
            streamView.requestFocus();
        }
    }

    private InputMethodManager inputMethodManager() {
        return (InputMethodManager) activity.getSystemService(Context.INPUT_METHOD_SERVICE);
    }

    private void hideKeyboard() {
        handler.removeCallbacks(showKeyboard);
        InputMethodManager imm = inputMethodManager();
        if (imm != null) {
            imm.hideSoftInputFromWindow(overlay.getWindowToken(), 0);
        }
    }

    private void togglePanel() {
        if (panelOpen) {
            closePanel();
        } else if (connected) {
            openPanel();
        }
    }

    private void openPanel() {
        if (actions != null) {
            actions.onPanelOpened();
        }
        panelOpen = true;
        typeRequested = false;
        keysRequested = false;
        panel.refreshActions();
        panel.setVisibility(hidden ? View.GONE : View.VISIBLE);
        updateImeOverlap();
        layoutOverlayChildren();
        overlay.requestApplyInsets();
    }

    private void closePanel() {
        boolean wasOpen = panelOpen;
        panel.cancelTouches();
        sender.releaseHeld();
        panelOpen = false;
        typeRequested = false;
        keysRequested = false;
        panel.setVisibility(View.GONE);
        if (wasOpen) {
            hideKeyboard();
        }
        panel.onClosed();
        focusStream();
        layoutOverlayChildren();
        reportCovered();
        handler.postDelayed(layoutTask, 300);
    }

    private int overlayWidth() {
        return overlay.getWidth();
    }

    private int overlayHeight() {
        return overlay.getHeight();
    }

    private void layoutOverlayChildren() {
        if (overlayWidth() <= 0 || overlayHeight() <= 0) {
            return;
        }
        updateSafeInsets();
        if (panelOpen) {
            int width = Math.min(overlayWidth() - safeInsets.left - safeInsets.right, dp(MAX_PANEL_DP));
            ViewGroup.LayoutParams lp = panel.getLayoutParams();
            if (lp.width != width) {
                lp.width = width;
                panel.setLayoutParams(lp);
            }
            panel.arrange(width, lowestVisible() - safeInsets.top, typeRequested || imeBottom > 0,
                    dockTop, cornerPadding(panelX(width)));
            if (!panel.isLayoutRequested()) {
                positionPanel();
            }
        }
        positionButton();
    }

    private int lowestVisible() {
        return overlayHeight() - Math.max(imeBottom, safeInsets.bottom);
    }

    private float panelX(int width) {
        return safeInsets.left + (overlayWidth() - safeInsets.left - safeInsets.right - width) / 2f;
    }

    private void updateSafeInsets() {
        safeInsets.setEmpty();
        WindowInsets root = Build.VERSION.SDK_INT >= Build.VERSION_CODES.M ? overlay.getRootWindowInsets() : null;
        if (root == null) {
            return;
        }
        Rect edges = new Rect();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Insets bars = root.getInsets(WindowInsets.Type.navigationBars());
            edges.set(bars.left, 0, bars.right, bars.bottom);
        } else {
            int bottom = root.getSystemWindowInsetBottom();
            edges.set(root.getSystemWindowInsetLeft(), 0, root.getSystemWindowInsetRight(),
                    bottom <= dp(64) ? bottom : 0);
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            DisplayCutout cutout = root.getDisplayCutout();
            if (cutout != null) {
                edges.set(Math.max(edges.left, cutout.getSafeInsetLeft()), cutout.getSafeInsetTop(),
                        Math.max(edges.right, cutout.getSafeInsetRight()),
                        Math.max(edges.bottom, cutout.getSafeInsetBottom()));
            }
        }
        Rect margins = windowMargins();
        safeInsets.set(Math.max(0, edges.left - margins.left), Math.max(0, edges.top - margins.top),
                Math.max(0, edges.right - margins.right), Math.max(0, edges.bottom - margins.bottom));
    }

    private Rect windowMargins() {
        int[] at = new int[2];
        overlay.getLocationInWindow(at);
        View root = overlay.getRootView();
        return new Rect(at[0], at[1], Math.max(0, root.getWidth() - at[0] - overlay.getWidth()),
                Math.max(0, root.getHeight() - at[1] - overlay.getHeight()));
    }

    private int cornerPadding(float x) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || (!dockTop && imeBottom > 0)) {
            return 0;
        }
        WindowInsets root = overlay.getRootWindowInsets();
        RoundedCorner corner = root == null ? null : root.getRoundedCorner(
                dockTop ? RoundedCorner.POSITION_TOP_LEFT : RoundedCorner.POSITION_BOTTOM_LEFT);
        int edge = dockTop ? safeInsets.top : safeInsets.bottom;
        if (corner == null || edge > 0 || x >= corner.getRadius()) {
            return 0;
        }
        return Math.min(dp(10), Math.round(corner.getRadius() * 0.3f));
    }

    private float buttonX(float x) {
        return PanelGeometry.within(x, dp(BUTTON_DP), overlayWidth(), safeInsets.left, safeInsets.right, dp(4));
    }

    private float buttonY(float y) {
        return PanelGeometry.within(y, dp(BUTTON_DP), overlayHeight(), safeInsets.top, safeInsets.bottom, dp(4));
    }

    private void positionButton() {
        int bw = dp(BUTTON_DP);
        float fx = prefs.getFloat(PREF_BUTTON_FX, 1f);
        float fy = prefs.getFloat(PREF_BUTTON_FY, 0.35f);
        float x = buttonX(fx * Math.max(0, overlayWidth() - bw));
        float y = clearOfPanel(x, buttonY(fy * Math.max(0, overlayHeight() - bw)));
        updateButtonVisibility(y >= 0);
        if (buttonDragging || y < 0) {
            return;
        }
        button.setX(x);
        button.setY(y);
        excludeFromGestures(x, y);
    }

    private float clearOfPanel(float x, float y) {
        int size = dp(BUTTON_DP);
        float free = Math.min(y, Math.max(safeInsets.top, lowestVisible() - size));
        if (!panelOpen || x + size <= panel.getX() || x >= panel.getX() + panel.getWidth()) {
            return free;
        }
        return PanelGeometry.besidePanel(free, size, dockTop, panel.getY(), panel.getY() + panel.getHeight(),
                safeInsets.top, lowestVisible(), dp(4));
    }

    private void excludeFromGestures(float x, float y) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            List<Rect> rects = new ArrayList<>();
            if (connected) {
                rects.add(new Rect((int) x, (int) y, (int) x + dp(BUTTON_DP), (int) y + dp(BUTTON_DP)));
            }
            overlay.setSystemGestureExclusionRects(rects);
        }
    }

    private void positionPanel() {
        if (!panelOpen || overlayWidth() <= 0) {
            return;
        }
        panel.setX(panelX(panel.getWidth()));
        panel.setY(PanelGeometry.dockedY(dockTop, panel.getHeight(), overlayHeight(),
                safeInsets.top, safeInsets.bottom, imeBottom));
        positionButton();
        reportCovered();
    }

    private void reportCovered() {
        int covered = imeBottom;
        if (panelOpen && !dockTop) {
            covered = Math.max(covered, overlayHeight() - Math.round(panel.getY()));
        }
        if (hidden) {
            covered = 0;
        }
        if (covered != coveredBottom) {
            coveredBottom = covered;
            if (actions != null) {
                actions.onPanelAreaChanged(covered);
            }
        }
    }

    private void snapButton() {
        int bw = dp(BUTTON_DP);
        float maxX = Math.max(0, overlayWidth() - bw);
        boolean right = button.getX() + bw / 2f >= overlayWidth() / 2f;
        float targetX = buttonX(right ? maxX : 0);
        button.animate().x(targetX).setDuration(140).start();
        excludeFromGestures(targetX, button.getY());
        float ry = Math.max(1, overlayHeight() - bw);
        prefs.edit()
                .putFloat(PREF_BUTTON_FX, right ? 1f : 0f)
                .putFloat(PREF_BUTTON_FY, PanelGeometry.clamp(button.getY() / ry, 0f, 1f))
                .apply();
    }

    private int geometricImeOverlap() {
        if (overlay.getWidth() <= 0) {
            return 0;
        }
        Rect visible = new Rect();
        overlay.getWindowVisibleDisplayFrame(visible);
        int[] loc = new int[2];
        overlay.getLocationOnScreen(loc);
        int overlap = loc[1] + overlay.getHeight() - visible.bottom;
        return overlap > dp(80) ? overlap : 0;
    }

    private int insetImeOverlap(WindowInsets insets) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R || insets == null
                || !insets.isVisible(WindowInsets.Type.ime())) {
            return 0;
        }
        return Math.max(0, insets.getInsets(WindowInsets.Type.ime()).bottom - windowMargins().bottom);
    }

    int measureImeOverlap() {
        int overlap = geometricImeOverlap();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            overlap = Math.max(overlap, insetImeOverlap(overlay.getRootWindowInsets()));
        }
        return overlap;
    }

    void updateImeOverlap() {
        if (overlayWidth() > 0 && !panel.isNaming()) {
            setImeBottom(measureImeOverlap());
        }
    }

    private void setImeBottom(int value) {
        if (value == imeBottom) {
            return;
        }
        imeBottom = value;
        handler.removeCallbacks(keyboardGone);
        if (value == 0 && panelOpen) {
            if (keysRequested) {
                stopTyping();
                return;
            }
            typeRequested = true;
            handler.postDelayed(keyboardGone, KEYBOARD_GONE_MS);
        }
        layoutOverlayChildren();
        if (!panelOpen) {
            reportCovered();
        }
    }

    private final class DragListener implements View.OnTouchListener {
        private final int slop = ViewConfiguration.get(activity).getScaledTouchSlop();
        private float downRawX;
        private float downRawY;
        private float startX;
        private float startY;
        private int pointerId = -1;

        @Override
        public boolean onTouch(View v, MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    pointerId = e.getPointerId(0);
                    downRawX = e.getRawX();
                    downRawY = e.getRawY();
                    startX = button.getX();
                    startY = button.getY();
                    buttonDragging = false;
                    button.animate().cancel();
                    v.setPressed(true);
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (e.getPointerId(0) == pointerId) {
                        drag(e.getRawX() - downRawX, e.getRawY() - downRawY);
                    }
                    return true;
                case MotionEvent.ACTION_POINTER_UP:
                    if (e.getPointerId(e.getActionIndex()) == pointerId) {
                        finish(true);
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                    finish(true);
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    finish(false);
                    return true;
                default:
                    return true;
            }
        }

        private void drag(float dx, float dy) {
            if (!buttonDragging && Math.hypot(dx, dy) > slop) {
                buttonDragging = true;
            }
            if (!buttonDragging) {
                return;
            }
            float x = buttonX(startX + dx);
            float y = clearOfPanel(x, buttonY(startY + dy));
            if (y >= 0) {
                button.setX(x);
                button.setY(y);
            }
        }

        private void finish(boolean tapAllowed) {
            if (pointerId < 0) {
                return;
            }
            pointerId = -1;
            button.setPressed(false);
            if (buttonDragging) {
                buttonDragging = false;
                snapButton();
            } else if (tapAllowed) {
                button.performClick();
            }
        }
    }
}
