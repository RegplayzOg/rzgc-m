package com.limelight.ui.zoom;

import android.app.Activity;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.DisplayCutout;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.limelight.ui.keys.PanelStyle;

import java.util.Locale;

public class ZoomController {
    public interface Listener {
        void onViewGestureStarted();

        void onZoomChanged();
    }

    public interface CursorHost {
        void moveCursor(int x, int y, int width, int height);
    }

    private static final long CHIP_VISIBLE_MS = 2500;
    private static final float REVEAL_MARGIN_DP = 40;

    private final View streamView;
    private final FrameLayout parent;
    private final Listener listener;
    private final CursorHost cursorHost;
    private final float density;
    private final ZoomState state = new ZoomState();
    private final TwoFingerGesture gesture;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final LinearLayout chip;
    private final TextView chipLabel;
    private final TextView chipLock;

    private boolean gameMode;
    private boolean hidden;
    private boolean locked;
    private boolean taken;
    private boolean cursorKnown;
    private float cursorX;
    private float cursorY;
    private float lastTapY = -1;
    private int covered;

    private final Runnable hideChip = new Runnable() {
        @Override
        public void run() {
            chip.setVisibility(View.GONE);
        }
    };

    public ZoomController(Activity activity, View streamView, FrameLayout parent, Listener listener,
                          CursorHost cursorHost) {
        this.streamView = streamView;
        this.parent = parent;
        this.listener = listener;
        this.cursorHost = cursorHost;
        this.density = activity.getResources().getDisplayMetrics().density;
        this.gesture = new TwoFingerGesture(14 * density, 10 * density);

        chip = new LinearLayout(activity);
        chip.setOrientation(LinearLayout.HORIZONTAL);
        chip.setGravity(Gravity.CENTER_VERTICAL);
        chip.setPadding(dp(4), 0, dp(4), 0);
        chip.setElevation(dp(8));
        GradientDrawable background = new GradientDrawable();
        background.setColor(0xF2161616);
        background.setCornerRadius(dp(22));
        chip.setBackground(background);
        chipLabel = chipText(activity, null);
        chipLock = chipText(activity, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                setLocked(!locked);
            }
        });
        TextView reset = chipText(activity, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                resetZoom();
            }
        });
        reset.setText("Reset");
        chip.setVisibility(View.GONE);
        parent.addView(chip, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(44),
                Gravity.TOP | Gravity.CENTER_HORIZONTAL));

        View.OnLayoutChangeListener sizeListener = new View.OnLayoutChangeListener() {
            @Override
            public void onLayoutChange(View v, int l, int t, int r, int b, int ol, int ot, int or, int ob) {
                updateSizes();
            }
        };
        streamView.addOnLayoutChangeListener(sizeListener);
        parent.addOnLayoutChangeListener(sizeListener);
        updateSizes();
    }

    private TextView chipText(Activity activity, View.OnClickListener onClick) {
        TextView view = new TextView(activity);
        view.setTextColor(onClick == null ? PanelStyle.TEXT_DIM : PanelStyle.TEXT);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        view.setGravity(Gravity.CENTER);
        view.setPadding(dp(12), 0, dp(12), 0);
        view.setMinWidth(dp(48));
        if (onClick != null) {
            view.setOnClickListener(onClick);
        }
        view.setFocusable(false);
        chip.addView(view, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        return view;
    }

    private int dp(float v) {
        return Math.round(v * density);
    }

    public static boolean isSupported() {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.N;
    }

    public boolean isZoomed() {
        return state.isZoomed();
    }

    public float getZoom() {
        return state.scale();
    }

    public boolean isLocked() {
        return locked;
    }

    public void setLocked(boolean locked) {
        this.locked = locked;
        if (state.isZoomed()) {
            showChip();
        }
        listener.onZoomChanged();
    }

    public void resetZoom() {
        state.reset();
        locked = false;
        changed();
    }

    public void setGameMode(boolean gameMode) {
        if (this.gameMode == gameMode) {
            return;
        }
        this.gameMode = gameMode;
        lastTapY = -1;
        gesture.clear();
        if (gameMode) {
            resetZoom();
        }
        applyCovered();
    }

    public void setHidden(boolean hidden) {
        this.hidden = hidden;
        if (hidden) {
            resetZoom();
        }
    }

    public void setCovered(int coveredBottomPx) {
        if (covered == coveredBottomPx) {
            return;
        }
        covered = coveredBottomPx;
        applyCovered();
    }

    private void applyCovered() {
        float reveal = gameMode ? streamView.getHeight() : cursorKnown && state.isZoomed() ? cursorY : lastTapY;
        state.setCovered(covered, covered > 0 ? reveal : -1, gameMode ? 0 : REVEAL_MARGIN_DP * density);
        apply();
    }

    public void noteTap(int localY) {
        lastTapY = localY;
    }

    public boolean moveCursor(int dx, int dy) {
        if (gameMode || !state.isZoomed() || streamView.getWidth() == 0) {
            return false;
        }
        if (!cursorKnown) {
            cursorKnown = true;
            cursorX = state.toLocalX(parent.getWidth() / 2f);
            cursorY = state.toLocalY((parent.getHeight() - covered) / 2f);
        }
        cursorX = state.clampVisibleX(cursorX + dx / state.scale());
        cursorY = state.clampVisibleY(cursorY + dy / state.scale());
        cursorHost.moveCursor(Math.round(cursorX), Math.round(cursorY), streamView.getWidth(), streamView.getHeight());
        return true;
    }

    private boolean gesturesAllowed() {
        return isSupported() && !hidden && !gameMode;
    }

    public boolean onTouch(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                gesture.clear();
                taken = false;
                return false;
            case MotionEvent.ACTION_POINTER_DOWN:
                if (taken) {
                    if (event.getPointerCount() == 2) {
                        gesture.resume(event.getX(0), event.getY(0), event.getX(1), event.getY(1));
                    }
                    return true;
                }
                if (event.getPointerCount() == 2 && gesturesAllowed()) {
                    gesture.begin(event.getX(0), event.getY(0), event.getX(1), event.getY(1));
                } else {
                    gesture.clear();
                }
                return false;
            case MotionEvent.ACTION_MOVE:
                return onMove(event);
            case MotionEvent.ACTION_POINTER_UP:
                gesture.clear();
                return taken;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL: {
                boolean wasTaken = taken;
                taken = false;
                gesture.clear();
                if (wasTaken) {
                    state.settle();
                    if (!state.isZoomed()) {
                        locked = false;
                    }
                    changed();
                }
                return wasTaken;
            }
            default:
                return taken;
        }
    }

    private boolean onMove(MotionEvent event) {
        if (event.getPointerCount() < 2 || gesture.kind() == TwoFingerGesture.Kind.NONE) {
            return taken;
        }
        TwoFingerGesture.Kind kind = gesture.move(event.getX(0), event.getY(0), event.getX(1), event.getY(1),
                state.isZoomed() && !locked);
        if (locked) {
            if (kind == TwoFingerGesture.Kind.VIEW) {
                gesture.clear();
                showChip();
            }
            return false;
        }
        if (kind == TwoFingerGesture.Kind.VIEW) {
            if (!taken) {
                taken = true;
                listener.onViewGestureStarted();
            }
            state.transform(gesture.focusX(), gesture.focusY(), gesture.ratio(), gesture.dx(), gesture.dy());
            changed();
            return true;
        }
        return kind == TwoFingerGesture.Kind.UNDECIDED;
    }

    private void updateSizes() {
        if (parent.getWidth() == 0 || streamView.getWidth() == 0) {
            return;
        }
        state.setSizes(parent.getWidth(), parent.getHeight(), streamView.getWidth(), streamView.getHeight());
        applyCovered();
    }

    private void changed() {
        if (!state.isZoomed()) {
            cursorKnown = false;
            handler.removeCallbacks(hideChip);
            chip.setVisibility(View.GONE);
        } else {
            showChip();
        }
        apply();
        listener.onZoomChanged();
    }

    private void apply() {
        if (!isSupported() || streamView.getWidth() == 0) {
            return;
        }
        streamView.setPivotX(0);
        streamView.setPivotY(0);
        streamView.setScaleX(state.scale());
        streamView.setScaleY(state.scale());
        streamView.setTranslationX(translation(state.x() - streamView.getLeft()));
        streamView.setTranslationY(translation(state.y() - streamView.getTop()));
    }

    private float translation(float value) {
        if (state.isZoomed()) {
            return value;
        }
        return Math.abs(value) < 1 ? 0 : Math.round(value);
    }

    private void showChip() {
        if (hidden) {
            return;
        }
        chipLabel.setText(String.format(Locale.US, "%.1f×", state.scale()));
        chipLock.setText(locked ? "Unlock" : "Lock");
        int top = dp(8);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            WindowInsets insets = parent.getRootWindowInsets();
            DisplayCutout cutout = insets != null ? insets.getDisplayCutout() : null;
            if (cutout != null) {
                top += cutout.getSafeInsetTop();
            }
        }
        chip.setTranslationY(top);
        chip.setVisibility(View.VISIBLE);
        handler.removeCallbacks(hideChip);
        handler.postDelayed(hideChip, CHIP_VISIBLE_MS);
    }
}
