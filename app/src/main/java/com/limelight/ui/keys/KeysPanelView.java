package com.limelight.ui.keys;

import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.limelight.nvstream.input.KeyboardPacket;

import java.util.ArrayList;
import java.util.List;

public class KeysPanelView extends LinearLayout implements KeySender.Listener {
    public interface Callbacks {
        void onCloseRequested();
    }

    private static final String PREF_CUSTOM_COMBOS = "custom_combos";

    private static final String[] PRESET_COMBOS = {
            "f3+b", "f3+g", "f3+h", "f3+d", "f3+a", "f3+t",
            "alt+tab", "alt+f4", "win+d", "ctrl+c", "ctrl+v", "ctrl+z", "ctrl+shift+esc"
    };

    private final KeySender sender;
    private final SharedPreferences prefs;
    private final Callbacks callbacks;
    private final float density;
    private final TextView dragHandle;
    private final LiveTypingEditText input;
    private final KeyButton modeButton;
    private final KeyButton sendButton;
    private final KeyButton enterAfterButton;
    private final LinearLayout comboRow;
    private final List<KeyButton> modifierButtons = new ArrayList<>();
    private final List<Integer> modifierBits = new ArrayList<>();
    private final List<KeyButton> holdButtons = new ArrayList<>();
    private final List<Integer> holdVks = new ArrayList<>();
    private final MaxHeightScrollView scroll;
    private boolean enterAfterSend = true;

