package com.limelight.ui.keys;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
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

    public FloatingKeysController(Activity activity, View streamView, KeySender.Host host) {
        this.activity = activity;
        this.streamView = streamView;
        this.density = activity.getResources().getDisplayMetrics().density;
        this.prefs = activity.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        this.sender = new KeySender(host);

        overlay = new FrameLayout(activity);
        overlay.setClipChildren(false);

        panel = new KeysPanelView(activity, sender, prefs, this);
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
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            overlay.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
                @Override
                public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                    int bottom = insets.isVisible(WindowInsets.Type.ime())
                            ? insets.getInsets(WindowInsets.Type.ime()).bottom : 0;
                    setImeBottom(Math.max(bottom, geometricImeOverlap()));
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
    }

    public void onPause() {
        sender.releaseAll();
        closePanel();
    }

    public boolean handleBack(KeyEvent event) {
        if (!panelOpen || event.getKeyCode() != KeyEvent.KEYCODE_BACK) {
            return false;
        }
        if (event.getAction() == KeyEvent.ACTION_UP) {
            closePanel();
        }
        return true;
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
        panel.getInput().setText("");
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
        positionButton();
        if (panelOpen) {
            int width = Math.min(overlayWidth() - dp(16), dp(520));
            ViewGroup.LayoutParams lp = panel.getLayoutParams();
            if (lp.width != width) {
                lp.width = width;
                panel.setLayoutParams(lp);
            }
            panel.setMaxContentHeight(overlayHeight() - imeBottom - dp(12));
            positionPanel();
        }
    }

    private void positionButton() {
        int bw = dp(48);
        float fx = prefs.getFloat(PREF_BUTTON_FX, 1f);
        float fy = prefs.getFloat(PREF_BUTTON_FY, 0.35f);
        button.setX(fx * Math.max(0, overlayWidth() - bw));
        button.setY(fy * Math.max(0, overlayHeight() - bw));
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
            x = panel.getX();
            y = panel.getY();
        }
        x = clamp(x, 0, Math.max(0, overlayWidth() - pw));
        y = clamp(y, 0, Math.max(0, overlayHeight() - ph));
        panel.setX(x);
        panel.setY(y);
        applyImeShift();
    }

    private boolean panelDragged;

    private void applyImeShift() {
        if (imeBottom <= 0) {
            panel.setTranslationY(0);
            return;
        }
        float bottomLimit = overlayHeight() - imeBottom - dp(4);
        float ty = Math.min(0f, bottomLimit - (panel.getY() + panel.getHeight()));
        ty = Math.max(ty, -panel.getY());
        panel.setTranslationY(ty);
    }

    private static float clamp(float v, float min, float max) {
        return Math.max(min, Math.min(v, max));
    }

    private void savePanelPosition() {
        int pw = panel.getWidth();
        int ph = panel.getHeight();
        float rx = Math.max(1, overlayWidth() - pw);
        float ry = Math.max(1, overlayHeight() - ph);
        prefs.edit()
                .putFloat(PREF_PANEL_FX, clamp(panel.getX() / rx, 0f, 1f))
                .putFloat(PREF_PANEL_FY, clamp(panel.getY() / ry, 0f, 1f))
                .apply();
        panelDragged = false;
    }

    private void snapButton() {
        int bw = dp(48);
        int margin = dp(4);
        float maxX = Math.max(0, overlayWidth() - bw);
        boolean right = button.getX() + bw / 2f >= overlayWidth() / 2f;
        float targetX = right ? Math.max(0, maxX - margin) : Math.min(maxX, margin);
        button.animate().x(targetX).setDuration(140).start();
        float ry = Math.max(1, overlayHeight() - bw);
        prefs.edit()
                .putFloat(PREF_BUTTON_FX, right ? 1f : 0f)
                .putFloat(PREF_BUTTON_FY, clamp(button.getY() / ry, 0f, 1f))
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
            panel.setMaxContentHeight(overlayHeight() - imeBottom - dp(12));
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
                        }
                    }
                    if (dragging) {
                        float maxX = Math.max(0, overlayWidth() - target.getWidth());
                        float maxY = Math.max(0, overlayHeight() - target.getHeight());
                        target.setX(clamp(startX + dx, 0, maxX));
                        target.setY(clamp(startY + dy, 0, maxY));
                        if (target == panel) {
                            applyImeShift();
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
