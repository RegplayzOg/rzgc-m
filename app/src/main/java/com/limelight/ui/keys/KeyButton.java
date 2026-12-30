package com.limelight.ui.keys;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.os.Build;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Button;

class KeyButton extends View {
    interface Gesture {
        void down(float x, float y);

        void move(float x, float y, boolean inside);

        void up();

        void cancel();
    }

    static final int MARK_NONE = 0;
    static final int MARK_ON = 1;
    static final int MARK_LOCKED = 2;

    static final int TONE_KEY = 0;
    static final int TONE_SOFT = 1;
    static final int TONE_TAB = 2;
    static final int TONE_GHOST = 3;
    static final int TONE_PRIMARY = 4;

    private static final float LABEL_SP = 14;
    private static final float DETAIL_SP = 11;

    private final float density;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    private final int tone;
    private String label;
    private String detail;
    private KeyIcon icon;
    private int mark = MARK_NONE;
    private Gesture gesture;
    private int activePointer = -1;
    private boolean longPressed;
    private boolean armed;
    private final Runnable longPress = new Runnable() {
        @Override
        public void run() {
            if (armed && performLongClick()) {
                longPressed = true;
                holdTouch();
            }
        }
    };

    KeyButton(Context context, String label) {
        this(context, label, TONE_KEY);
    }

    KeyButton(Context context, String label, int tone) {
        super(context);
        this.tone = tone;
        density = PanelStyle.density(context);
        text.setTextAlign(Paint.Align.CENTER);
        setClickable(true);
        setFocusable(false);
        setHapticFeedbackEnabled(true);
        setLabel(label);
    }

    int dp(float v) {
        return Math.round(v * density);
    }

    String getLabel() {
        return label;
    }

    void setLabel(String value) {
        if (value.equals(label)) {
            return;
        }
        label = value;
        setContentDescription(value);
        requestLayout();
        invalidate();
    }

    void setDetail(String value) {
        detail = value;
        invalidate();
    }

    void setIcon(int kind, String description) {
        icon = new KeyIcon(kind);
        setContentDescription(description);
        requestLayout();
        invalidate();
    }

    void setGesture(Gesture gesture) {
        this.gesture = gesture;
    }

    int getMark() {
        return mark;
    }