    public KeysPanelView(Context context, KeySender sender, SharedPreferences prefs, Callbacks callbacks) {
        super(context);
        this.sender = sender;
        this.prefs = prefs;
        this.callbacks = callbacks;
        this.density = context.getResources().getDisplayMetrics().density;

        setOrientation(VERTICAL);
        setClickable(true);
        setPadding(dp(6), dp(4), dp(6), dp(6));
        GradientDrawable card = new GradientDrawable();
        card.setColor(0xE6171B22);
        card.setCornerRadius(dp(14));
        card.setStroke(dp(1), 0xFF3C434F);
        setBackground(card);

        LinearLayout header = new LinearLayout(context);
        header.setOrientation(HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);

        dragHandle = new TextView(context);
        dragHandle.setText("☰  Keys  (drag to move)");
        dragHandle.setTextColor(0xFFB6BDC9);
        dragHandle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        dragHandle.setGravity(Gravity.CENTER_VERTICAL);
        dragHandle.setPadding(dp(6), 0, dp(6), 0);
        header.addView(dragHandle, new LayoutParams(0, dp(34), 1f));

        KeyButton releaseAll = new KeyButton(context, "Release all");
        releaseAll.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                KeysPanelView.this.sender.releaseAll();
            }
        });
        header.addView(releaseAll);

        KeyButton close = new KeyButton(context, "✕");
        close.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                KeysPanelView.this.callbacks.onCloseRequested();
            }
        });
        header.addView(close);
        addView(header, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout content = new LinearLayout(context);
        content.setOrientation(VERTICAL);

        LinearLayout typingRow = new LinearLayout(context);
        typingRow.setOrientation(HORIZONTAL);
        typingRow.setGravity(Gravity.CENTER_VERTICAL);

        input = new LiveTypingEditText(context);
        input.setSender(sender);
        input.setHint("Type here");
        input.setHintTextColor(0xFF7E8695);
        input.setTextColor(Color.WHITE);
        input.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        input.setPadding(dp(8), 0, dp(8), 0);
        input.setMinWidth(dp(110));
        GradientDrawable inputBg = new GradientDrawable();
        inputBg.setColor(0xFF0E1116);
        inputBg.setCornerRadius(dp(8));
        inputBg.setStroke(dp(1), 0xFF555C68);
        input.setBackground(inputBg);
        input.setFocusable(true);
        input.setFocusableInTouchMode(true);
        input.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                InputMethodManager imm = (InputMethodManager) getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
                if (imm != null) {
                    imm.showSoftInput(input, 0);
                }
            }
        });
        input.setBufferAction(new Runnable() {
            @Override
            public void run() {
                sendBuffer();
            }
        });
        LayoutParams inputLp = new LayoutParams(0, dp(38), 1f);
        inputLp.setMargins(dp(2), dp(2), dp(2), dp(2));
        typingRow.addView(input, inputLp);

        modeButton = new KeyButton(context, "Live");
        modeButton.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                setLiveMode(!input.isLive());
            }
        });
        typingRow.addView(modeButton);

        enterAfterButton = new KeyButton(context, "↵ after");
        enterAfterButton.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                enterAfterSend = !enterAfterSend;
                refreshTypingRow();
            }
        });
        typingRow.addView(enterAfterButton);

        sendButton = new KeyButton(context, "Enter");
        sendButton.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                if (input.isLive()) {
                    KeysPanelView.this.sender.tap(KeyCodes.ENTER, 0);
                } else {
                    sendBuffer();
                }
            }
        });
        typingRow.addView(sendButton);
        content.addView(typingRow, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout modRow = newRow();
        addModifier(modRow, "Ctrl", KeyboardPacket.MODIFIER_CTRL);
        addModifier(modRow, "Shift", KeyboardPacket.MODIFIER_SHIFT);
        addModifier(modRow, "Alt", KeyboardPacket.MODIFIER_ALT);
        addModifier(modRow, "Win", KeyboardPacket.MODIFIER_META);
        content.addView(wrapRow(modRow));

        LinearLayout navRow = newRow();
        addHold(navRow, "Esc", KeyCodes.ESC);
        addHold(navRow, "Tab", KeyCodes.TAB);
        addHold(navRow, "Enter", KeyCodes.ENTER);
        addHold(navRow, "Space", KeyCodes.SPACE);
        addRepeat(navRow, "Bksp", KeyCodes.BACKSPACE);
        addRepeat(navRow, "Del", KeyCodes.DELETE);
        addHold(navRow, "Ins", KeyCodes.INSERT);
        addHold(navRow, "Home", KeyCodes.HOME);
        addHold(navRow, "End", KeyCodes.END);
        addHold(navRow, "PgUp", KeyCodes.PGUP);
        addHold(navRow, "PgDn", KeyCodes.PGDN);
        addHold(navRow, "PrtSc", KeyCodes.PRTSC);
        content.addView(wrapRow(navRow));

        LinearLayout arrowRow = newRow();
        addRepeat(arrowRow, "←", KeyCodes.LEFT);
        addRepeat(arrowRow, "↑", KeyCodes.UP);
        addRepeat(arrowRow, "↓", KeyCodes.DOWN);
        addRepeat(arrowRow, "→", KeyCodes.RIGHT);
        content.addView(wrapRow(arrowRow));

        LinearLayout fRow = newRow();
        for (int i = 0; i < 12; i++) {
            addHold(fRow, "F" + (i + 1), KeyCodes.F1 + i);
        }
        content.addView(wrapRow(fRow));

        comboRow = newRow();
        content.addView(wrapRow(comboRow));
        rebuildCombos();

        scroll = new MaxHeightScrollView(context);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.addView(content, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        addView(scroll, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        sender.setListener(this);
        refreshTypingRow();
        onKeyStateChanged();
    }

    private int dp(int v) {
        return Math.round(v * density);
    }

    View getDragHandle() {
        return dragHandle;
    }

    EditText getInput() {
        return input;
    }

    void setMaxContentHeight(int px) {
        scroll.setMaxHeightPx(Math.max(px - dp(44), dp(60)));
    }

    boolean isInputFocused() {
        return input.isFocused();
    }

    private LinearLayout newRow() {
        LinearLayout row = new LinearLayout(getContext());
        row.setOrientation(HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        return row;
    }

    private View wrapRow(LinearLayout row) {
        HorizontalScrollView hs = new HorizontalScrollView(getContext());
        hs.setHorizontalScrollBarEnabled(false);
        hs.setOverScrollMode(OVER_SCROLL_NEVER);
        hs.addView(row, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return hs;
    }

    private void setLiveMode(boolean live) {
        input.setLive(live);
        refreshTypingRow();
    }

    private void refreshTypingRow() {
        boolean live = input.isLive();
        modeButton.setText(live ? "Live" : "Buffer");
        modeButton.setMark(live ? KeyButton.MARK_ON : KeyButton.MARK_NONE);
        sendButton.setText(live ? "Enter" : "Send");
        enterAfterButton.setVisibility(live ? GONE : VISIBLE);
        enterAfterButton.setMark(enterAfterSend ? KeyButton.MARK_ON : KeyButton.MARK_NONE);
        input.setHint(live ? "Type here (sent live)" : "Type, then Send");
    }

    private void sendBuffer() {
        CharSequence text = input.getText();
        if (text != null && text.length() > 0) {
            sender.typeText(text);
        }
        if (enterAfterSend) {
            sender.tap(KeyCodes.ENTER, 0);
        }
        input.setText("");
    }

    private void addModifier(LinearLayout row, String label, final int bit) {
        final KeyButton b = new KeyButton(getContext(), label);
        b.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                sender.modifierTap(bit);
            }
        });
        b.setOnLongClickListener(new OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                sender.modifierLongPress(bit);
                return true;
            }
        });
        row.addView(b);
        modifierButtons.add(b);
        modifierBits.add(bit);
    }

    private void addHold(LinearLayout row, String label, final int vk) {
        final KeyButton b = new KeyButton(getContext(), label);
        b.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                if (sender.isHeld(vk)) {
                    sender.holdToggle(vk);
                } else {
                    sender.tap(vk, 0);
                }
            }
        });
        b.setOnLongClickListener(new OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                sender.holdToggle(vk);
                return true;
            }
        });
        row.addView(b);
        holdButtons.add(b);
        holdVks.add(vk);
    }

    private void addRepeat(LinearLayout row, String label, final int vk) {
        KeyButton b = new KeyButton(getContext(), label);
        b.setOnTouchListener(new OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent event) {
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        v.getParent().requestDisallowInterceptTouchEvent(true);
                        v.setPressed(true);
                        sender.repeatBegin(vk);
                        return true;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        v.setPressed(false);
                        sender.repeatEnd();
                        return true;
                    default:
                        return true;
                }
            }
        });
        row.addView(b);
    }

    private List<String> customCombos() {
        List<String> out = new ArrayList<>();
        String raw = prefs.getString(PREF_CUSTOM_COMBOS, "");
        if (raw != null) {
            for (String s : raw.split("\n")) {
                if (!s.isEmpty()) {
                    out.add(s);
                }
            }
        }
        return out;
    }

    private void saveCustomCombos(List<String> list) {
        StringBuilder sb = new StringBuilder();
        for (String s : list) {
            if (sb.length() > 0) {
                sb.append('\n');
            }
            sb.append(s);
        }
        prefs.edit().putString(PREF_CUSTOM_COMBOS, sb.toString()).apply();
    }

    private void rebuildCombos() {
        comboRow.removeAllViews();
        for (String combo : PRESET_COMBOS) {
            comboRow.addView(comboButton(combo, false));
        }
        for (String combo : customCombos()) {
            comboRow.addView(comboButton(combo, true));
        }
        KeyButton add = new KeyButton(getContext(), "+");
        add.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                showAddComboDialog();
            }
        });
        comboRow.addView(add);
    }

    private KeyButton comboButton(final String combo, boolean custom) {
        KeyButton b = new KeyButton(getContext(), KeyCodes.label(combo));
        final int[] vks = KeyCodes.parseCombo(combo);
        b.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                sender.combo(vks);
            }
        });
        if (custom) {
            b.setOnLongClickListener(new OnLongClickListener() {
                @Override
                public boolean onLongClick(View v) {
                    List<String> list = customCombos();
                    list.remove(combo);
                    saveCustomCombos(list);
                    rebuildCombos();
                    Toast.makeText(getContext(), "Removed " + KeyCodes.label(combo), Toast.LENGTH_SHORT).show();
                    return true;
                }
            });
        }
        return b;
    }

    private void showAddComboDialog() {
        final EditText field = new EditText(getContext());
        field.setSingleLine(true);
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        field.setHint("e.g. f3+n or ctrl+shift+t");
        AlertDialog dialog = new AlertDialog.Builder(getContext())
                .setTitle("Add key combo")
                .setView(field)
                .setPositiveButton("Add", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        String normalized = KeyCodes.normalizeCombo(field.getText().toString());
                        if (normalized == null) {
                            Toast.makeText(getContext(), "Unknown key in combo", Toast.LENGTH_SHORT).show();
                            return;
                        }
                        List<String> list = customCombos();
                        if (!list.contains(normalized)) {
                            list.add(normalized);
                            saveCustomCombos(list);
                            rebuildCombos();
                        }
                    }
                })
                .setNegativeButton("Cancel", null)
                .create();
        dialog.show();
    }

    @Override
    public void onKeyStateChanged() {
        for (int i = 0; i < modifierButtons.size(); i++) {
            int state = sender.modifierState(modifierBits.get(i));
            modifierButtons.get(i).setMark(state == 2 ? KeyButton.MARK_LOCKED
                    : state == 1 ? KeyButton.MARK_ON : KeyButton.MARK_NONE);
        }
        for (int i = 0; i < holdButtons.size(); i++) {
            holdButtons.get(i).setMark(sender.isHeld(holdVks.get(i)) ? KeyButton.MARK_LOCKED : KeyButton.MARK_NONE);
        }
    }

    private static class MaxHeightScrollView extends ScrollView {
        private int maxHeightPx = Integer.MAX_VALUE;

        MaxHeightScrollView(Context context) {
            super(context);
        }

        void setMaxHeightPx(int px) {
            if (px != maxHeightPx) {
                maxHeightPx = px;
                requestLayout();
            }
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int capped = MeasureSpec.makeMeasureSpec(maxHeightPx, MeasureSpec.AT_MOST);
            int mode = MeasureSpec.getMode(heightMeasureSpec);
            int size = MeasureSpec.getSize(heightMeasureSpec);
            if (mode == MeasureSpec.UNSPECIFIED) {
                super.onMeasure(widthMeasureSpec, capped);
            } else {
                super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(Math.min(size, maxHeightPx), MeasureSpec.AT_MOST));
            }
        }
    }
}
