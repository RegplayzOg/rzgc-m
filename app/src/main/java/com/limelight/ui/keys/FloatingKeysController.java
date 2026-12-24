package com.limelight.ui.keys;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.DisplayCutout;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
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
    private static final String PREF_PANEL_FX = "panel_fx";
    private static final String PREF_PANEL_FY = "panel_fy";

    private final Activity activity;
    private final View streamView;
    private final SharedPreferences prefs;
    private final KeySender sender;
    private final FrameLayout overlay;
    private final ImageView button;
    private final KeysPanelView panel;
    private final float density;

    private boolean connected;
    private boolean panelOpen;
    private int imeBottom;
    private final Rect safeInsets = new Rect();
    private boolean panelDragged;
    private float dragX;
    private float dragY;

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
        KeySender.Scheduler scheduler = new MainScheduler();
        this.sender = new KeySender(host, scheduler);

        overlay = new FrameLayout(activity) {
            @Override
            public boolean dispatchTouchEvent(MotionEvent event) {
                boolean handled = super.dispatchTouchEvent(event);
                if (!handled && panelOpen && event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                    panel.forgetSentText();
                }
                return handled;
            }
        };
        overlay.setClipChildren(false);
        overlay.setElevation(dp(16));

        panel = new KeysPanelView(activity, sender, scheduler, prefs, this);
        panel.setVisibility(View.GONE);
        overlay.addView(panel, new FrameLayout.LayoutParams(dp(420), ViewGroup.LayoutParams.WRAP_CONTENT));

        button = new ImageView(activity);
        button.setImageResource(R.drawable.ic_floating_keys);
        button.setContentDescription("Keys");
        button.setPadding(dp(12), dp(12), dp(12), dp(12));
        button.setScaleType(ImageView.ScaleType.FIT_CENTER);
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        bg.setColor(0xA6181C23);
        bg.setStroke(dp(1), 0x80FFFFFF);
        button.setBackground(bg);
        button.setClickable(true);
        button.setVisibility(View.GONE);
        overlay.addView(button, new FrameLayout.LayoutParams(dp(48), dp(48)));

        button.setOnTouchListener(new DragListener(button, new Runnable() {
            @Override
            public void run() {
                togglePanel();
            }
        }, new Runnable() {
            @Override
            public void run() {
                snapButton();
            }
        }));
        panel.getDragHandle().setOnTouchListener(new DragListener(panel, null, new Runnable() {
            @Override
            public void run() {
                savePanelPosition();
            }
        }));

        overlay.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override
            public void onLayoutChange(View v, int l, int t, int r, int b, int ol, int ot, int or, int ob) {
                if (r - l != or - ol || b - t != ob - ot) {
                    layoutOverlayChildren();
                }
            }
        });
        panel.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override
            public void onLayoutChange(View v, int l, int t, int r, int b, int ol, int ot, int or, int ob) {
                if (r - l != or - ol || b - t != ob - ot) {
                    positionPanel();
                }
            }
        });
        overlay.getViewTreeObserver().addOnGlobalLayoutListener(new ViewTreeObserver.OnGlobalLayoutListener() {
            @Override
            public void onGlobalLayout() {
                updateImeOverlap();
            }
        });
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            overlay.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
                @Override
                public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        int bottom = insets.isVisible(WindowInsets.Type.ime())
                                ? insets.getInsets(WindowInsets.Type.ime()).bottom : 0;
                        setImeBottom(Math.max(bottom, geometricImeOverlap()));
                    }
                    overlay.post(new Runnable() {
                        @Override
                        public void run() {
                            layoutOverlayChildren();
                        }
                    });
                    return v.onApplyWindowInsets(insets);
                }
            });
        }

        ViewGroup content = activity.findViewById(android.R.id.content);
        content.addView(overlay, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private int dp(int v) {
        return Math.round(v * density);
    }

    public void setClipboardPaster(KeySender.ClipboardPaster paster) {
        sender.setClipboardPaster(paster);
    }

    public void onConnected() {
        connected = true;
        button.setVisibility(View.VISIBLE);
        layoutOverlayChildren();
    }

    public void onDisconnected() {
        sender.releaseAll();
        closePanel();
        connected = false;
        button.setVisibility(View.GONE);
        updateGestureExclusion();
        sender.shutdown(300);
    }

    public void setHidden(boolean hidden) {
        overlay.setVisibility(hidden ? View.GONE : View.VISIBLE);
    }

    public void onPause() {
        sender.releaseAll();
        closePanel();
    }

    public boolean handleBack(KeyEvent event) {
        if (!panelOpen || event.getKeyCode() != KeyEvent.KEYCODE_BACK || isPointerOrGamepadBack(event)) {
            return false;
        }
        if (event.getAction() == KeyEvent.ACTION_UP) {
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

    private void togglePanel() {
        if (panelOpen) {
            closePanel();
        } else if (connected) {
            openPanel();
        }
    }

    private void openPanel() {
        panelOpen = true;
        panel.setVisibility(View.VISIBLE);
        layoutOverlayChildren();
        panel.bringToFront();
        button.bringToFront();
        overlay.requestApplyInsets();
    }

    private void closePanel() {
        sender.releaseAll();
        boolean wasOpen = panelOpen;
        panelOpen = false;
        panel.setVisibility(View.GONE);
        if (wasOpen) {
            InputMethodManager imm = (InputMethodManager) activity.getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) {
                imm.hideSoftInputFromWindow(panel.getInput().getWindowToken(), 0);
            }
        }
        panel.onClosed();
        panel.getInput().clearFocus();
        if (!streamView.hasFocus()) {
            streamView.requestFocus();
        }
        setImeBottom(0);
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
        positionButton();
        if (panelOpen) {
            int width = Math.min(overlayWidth() - safeInsets.left - safeInsets.right - dp(16), dp(520));
            ViewGroup.LayoutParams lp = panel.getLayoutParams();
            if (lp.width != width) {
                lp.width = width;
                panel.setLayoutParams(lp);
            }
            updatePanelHeightLimit();
            positionPanel();
        }
    }

    private void updatePanelHeightLimit() {
        panel.setMaxContentHeight(overlayHeight() - safeInsets.top
                - Math.max(imeBottom, safeInsets.bottom) - dp(12));
    }

    private void updateSafeInsets() {
        safeInsets.setEmpty();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            WindowInsets root = overlay.getRootWindowInsets();
            DisplayCutout cutout = root != null ? root.getDisplayCutout() : null;
            if (cutout != null) {
                safeInsets.set(cutout.getSafeInsetLeft(), cutout.getSafeInsetTop(),
                        cutout.getSafeInsetRight(), cutout.getSafeInsetBottom());
            }
        }
    }

    private float buttonX(float x) {
        return PanelGeometry.within(x, dp(48), overlayWidth(), safeInsets.left, safeInsets.right, dp(4));
    }

    private float buttonY(float y) {
        return PanelGeometry.within(y, dp(48), overlayHeight(), safeInsets.top, safeInsets.bottom, dp(4));
    }

    private void positionButton() {
        int bw = dp(48);
        float fx = prefs.getFloat(PREF_BUTTON_FX, 1f);
        float fy = prefs.getFloat(PREF_BUTTON_FY, 0.35f);
        float x = buttonX(fx * Math.max(0, overlayWidth() - bw));
        float y = buttonY(fy * Math.max(0, overlayHeight() - bw));
        button.setX(x);
        button.setY(y);
        excludeFromGestures(x, y);
    }

    private void excludeFromGestures(float x, float y) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            List<Rect> rects = new ArrayList<>();
            if (connected) {
                rects.add(new Rect((int) x, (int) y, (int) x + dp(48), (int) y + dp(48)));
            }
            overlay.setSystemGestureExclusionRects(rects);
        }
    }

    private void updateGestureExclusion() {
        excludeFromGestures(button.getX(), button.getY());
    }

    private float panelX(float x) {
        return PanelGeometry.within(x, panel.getWidth(), overlayWidth(), safeInsets.left, safeInsets.right, 0);
    }

    private float panelY(float y) {
        return PanelGeometry.panelY(y, panel.getHeight(), overlayHeight(), safeInsets.top, safeInsets.bottom,
                imeBottom, dp(4));
    }

    private void positionPanel() {
        if (!panelOpen || overlayWidth() <= 0) {
            return;
        }
        int pw = panel.getWidth();
        int ph = panel.getHeight();
        float fx = prefs.getFloat(PREF_PANEL_FX, -1f);
        float fy = prefs.getFloat(PREF_PANEL_FY, -1f);
        float x = fx < 0 ? (overlayWidth() - pw) / 2f : fx * Math.max(0, overlayWidth() - pw);
        float y = fy < 0 ? dp(8) : fy * Math.max(0, overlayHeight() - ph);
        if (panelDragged) {
            x = dragX;
            y = dragY;
        }
        panel.setX(panelX(x));
        panel.setY(panelY(y));
    }

    private void savePanelPosition() {
        float rx = Math.max(1, overlayWidth() - panel.getWidth());
        float ry = Math.max(1, overlayHeight() - panel.getHeight());
        prefs.edit()
                .putFloat(PREF_PANEL_FX, PanelGeometry.clamp(dragX / rx, 0f, 1f))
                .putFloat(PREF_PANEL_FY, PanelGeometry.clamp(dragY / ry, 0f, 1f))
                .apply();
        panelDragged = false;
    }

    private void snapButton() {
        int bw = dp(48);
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

    private void updateImeOverlap() {
        if (!panelOpen) {
            return;
        }
        int geo = geometricImeOverlap();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            WindowInsets root = overlay.getRootWindowInsets();
            if (root != null && root.isVisible(WindowInsets.Type.ime())) {
                geo = Math.max(geo, root.getInsets(WindowInsets.Type.ime()).bottom);
            }
        }
        setImeBottom(geo);
    }

    private void setImeBottom(int value) {
        if (value == imeBottom) {
            return;
        }
        imeBottom = value;
        if (panelOpen) {
            updatePanelHeightLimit();
            positionPanel();
        }
    }

    private final class DragListener implements View.OnTouchListener {
        private final View target;
        private final Runnable onTap;
        private final Runnable onDragEnd;
        private final int slop;
        private float downRawX;
        private float downRawY;
        private float startX;
        private float startY;
        private boolean dragging;
        private int pointerId = -1;

        DragListener(View target, Runnable onTap, Runnable onDragEnd) {
            this.target = target;
            this.onTap = onTap;
            this.onDragEnd = onDragEnd;
            this.slop = ViewConfiguration.get(activity).getScaledTouchSlop();
        }

        @Override
        public boolean onTouch(View v, MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    pointerId = e.getPointerId(0);
                    downRawX = e.getRawX();
                    downRawY = e.getRawY();
                    startX = target.getX();
                    startY = target.getY();
                    dragging = false;
                    target.animate().cancel();
                    v.setPressed(true);
                    return true;
                case MotionEvent.ACTION_MOVE: {
                    if (e.getPointerId(0) != pointerId) {
                        return true;
                    }
                    float dx = e.getRawX() - downRawX;
                    float dy = e.getRawY() - downRawY;
                    if (!dragging && Math.hypot(dx, dy) > slop) {
                        dragging = true;
                        if (v.getParent() != null) {
                            v.getParent().requestDisallowInterceptTouchEvent(true);
                        }
                        if (target == panel) {
                            panelDragged = true;
                            dragX = startX;
                            dragY = startY;
                        }
                    }
                    if (dragging) {
                        if (target == panel) {
                            dragX = panelX(startX + dx);
                            dragY = PanelGeometry.panelY(startY + dy, panel.getHeight(), overlayHeight(),
                                    safeInsets.top, safeInsets.bottom, 0, 0);
                            positionPanel();
                        } else {
                            target.setX(buttonX(startX + dx));
                            target.setY(buttonY(startY + dy));
                        }
                    }
                    return true;
                }
                case MotionEvent.ACTION_UP:
                    v.setPressed(false);
                    if (dragging) {
                        onDragEnd.run();
                    } else if (onTap != null) {
                        onTap.run();
                    }
                    dragging = false;
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    v.setPressed(false);
                    if (dragging) {
                        onDragEnd.run();
                    }
                    dragging = false;
                    return true;
                default:
                    return true;
            }
        }
    }
}