    void setMark(int newMark) {
        if (newMark == mark) {
            return;
        }
        mark = newMark;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            setStateDescription(newMark == MARK_LOCKED ? "Held" : newMark == MARK_ON ? "On" : null);
        }
        invalidate();
    }

    @Override
    public void setEnabled(boolean enabled) {
        super.setEnabled(enabled);
        setAlpha(enabled ? 1f : 0.4f);
    }

    @Override
    public void setPressed(boolean pressed) {
        super.setPressed(pressed);
        invalidate();
    }

    @Override
    public void setSelected(boolean selected) {
        super.setSelected(selected);
        invalidate();
    }

    private void holdTouch() {
        if (getParent() != null) {
            getParent().requestDisallowInterceptTouchEvent(true);
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (!isEnabled()) {
            return true;
        }
        int index = event.getActionIndex();
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                cancelTouch();
                begin(event, index);
                break;
            case MotionEvent.ACTION_POINTER_DOWN:
                if (activePointer < 0 && inside(event.getX(index), event.getY(index), 0)) {
                    begin(event, index);
                }
                break;
            case MotionEvent.ACTION_MOVE:
                int active = event.findPointerIndex(activePointer);
                if (activePointer >= 0 && active >= 0) {
                    moved(event.getX(active), event.getY(active));
                }
                break;
            case MotionEvent.ACTION_POINTER_UP:
            case MotionEvent.ACTION_UP:
                if (activePointer >= 0 && event.getPointerId(index) == activePointer) {
                    finish();
                }
                break;
            case MotionEvent.ACTION_CANCEL:
                cancelTouch();
                break;
            default:
                break;
        }
        return true;
    }

    private boolean inside(float x, float y, float slop) {
        return x >= -slop && y >= -slop && x < getWidth() + slop && y < getHeight() + slop;
    }

    private void begin(MotionEvent event, int index) {
        activePointer = event.getPointerId(index);
        setPressed(true);
        performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
        if (gesture != null) {
            gesture.down(event.getX(index), event.getY(index));
            return;
        }
        longPressed = false;
        armed = true;
        if (isLongClickable()) {
            postDelayed(longPress, ViewConfiguration.getLongPressTimeout());
        }
    }

    private void moved(float x, float y) {
        boolean inside = inside(x, y, ViewConfiguration.get(getContext()).getScaledTouchSlop());
        if (gesture != null) {
            gesture.move(x, y, inside);
        } else if (!inside && armed && !longPressed) {
            armed = false;
            removeCallbacks(longPress);
            setPressed(false);
        }
    }

    private void finish() {
        activePointer = -1;
        setPressed(false);
        if (gesture != null) {
            gesture.up();
            return;
        }
        removeCallbacks(longPress);
        boolean click = armed && !longPressed;
        armed = false;
        if (click) {
            performClick();
        }
    }

    void cancelTouch() {
        if (activePointer < 0) {
            return;
        }
        activePointer = -1;
        setPressed(false);
        removeCallbacks(longPress);
        armed = false;
        if (gesture != null) {
            gesture.cancel();
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        cancelTouch();
        super.onDetachedFromWindow();
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setClassName(Button.class.getName());
        info.setSelected(isSelected());
    }

    private float labelWidth(float sizeSp) {
        text.setTypeface(Typeface.DEFAULT);
        text.setTextSize(PanelStyle.sp(getContext(), sizeSp));
        return text.measureText(label);
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        float wanted = dp(24);
        if (!label.isEmpty()) {
            wanted += labelWidth(LABEL_SP);
        }
        if (icon != null) {
            wanted += dp(label.isEmpty() ? 20 : 26);
        }
        setMeasuredDimension(resolveSize(Math.round(wanted), widthMeasureSpec),
                resolveSize(dp(44 + PanelStyle.GAP_DP), heightMeasureSpec));
    }

    private int fillColor() {
        if (mark == MARK_LOCKED) {
            return PanelStyle.LOCKED;
        }
        if (mark == MARK_ON) {
            return PanelStyle.ON;
        }
        switch (tone) {
            case TONE_SOFT:
                return PanelStyle.KEY_SOFT;
            case TONE_PRIMARY:
                return PanelStyle.PRIMARY;
            case TONE_TAB:
                return isSelected() ? PanelStyle.KEY_SOFT : 0;
            case TONE_GHOST:
                return 0;
            default:
                return PanelStyle.KEY;
        }
    }

    private int textColor() {
        if (mark == MARK_LOCKED || (mark == MARK_NONE && tone == TONE_PRIMARY)) {
            return PanelStyle.TEXT_DARK;
        }
        if (mark == MARK_NONE && !isSelected() && (tone == TONE_TAB || tone == TONE_GHOST)) {
            return PanelStyle.TEXT_DIM;
        }
        return PanelStyle.TEXT;
    }

    private float fitText(String value, float sizeSp, float room) {
        text.setTextSize(PanelStyle.sp(getContext(), sizeSp));
        float width = text.measureText(value);
        if (width > room && width > 0) {
            text.setTextSize(text.getTextSize() * room / width);
        }
        return text.descent() - text.ascent();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float inset = dp(PanelStyle.GAP_DP) / 2f;
        int color = fillColor();
        if (isPressed()) {
            color = color == 0 ? 0x33FFFFFF : PanelStyle.blend(color, tone == TONE_PRIMARY ? 0xFF5D6CA0 : 0xFFFFFFFF, 0.3f);
        }
        if (color != 0) {
            fill.setColor(color);
            canvas.drawRoundRect(inset, inset, getWidth() - inset, getHeight() - inset, dp(8), dp(8), fill);
        }
        float centreX = getWidth() / 2f;
        float centreY = getHeight() / 2f;
        if (tone == TONE_TAB && isSelected()) {
            fill.setColor(PanelStyle.ON);
            canvas.drawRoundRect(centreX - dp(12), getHeight() - inset - dp(3), centreX + dp(12),
                    getHeight() - inset, dp(2), dp(2), fill);
        }
        int ink = textColor();
        text.setColor(ink);
        text.setTypeface(Typeface.DEFAULT);
        float room = getWidth() - 2 * inset - dp(4);
        if (icon != null && label.isEmpty()) {
            icon.draw(canvas, centreX, centreY, dp(20), ink);
            return;
        }
        if (icon != null) {
            float height = fitText(label, LABEL_SP, room - dp(26));
            float width = text.measureText(label);
            float left = centreX - (width + dp(26)) / 2f;
            icon.draw(canvas, left + dp(10), centreY, dp(20), ink);
            canvas.drawText(label, left + dp(26) + width / 2f, centreY - height / 2f - text.ascent(), text);
            return;
        }
        if (detail == null) {
            float height = fitText(label, tone == TONE_TAB ? 13 : LABEL_SP, room);
            canvas.drawText(label, centreX, centreY - height / 2f - text.ascent(), text);
            return;
        }
        float detailHeight = fitText(detail, DETAIL_SP, room);
        float detailSize = text.getTextSize();
        float labelHeight = fitText(label, 13, room);
        float top = centreY - (labelHeight + detailHeight) / 2f;
        canvas.drawText(label, centreX, top - text.ascent(), text);
        text.setTextSize(detailSize);
        text.setColor(mark == MARK_NONE ? PanelStyle.TEXT_DIM : ink);
        canvas.drawText(detail, centreX, top + labelHeight - text.ascent(), text);
    }
}
