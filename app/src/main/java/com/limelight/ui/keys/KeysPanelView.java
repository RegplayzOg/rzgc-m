package com.limelight.ui.keys;

import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.text.InputFilter;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.limelight.nvstream.input.KeyboardPacket;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class KeysPanelView extends LinearLayout implements KeySender.Listener {
    public interface Callbacks {
        void onCloseRequested();

        void onTypeRequested();

        void onKeysRequested();

        void onDockRequested(boolean top);

        void onReleaseRequested();

        void onShapeChanged();
    }

    static final int TAB_KEYS = 0;
    static final int TAB_FUNCTION = 1;
    static final int TAB_COMBOS = 2;
    static final int TAB_CONTROLLER = 3;
    static final int TAB_OPTIONS = 4;

    private static final String PREF_RAW_KEYBOARD = "raw_keyboard";
    private static final String PREF_UNICODE_CHARS = "unicode_chars";
    private static final String PREF_SHIFT_ENTER = "shift_enter";
    private static final String PREF_LIVE_TYPING = "live_typing";
    private static final String PREF_ENTER_AFTER_SEND = "enter_after_send";
    private static final String PREF_CUSTOM_COMBOS = "custom_combos";
    private static final long REPEAT_START_MS = 100;
    private static final long DELETE_CONFIRM_MS = 3000;
    private static final int MAX_LOADOUT_NAME = 24;

    private static final int HEADER_DP = 42;
    private static final int WIDE_BODY_DP = 144;
    private static final int NARROW_BODY_DP = 288;
    private static final int STRIP_ROW_DP = 47;
    private static final int STRIP_ROW_MIN_DP = 36;

    private static final String[][] PRESET_COMBOS = {
            {"ctrl+c", "Copy"},
            {"ctrl+v", "Paste"},
            {"ctrl+z", "Undo"},
            {"alt+tab", "Switch window"},
            {"alt+f4", "Close window"},
            {"win+d", "Show desktop"},
            {"ctrl+shift+esc", "Task Manager"},
            {"f3+b", "Hitboxes"},
            {"f3+g", "Chunk borders"},
            {"f3+h", "Item details"},
            {"f3+d", "Clear chat"},
            {"f3+a", "Reload chunks"},
            {"f3+t", "Reload textures"}
    };

    private static final String[] KEYS_WIDE = {
            "esc z x c v ins home pgup prtsc bksp",
            "tab a s y f del end pgdn up enter",
            "ctrl shift alt win space*3 left down right"
    };
    private static final String[] KEYS_NARROW = {
            "esc z x c v bksp",
            "tab a s y f enter",
            "ins home pgup del end pgdn",
            "ctrl shift alt win up prtsc",
            "space*3 left down right"
    };
    private static final String[] FUNCTION_WIDE = {
            "f1 f2 f3 f4 f5 f6",
            "f7 f8 f9 f10 f11 f12",
            "esc tab ctrl shift alt win"
    };
    private static final String[] FUNCTION_NARROW = {
            "f1 f2 f3 f4",
            "f5 f6 f7 f8",
            "f9 f10 f11 f12",
            "ctrl shift alt win",
            "esc tab"
    };
    private static final String[] STRIP_WIDE = {
            "esc tab ctrl shift alt win del home end left up down right"
    };
    private static final String[] STRIP_NARROW = {
            "esc tab ins del home up end",
            "ctrl shift alt win left down right"
    };

    private static final Map<String, String> KEY_LABELS = new HashMap<>();
    private static final Map<String, Integer> KEY_ICONS = new HashMap<>();

    static {
        KEY_LABELS.put("pgup", "PgUp");
        KEY_LABELS.put("pgdn", "PgDn");
        KEY_LABELS.put("prtsc", "PrtSc");
        KEY_ICONS.put("left", KeyIcon.LEFT);
        KEY_ICONS.put("up", KeyIcon.UP);
        KEY_ICONS.put("right", KeyIcon.RIGHT);
        KEY_ICONS.put("down", KeyIcon.DOWN);
    }

    private final KeySender sender;
    private final KeySender.Scheduler scheduler;
    private final ModifierUse use;
    private final SharedPreferences prefs;
    private final Callbacks callbacks;

    private final LinearLayout header;
    private final LinearLayout topBar;
    private final LinearLayout tabBar;
    private final View topSpacer;
    private final KeyButton releaseButton;
    private final KeyButton dockButton;
    private final KeyButton[] tabs = new KeyButton[5];
    private final BodyScroll body;
    private final KeyGrid[] pages = new KeyGrid[5];
    private final ComboBuilder builder;

    private final LinearLayout strip;
    private final LinearLayout typingRow;
    private final LiveTypingEditText input;
    private final KeyButton sendButton;
    private final KeyButton stripRelease;
    private final KeyGrid stripKeys;

    private final Map<KeyButton, Integer> modifierKeys = new HashMap<>();
    private final Map<KeyButton, Integer> holdKeys = new HashMap<>();
    private final List<ModifierGesture> modifierGestures = new ArrayList<>();
    private Object repeatOwner;

    private OptionRow liveRow;
    private OptionRow enterAfterRow;
    private OptionRow rawRow;
    private OptionRow charsRow;
    private OptionRow newlineRow;
    private OptionRow padRow;
    private LoadoutList loadoutList;
    private OptionRow loadoutRow;
    private KeyButton loadoutDelete;
    private AlertDialog nameDialog;
    private boolean deleteArmed;
    private String shownLoadout;
    private OptionRow opacityRow;
    private OptionRow speedRow;
    private OptionRow zoomRow;
    private OptionRow zoomLockRow;
    private OptionRow touchClickRow;
    private SliderView opacitySlider;
    private SliderView speedSlider;
    private KeyButton zoomReset;

    private PanelActions actions;
    private boolean unicodeChars;
    private boolean shiftEnter;
    private boolean enterAfterSend;
    private int tab = TAB_KEYS;
    private boolean building;
    private boolean typing;
    private Boolean narrow;
    private boolean dockTop;

    public KeysPanelView(Context context, KeySender sender, KeySender.Scheduler scheduler, ModifierUse use,
                         SharedPreferences prefs, Callbacks callbacks) {
        super(context);
        this.sender = sender;
        this.scheduler = scheduler;
        this.use = use;
        this.prefs = prefs;
        this.callbacks = callbacks;

        setOrientation(VERTICAL);
        setLayoutDirection(LAYOUT_DIRECTION_LTR);
        setClickable(true);
        setMotionEventSplittingEnabled(true);

        header = new LinearLayout(context);
        header.setOrientation(VERTICAL);
        topBar = bar();
        tabBar = bar();
        header.addView(topBar, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(HEADER_DP)));

        KeyButton type = button("Type", KeyButton.TONE_PRIMARY, new Runnable() {
            @Override
            public void run() {
                KeysPanelView.this.callbacks.onTypeRequested();
            }
        });
        type.setIcon(KeyIcon.KEYBOARD, "Type on the phone keyboard");
        topBar.addView(type, new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));
        topSpacer = new View(context);
        topBar.addView(topSpacer, new LayoutParams(0, 1, 1f));

        String[] tabNames = {"Keys", "F-keys", "Combos", "Controller", "Options"};
        float[] tabWeights = {1f, 1.15f, 1.35f, 1.6f, 1.3f};
        for (int i = 0; i < tabs.length; i++) {
            final int index = i;
            tabs[i] = button(tabNames[i], KeyButton.TONE_TAB, new Runnable() {
                @Override
                public void run() {
                    showTab(index);
                }
            });
            tabBar.addView(tabs[i], new LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, tabWeights[i]));
        }

        Runnable release = new Runnable() {
            @Override
            public void run() {
                KeysPanelView.this.callbacks.onReleaseRequested();
            }
        };
        releaseButton = button("Release", KeyButton.TONE_GHOST, release);
        releaseButton.setContentDescription("Release all held keys");
        releaseButton.setMark(KeyButton.MARK_LOCKED);
        topBar.addView(releaseButton, new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));
        dockButton = button("", KeyButton.TONE_GHOST, new Runnable() {
            @Override
            public void run() {
                KeysPanelView.this.callbacks.onDockRequested(!dockTop);
            }
        });
        topBar.addView(dockButton, new LayoutParams(dp(44), ViewGroup.LayoutParams.MATCH_PARENT));
        topBar.addView(closeButton(), new LayoutParams(dp(44), ViewGroup.LayoutParams.MATCH_PARENT));
        addView(header, matchWrap());

        body = new BodyScroll(context);
        FrameLayout pageHolder = new FrameLayout(context);
        pageHolder.setMotionEventSplittingEnabled(true);
        for (int i = 0; i < pages.length; i++) {
            pages[i] = new KeyGrid(context);
            pageHolder.addView(pages[i], new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        body.addView(pageHolder, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        addView(body, matchWrap());

        builder = new ComboBuilder(context, new ComboBuilder.Callbacks() {
            @Override
            public void onSave(String combo) {
                addCombo(combo);
            }

            @Override
            public void onCancel() {
                setBuilding(false);
            }
        });
        builder.setVisibility(GONE);
        addView(builder, matchWrap());

        strip = new LinearLayout(context);
        strip.setOrientation(VERTICAL);
        strip.setMotionEventSplittingEnabled(true);
        typingRow = bar();
        input = createInput();
        LayoutParams inputLp = new LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        inputLp.setMargins(dp(2), dp(2), dp(2), dp(2));
        typingRow.addView(input, inputLp);

        KeyButton paste = button("Paste", KeyButton.TONE_KEY, new Runnable() {
            @Override
            public void run() {
                paste(false);
            }
        });
        paste.setOnLongClickListener(new OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                paste(true);
                return true;
            }
        });
        addToTypingRow(paste);
        sendButton = button("Enter", KeyButton.TONE_PRIMARY, new Runnable() {
            @Override
            public void run() {
                if (input.isLive()) {
                    input.forgetSentText();
                    engageModifiers();
                    KeysPanelView.this.sender.tap(KeyCodes.ENTER, 0);
                } else {
                    sendBuffer();
                }
            }
        });
        addToTypingRow(sendButton);
        stripRelease = button("Release", KeyButton.TONE_GHOST, release);
        stripRelease.setContentDescription("Release all held keys");
        stripRelease.setMark(KeyButton.MARK_LOCKED);
        addToTypingRow(stripRelease);
        KeyButton allKeys = button("Keys", KeyButton.TONE_GHOST, new Runnable() {
            @Override
            public void run() {
                KeysPanelView.this.callbacks.onKeysRequested();
            }
        });
        allKeys.setContentDescription("Hide the phone keyboard and show all keys");
        addToTypingRow(allKeys);
        typingRow.addView(closeButton(), new LayoutParams(dp(40), ViewGroup.LayoutParams.MATCH_PARENT));
        strip.addView(typingRow, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(STRIP_ROW_DP)));
        stripKeys = new KeyGrid(context);
        addKeys(stripKeys, STRIP_WIDE);
        addKeys(stripKeys, STRIP_NARROW);
        stripKeys.setRows(STRIP_WIDE, STRIP_NARROW);
        strip.addView(stripKeys, matchWrap());
        strip.setVisibility(GONE);
        addView(strip, matchWrap());

        addKeys(pages[TAB_KEYS], KEYS_WIDE);
        pages[TAB_KEYS].setRows(KEYS_WIDE, KEYS_NARROW);
        addKeys(pages[TAB_FUNCTION], FUNCTION_WIDE);
        pages[TAB_FUNCTION].setRows(FUNCTION_WIDE, FUNCTION_NARROW);
        pages[TAB_COMBOS].setPreferredRowCount(3, 5, dp(96));
        rebuildCombos();
        buildControllerPage();
        buildOptionsPage();

        sender.setListener(this);
        applyOptions();
        refreshActions();
        showTab(TAB_KEYS);
        onKeyStateChanged();
    }

    private int dp(float v) {
        return PanelStyle.dp(getContext(), v);
    }

    private static LayoutParams matchWrap() {
        return new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private LinearLayout bar() {
        LinearLayout bar = new LinearLayout(getContext());
        bar.setOrientation(HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setMotionEventSplittingEnabled(true);
        return bar;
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

    private KeyButton closeButton() {
        KeyButton close = button("", KeyButton.TONE_GHOST, new Runnable() {
            @Override
            public void run() {
                callbacks.onCloseRequested();
            }
        });
        close.setIcon(KeyIcon.CLOSE, "Close");
        return close;
    }

    private void addToTypingRow(KeyButton button) {
        typingRow.addView(button, new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private LiveTypingEditText createInput() {
        LiveTypingEditText field = new LiveTypingEditText(getContext());
        field.setSender(sender);
        field.setHintTextColor(0xFF8795C0);
        field.setTextColor(Color.WHITE);
        field.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        field.setGravity(Gravity.CENTER_VERTICAL);
        field.setPadding(dp(10), 0, dp(8), 0);
        GradientDrawable background = new GradientDrawable();
        background.setColor(PanelStyle.FIELD);
        background.setCornerRadius(dp(8));
        background.setStroke(dp(1), PanelStyle.FIELD_EDGE);
        field.setBackground(background);
        field.setFocusable(true);
        field.setFocusableInTouchMode(true);
        field.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                callbacks.onTypeRequested();
            }
        });
        field.setBufferAction(new Runnable() {
            @Override
            public void run() {
                sendBuffer();
            }
        });
        return field;
    }

    LiveTypingEditText getInput() {
        return input;
    }

    static String keyLabel(String name) {
        String label = KEY_LABELS.get(name);
        if (label != null) {
            return label;
        }
        return name.substring(0, 1).toUpperCase(Locale.ROOT) + name.substring(1);
    }

    static void decorate(KeyButton key, String name) {
        Integer icon = KEY_ICONS.get(name);
        if (icon != null) {
            key.setLabel("");
            key.setIcon(icon, keyLabel(name));
        }
    }

    private void addKeys(KeyGrid grid, String[] rows) {
        for (String row : rows) {
            for (String token : row.split(" ")) {
                int star = token.indexOf('*');
                String name = star < 0 ? token : token.substring(0, star);
                if (!grid.has(name)) {
                    grid.add(name, createKey(name));
                }
            }
        }
    }

    private KeyButton createKey(String name) {
        final int vk = KeyCodes.parseCombo(name)[0];
        KeyButton key = new KeyButton(getContext(), keyLabel(name),
                name.length() == 1 ? KeyButton.TONE_SOFT : KeyButton.TONE_KEY);
        decorate(key, name);
        int bit = KeyCodes.modifierBit(vk);
        if (bit != 0) {
            setUpModifier(key, bit);
        } else if (KEY_ICONS.containsKey(name) || vk == KeyCodes.BACKSPACE || vk == KeyCodes.DELETE) {
            setUpRepeat(key, vk);
        } else {
            setUpHold(key, vk);
        }
        return key;
    }

    private void setUpModifier(KeyButton key, final int bit) {
        ModifierGesture gesture = new ModifierGesture(sender, scheduler, use, bit,
                ViewConfiguration.getLongPressTimeout(), new Runnable() {
            @Override
            public void run() {
                forgetSentTextFor(bit);
            }
        });
        key.setGesture(gesture);
        key.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                forgetSentTextFor(bit);
                sender.modifierTap(bit);
            }
        });
        key.setOnLongClickListener(new OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                forgetSentTextFor(bit);
                sender.modifierLongPress(bit);
                return true;
            }
        });
        modifierGestures.add(gesture);
        modifierKeys.put(key, bit);
    }

    private void forgetSentTextFor(int modifierBit) {
        if (modifierBit != KeyboardPacket.MODIFIER_SHIFT) {
            input.forgetSentText();
        }
    }

    private boolean engageModifiers() {
        boolean engaged = false;
        for (ModifierGesture gesture : modifierGestures) {
            engaged |= gesture.engage();
        }
        return engaged;
    }

    private void tapKey(int vk) {
        input.forgetSentText();
        if (sender.isHeld(vk)) {
            sender.holdToggle(vk);
        } else {
            sender.tap(vk, 0);
        }
    }

    private void setUpHold(KeyButton key, final int vk) {
        key.setGesture(new HoldGesture(scheduler, ViewConfiguration.getLongPressTimeout(), new HoldGesture.Target() {
            @Override
            public boolean chordDown() {
                if (sender.isHeld(vk) || !engageModifiers()) {
                    return false;
                }
                input.forgetSentText();
                sender.press(vk);
                return true;
            }

            @Override
            public void chordUp() {
                sender.unpress(vk);
            }

            @Override
            public void tap() {
                tapKey(vk);
            }

            @Override
            public void longPress() {
                input.forgetSentText();
                sender.holdToggle(vk);
            }
        }));
        key.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                tapKey(vk);
            }
        });
        key.setOnLongClickListener(new OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                input.forgetSentText();
                sender.holdToggle(vk);
                return true;
            }
        });
        holdKeys.put(key, vk);
    }

    private void setUpRepeat(final KeyButton key, final int vk) {
        final RepeatGesture gesture = new RepeatGesture(scheduler, new RepeatGesture.Target() {
            @Override
            public void begin() {
                key.getParent().requestDisallowInterceptTouchEvent(true);
                input.forgetSentText();
                engageModifiers();
                if (repeatOwner == null) {
                    repeatOwner = this;
                    sender.repeatBegin(vk);
                } else {
                    sender.press(vk);
                }
            }

            @Override
            public void end() {
                if (repeatOwner == this) {
                    repeatOwner = null;
                    sender.repeatEnd();
                } else {
                    sender.unpress(vk);
                }
            }

            @Override
            public void tap() {
                input.forgetSentText();
                engageModifiers();
                sender.tap(vk, 0);
            }
        }, ViewConfiguration.get(getContext()).getScaledTouchSlop(), REPEAT_START_MS);
        key.setGesture(new KeyButton.Gesture() {
            @Override
            public void down(float x, float y) {
                gesture.down(x, y);
                if (typing || !body.canScroll()) {
                    scheduler.cancel(gesture);
                    gesture.run();
                }
            }

            @Override
            public void move(float x, float y, boolean inside) {
                gesture.move(x, y);
            }

            @Override
            public void up() {
                gesture.up();
            }

            @Override
            public void cancel() {
                gesture.cancel();
            }
        });
        key.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                input.forgetSentText();
                sender.tap(vk, 0);
            }
        });
    }

    private void buildOptionsPage() {
        KeyGrid page = pages[TAB_OPTIONS];
        page.setColumns(2, 1);
        input.setLive(prefs.getBoolean(PREF_LIVE_TYPING, true));
        enterAfterSend = prefs.getBoolean(PREF_ENTER_AFTER_SEND, true);
        unicodeChars = prefs.getBoolean(PREF_UNICODE_CHARS, false);
        shiftEnter = prefs.getBoolean(PREF_SHIFT_ENTER, false);
        input.setRaw(prefs.getBoolean(PREF_RAW_KEYBOARD, false));

        page.addView(new OptionRow(getContext(), "PC files", "Look through, download and send files").withTrailing(
                button("Open", KeyButton.TONE_KEY, new Runnable() {
                    @Override
                    public void run() {
                        if (actions != null) {
                            PanelActions target = actions;
                            callbacks.onCloseRequested();
                            target.browseFiles();
                        }
                    }
                })));
        liveRow = option("Send as I type", "Off: write first, then tap Send", PREF_LIVE_TYPING, new OptionRow.Toggle() {
            @Override
            public void onToggle(boolean on) {
                input.setLive(on);
            }
        });
        page.addView(liveRow);
        rawRow = option("No word suggestions", "Stops the phone correcting your words", PREF_RAW_KEYBOARD, new OptionRow.Toggle() {
            @Override
            public void onToggle(boolean on) {
                input.setRaw(on);
            }
        });
        page.addView(rawRow);
        enterAfterRow = option("Press Enter after Send", "Only used when typing is not sent live", PREF_ENTER_AFTER_SEND, new OptionRow.Toggle() {
            @Override
            public void onToggle(boolean on) {
                enterAfterSend = on;
            }
        });
        page.addView(enterAfterRow);
        charsRow = option("Send letters as text", "Fixes wrong letters; games may ignore it", PREF_UNICODE_CHARS, new OptionRow.Toggle() {
            @Override
            public void onToggle(boolean on) {
                unicodeChars = on;
            }
        });
        page.addView(charsRow);
        newlineRow = option("New lines use Shift+Enter", "Keeps chats from sending too early", PREF_SHIFT_ENTER, new OptionRow.Toggle() {
            @Override
            public void onToggle(boolean on) {
                shiftEnter = on;
            }
        });
        page.addView(newlineRow);
        page.addView(new OptionRow(getContext(), "Tip: hold a key to keep it down",
                "Tap it again to let go. Hold Paste to type the text out."));
    }

    private OptionRow option(String title, String detail, final String pref, final OptionRow.Toggle change) {
        return new OptionRow(getContext(), title, detail).withSwitch(new OptionRow.Toggle() {
            @Override
            public void onToggle(boolean on) {
                prefs.edit().putBoolean(pref, on).apply();
                change.onToggle(on);
                applyOptions();
            }
        });
    }

    private void applyOptions() {
        boolean live = input.isLive();
        sender.setUnicodeChars(unicodeChars);
        sender.setShiftEnterNewline(shiftEnter);
        liveRow.setChecked(live);
        rawRow.setChecked(input.isRaw());
        enterAfterRow.setChecked(enterAfterSend);
        enterAfterRow.setUsable(!live);
        charsRow.setChecked(unicodeChars);
        newlineRow.setChecked(shiftEnter);
        sendButton.setLabel(live ? "Enter" : "Send");
        refreshHint();
    }

    private void refreshHint() {
        boolean tight = narrow != null && narrow;
        if (tight && stripRelease.getVisibility() == VISIBLE) {
            input.setHint("Type");
        } else if (input.isLive()) {
            input.setHint("Type here");
        } else {
            input.setHint(tight ? "Write here" : "Write, then tap Send");
        }
    }

    private void buildControllerPage() {
        KeyGrid page = pages[TAB_CONTROLLER];
        page.setColumns(2, 1);
        padRow = new OptionRow(getContext(), "Game controller", null).withSwitch(new OptionRow.Toggle() {
            @Override
            public void onToggle(boolean on) {
                if (actions == null) {
                    return;
                }
                PanelActions target = actions;
                if (on) {
                    callbacks.onCloseRequested();
                }
                target.setPadOn(on);
                refreshActions();
            }
        }).asMain();
        page.addView(padRow);
        page.addView(new OptionRow(getContext(), "Button layout", "Keys, places, sizes and aim").withTrailing(
                button("Edit buttons", KeyButton.TONE_KEY, new Runnable() {
                    @Override
                    public void run() {
                        if (actions != null) {
                            PanelActions target = actions;
                            callbacks.onCloseRequested();
                            target.editPad();
                        }
                    }
                })));
        buildLoadouts(page);
        speedSlider = new SliderView(getContext(), "Look speed", 25, 300, 5, new SliderView.Listener() {
            @Override
            public void onValue(int value) {
                speedRow.setDetail(value + " %");
                if (actions != null) {
                    actions.setLookSpeed(value);
                }
            }
        });
        speedRow = new OptionRow(getContext(), "Look speed", "").withWideTrailing(speedSlider, 1.5f);
        page.addView(speedRow);
        touchClickRow = new OptionRow(getContext(), "Click by touching the screen", "").withSwitch(new OptionRow.Toggle() {
            @Override
            public void onToggle(boolean on) {
                if (actions != null) {
                    actions.setTouchClickOn(on);
                    refreshActions();
                }
            }
        });
        page.addView(touchClickRow);
        opacitySlider = new SliderView(getContext(), "Button visibility", 20, 100, 5, new SliderView.Listener() {
            @Override
            public void onValue(int value) {
                opacityRow.setDetail(value + " %");
                if (actions != null) {
                    actions.setPadOpacity(value);
                }
            }
        });
        opacityRow = new OptionRow(getContext(), "Button visibility", "").withWideTrailing(opacitySlider, 1.5f);
        page.addView(opacityRow);
        zoomReset = button("Reset zoom", KeyButton.TONE_KEY, new Runnable() {
            @Override
            public void run() {
                if (actions != null) {
                    actions.resetZoom();
                    refreshActions();
                }
            }
        });
        zoomRow = new OptionRow(getContext(), "Zoom", "").withTrailing(zoomReset);
        page.addView(zoomRow);
        zoomLockRow = new OptionRow(getContext(), "Lock zoom", "Two fingers no longer change it").withSwitch(new OptionRow.Toggle() {
            @Override
            public void onToggle(boolean on) {
                if (actions != null) {
                    actions.setZoomLocked(on);
                    refreshActions();
                }
            }
        });
        page.addView(zoomLockRow);
    }

    private void buildLoadouts(KeyGrid page) {
        loadoutList = new LoadoutList(getContext(), new LoadoutList.Callbacks() {
            @Override
            public void onLoadoutChosen(int index) {
                PanelActions target = actions;
                if (target.isPadOn()) {
                    callbacks.onCloseRequested();
                }
                target.selectLoadout(index);
                refreshActions();
            }

            @Override
            public void onPresetChosen(int preset) {
                actions.addLoadout(preset);
                refreshActions();
            }

            @Override
            public void onCopyChosen() {
                actions.copyLoadout();
                refreshActions();
                askLoadoutName();
            }
        });
        page.addFullWidth(loadoutList);
        LinearLayout buttons = bar();
        buttons.addView(button("Rename", KeyButton.TONE_KEY, new Runnable() {
            @Override
            public void run() {
                askLoadoutName();
            }
        }));
        loadoutDelete = button("Delete", KeyButton.TONE_KEY, new Runnable() {
            @Override
            public void run() {
                boolean sure = deleteArmed;
                setDeleteArmed(!sure);
                if (sure) {
                    actions.removeLoadout();
                    refreshActions();
                }
            }
        });
        buttons.addView(loadoutDelete);
        loadoutRow = new OptionRow(getContext(), "", "Loadout in use").withTrailing(buttons);
        page.addView(loadoutRow);
    }

    private final Runnable disarmDelete = new Runnable() {
        @Override
        public void run() {
            setDeleteArmed(false);
        }
    };

    private void setDeleteArmed(boolean armed) {
        scheduler.cancel(disarmDelete);
        deleteArmed = armed;
        loadoutDelete.setLabel(armed ? "Sure?" : "Delete");
        loadoutDelete.setMark(armed ? KeyButton.MARK_LOCKED : KeyButton.MARK_NONE);
        if (armed) {
            scheduler.schedule(disarmDelete, DELETE_CONFIRM_MS);
        }
    }

    private void askLoadoutName() {
        closeNameDialog();
        setDeleteArmed(false);
        final EditText field = new EditText(getContext());
        field.setSingleLine(true);
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        field.setImeOptions(EditorInfo.IME_ACTION_DONE);
        field.setFilters(new InputFilter[]{new InputFilter.LengthFilter(MAX_LOADOUT_NAME)});
        field.setSelectAllOnFocus(true);
        field.setText(actions.getLoadouts().get(actions.getLoadout()));
        final Runnable save = new Runnable() {
            @Override
            public void run() {
                if (actions != null) {
                    actions.renameLoadout(field.getText().toString());
                    refreshActions();
                }
            }
        };
        field.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override
            public boolean onEditorAction(TextView v, int action, KeyEvent event) {
                if (isNaming()) {
                    save.run();
                    closeNameDialog();
                }
                return true;
            }
        });
        nameDialog = new AlertDialog.Builder(getContext())
                .setTitle("Name this loadout")
                .setPositiveButton("Save", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        save.run();
                    }
                })
                .setNegativeButton("Cancel", null)
                .create();
        nameDialog.setView(field, dp(20), dp(8), dp(20), 0);
        if (nameDialog.getWindow() != null) {
            nameDialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE
                    | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        }
        nameDialog.show();
        field.requestFocus();
    }

    boolean isNaming() {
        return nameDialog != null && nameDialog.isShowing();
    }

    private void closeNameDialog() {
        if (nameDialog != null) {
            nameDialog.dismiss();
            nameDialog = null;
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        closeNameDialog();
        super.onDetachedFromWindow();
    }

    void setActions(PanelActions newActions) {
        actions = newActions;
        refreshActions();
    }

    void refreshActions() {
        tabs[TAB_CONTROLLER].setVisibility(actions == null ? GONE : VISIBLE);
        if (actions == null) {
            if (tab == TAB_CONTROLLER) {
                showTab(TAB_KEYS);
            }
            return;
        }
        boolean padOn = actions.isPadOn();
        padRow.setChecked(padOn);
        padRow.setDetail(padOn ? "On: buttons are on the screen" : "Off: turn on to play with buttons");
        List<String> loadouts = actions.getLoadouts();
        String loadout = loadouts.get(actions.getLoadout());
        loadoutList.show(loadouts, actions.getLoadout(), actions.getLoadoutPresets(), actions.canAddLoadout());
        if (!loadout.equals(shownLoadout)) {
            shownLoadout = loadout;
            loadoutRow.setTitle(loadout);
            setDeleteArmed(false);
        }
        loadoutDelete.setEnabled(actions.canRemoveLoadout());
        opacitySlider.setValue(actions.getPadOpacity());
        opacityRow.setDetail(opacitySlider.getValue() + " %");
        speedSlider.setValue(actions.getLookSpeed());
        speedRow.setDetail(speedSlider.getValue() + " %");
        touchClickRow.setChecked(actions.isTouchClickOn());
        touchClickRow.setDetail(actions.isTouchClickOn() ? "Tap to click, hold still to keep it pressed"
                : "Off: touching only moves the view");
        boolean zoom = actions.isZoomSupported();
        zoomRow.setVisibility(zoom ? VISIBLE : GONE);
        zoomLockRow.setVisibility(zoom ? VISIBLE : GONE);
        if (zoom) {
            int percent = Math.round(actions.getZoom() * 100);
            zoomRow.setTitle("Zoom " + percent + " %");
            zoomRow.setDetail(padOn ? "Off while the controller is on" : "Pinch with two fingers to zoom");
            zoomReset.setEnabled(percent != 100);
            zoomLockRow.setChecked(actions.isZoomLocked());
            zoomLockRow.setUsable(!padOn);
        }
    }

    void showTab(int index) {
        tab = index;
        for (int i = 0; i < tabs.length; i++) {
            tabs[i].setSelected(i == index);
            pages[i].setVisibility(i == index ? VISIBLE : GONE);
        }
        body.scrollTo(0, 0);
        refreshActionsIfShown();
    }

    private void refreshActionsIfShown() {
        if (tab == TAB_CONTROLLER) {
            refreshActions();
        }
    }

    int getTab() {
        return tab;
    }

    boolean isTyping() {
        return typing;
    }

    void arrange(int width, int height, boolean typingShape, boolean atTop, int cornerPad) {
        boolean narrowNow = PanelGeometry.isNarrow(width, PanelStyle.density(getContext()));
        if (narrow == null || narrow != narrowNow) {
            narrow = narrowNow;
            if (tabBar.getParent() != null) {
                ((ViewGroup) tabBar.getParent()).removeView(tabBar);
            }
            topSpacer.setVisibility(narrowNow ? VISIBLE : GONE);
            if (narrowNow) {
                header.addView(tabBar, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(HEADER_DP)));
            } else {
                topBar.addView(tabBar, 1, new LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
            }
            int bodyHeight = dp(narrowNow ? NARROW_BODY_DP : WIDE_BODY_DP);
            for (KeyGrid page : pages) {
                page.setMinimumHeight(bodyHeight);
            }
            refreshHint();
        }
        if (dockButton.getTag() == null || dockTop != atTop) {
            dockTop = atTop;
            dockButton.setTag(Boolean.TRUE);
            dockButton.setIcon(atTop ? KeyIcon.DOCK_BOTTOM : KeyIcon.DOCK_TOP,
                    atTop ? "Move to the bottom" : "Move to the top");
            float radius = dp(14);
            GradientDrawable card = new GradientDrawable();
            card.setColor(PanelStyle.CARD);
            card.setCornerRadii(atTop ? new float[]{0, 0, 0, 0, radius, radius, radius, radius}
                    : new float[]{radius, radius, radius, radius, 0, 0, 0, 0});
            card.setStroke(Math.max(1, dp(0.75f)), PanelStyle.CARD_EDGE);
            setBackground(card);
        }
        typing = typingShape;
        int side = dp(typing ? 4 : 6);
        int top = dp(typing ? 1 : 2) + (atTop ? cornerPad : 0);
        int bottom = dp(typing ? 1 : 4) + (atTop ? 0 : cornerPad);
        if (getPaddingLeft() != side || getPaddingTop() != top || getPaddingBottom() != bottom) {
            setPadding(side, top, side, bottom);
        }
        int room = height - top - bottom;
        applyVisibility();
        if (typing) {
            int rows = 1 + (narrowNow ? STRIP_NARROW.length : STRIP_WIDE.length);
            int row = Math.max(dp(STRIP_ROW_MIN_DP), Math.min(dp(STRIP_ROW_DP), room / rows));
            setHeight(typingRow, row);
            stripKeys.setMinRowHeight(row);
        } else if (building) {
            setHeight(builder, Math.min(room, dp(HEADER_DP) + dp(48) * (narrowNow ? 11 : 6)));
        } else {
            body.setMaxHeight(Math.max(dp(48), room - dp(HEADER_DP) * (narrowNow ? 2 : 1)));
        }
    }

    private static void setHeight(View view, int height) {
        ViewGroup.LayoutParams lp = view.getLayoutParams();
        if (lp.height != height) {
            lp.height = height;
            view.setLayoutParams(lp);
        }
    }

    private void applyVisibility() {
        header.setVisibility(typing || building ? GONE : VISIBLE);
        body.setVisibility(typing || building ? GONE : VISIBLE);
        builder.setVisibility(building && !typing ? VISIBLE : GONE);
        strip.setVisibility(typing ? VISIBLE : GONE);
    }

    boolean goBack() {
        if (building && !typing) {
            setBuilding(false);
            return true;
        }
        return false;
    }

    boolean isBuilding() {
        return building;
    }

    ComboBuilder getBuilder() {
        return builder;
    }

    private void setBuilding(boolean value) {
        building = value;
        builder.reset();
        callbacks.onShapeChanged();
    }

    void forgetSentText() {
        input.forgetSentText();
    }

    void cancelTouches() {
        cancelTouches(this);
        repeatOwner = null;
    }

    private static void cancelTouches(ViewGroup group) {
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            if (child instanceof KeyButton) {
                ((KeyButton) child).cancelTouch();
            } else if (child instanceof ViewGroup) {
                cancelTouches((ViewGroup) child);
            }
        }
    }

    void onClosed() {
        cancelTouches();
        closeNameDialog();
        setDeleteArmed(false);
        loadoutList.reset();
        building = false;
        builder.reset();
        if (input.isLive()) {
            input.forgetSentText();
            input.setText("");
        } else {
            input.keepDraft();
        }
    }

    private void paste(boolean asTyping) {
        engageModifiers();
        if (!input.pasteFromClipboard(asTyping)) {
            Toast.makeText(getContext(), "No text to paste", Toast.LENGTH_SHORT).show();
        }
    }

    private void sendBuffer() {
        CharSequence text = input.getText();
        if (text != null && text.length() > 0) {
            sender.paste(text);
        }
        if (enterAfterSend) {
            sender.tap(KeyCodes.ENTER, 0);
        }
        input.setText("");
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

    private void addCombo(String combo) {
        String normalized = KeyCodes.normalizeCombo(combo);
        if (normalized == null) {
            return;
        }
        List<String> list = customCombos();
        if (list.contains(normalized)) {
            Toast.makeText(getContext(), KeyCodes.label(normalized) + " is already there", Toast.LENGTH_SHORT).show();
        } else {
            list.add(normalized);
            saveCustomCombos(list);
            rebuildCombos();
        }
        setBuilding(false);
    }

    private void rebuildCombos() {
        KeyGrid page = pages[TAB_COMBOS];
        page.removeAllViews();
        for (String combo : customCombos()) {
            page.addView(comboButton(combo, "Hold to remove", true));
        }
        for (String[] preset : PRESET_COMBOS) {
            page.addView(comboButton(preset[0], preset[1], false));
        }
        KeyButton add = button("Add combo", KeyButton.TONE_SOFT, new Runnable() {
            @Override
            public void run() {
                setBuilding(true);
            }
        });
        add.setIcon(KeyIcon.PLUS, "Add combo");
        page.addView(add);
    }

    private KeyButton comboButton(final String combo, String detail, boolean custom) {
        final int[] vks = KeyCodes.parseCombo(combo);
        KeyButton key = button(KeyCodes.label(combo), KeyButton.TONE_KEY, new Runnable() {
            @Override
            public void run() {
                input.forgetSentText();
                engageModifiers();
                sender.combo(vks);
            }
        });
        key.setDetail(detail);
        if (custom) {
            key.setOnLongClickListener(new OnLongClickListener() {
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
        return key;
    }

    @Override
    public void onKeyStateChanged() {
        for (ModifierGesture gesture : modifierGestures) {
            gesture.stateChanged();
        }
        boolean held = false;
        for (Map.Entry<KeyButton, Integer> entry : modifierKeys.entrySet()) {
            int state = sender.modifierState(entry.getValue());
            entry.getKey().setMark(state == 2 ? KeyButton.MARK_LOCKED
                    : state == 1 ? KeyButton.MARK_ON : KeyButton.MARK_NONE);
            held |= state == 2;
        }
        for (Map.Entry<KeyButton, Integer> entry : holdKeys.entrySet()) {
            boolean down = sender.isHeld(entry.getValue());
            entry.getKey().setMark(down ? KeyButton.MARK_LOCKED : KeyButton.MARK_NONE);
            held |= down;
        }
        releaseButton.setVisibility(held ? VISIBLE : INVISIBLE);
        stripRelease.setVisibility(held ? VISIBLE : GONE);
        refreshHint();
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        super.onTouchEvent(event);
        return true;
    }

    private static final class BodyScroll extends ScrollView {
        private int maxHeight = Integer.MAX_VALUE;

        BodyScroll(Context context) {
            super(context);
            setMotionEventSplittingEnabled(true);
            setOverScrollMode(OVER_SCROLL_NEVER);
            setVerticalFadingEdgeEnabled(true);
        }

        void setMaxHeight(int px) {
            if (px != maxHeight) {
                maxHeight = px;
                requestLayout();
            }
        }

        boolean canScroll() {
            return getChildAt(0).getHeight() > getHeight();
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int size = MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.UNSPECIFIED
                    ? maxHeight : Math.min(MeasureSpec.getSize(heightMeasureSpec), maxHeight);
            super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(size, MeasureSpec.AT_MOST));
        }
    }
}
