package com.limelight.ui.files.text;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.text.Editable;
import android.text.InputType;
import android.text.Layout;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextWatcher;
import android.text.style.BackgroundColorSpan;
import android.text.style.ForegroundColorSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.AbsListView;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.TextView;

import com.limelight.files.FileItem;
import com.limelight.files.Problems;
import com.limelight.files.RemotePath;
import com.limelight.files.Sizes;
import com.limelight.files.TextParts;
import com.limelight.files.Transfers;
import com.limelight.ui.files.Desk;
import com.limelight.ui.files.FileActions;
import com.limelight.ui.files.Glyph;
import com.limelight.ui.files.Parts;
import com.limelight.ui.files.ProblemView;
import com.limelight.ui.files.Thumbs;
import com.limelight.ui.files.ViewerBar;
import com.limelight.ui.files.sheet.SheetAction;
import com.limelight.ui.keys.PanelStyle;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class TextViewer extends LinearLayout implements TextLoader.Listener {
    private static final String WRAP = "text_wrap";
    private static final String SIZE = "text_size";
    private static final String PLAIN = " txt md rtf log nfo ";
    private static final int SMALLEST = 11;
    private static final int LARGEST = 32;
    private static final int WIDEST_DP = 720;
    private static final int MOST_MATCHES = 5000;
    private static final int SETTLE_TRIES = 40;
    private static final int SETTLE_MOVES = 4;
    private static final int SETTLE_MS = 40;

    private final FileItem item;
    private final SharedPreferences prefs;
    private final TextLoader loader;
    private final TextParts text = new TextParts();
    private final Typeface face;
    private final ViewerBar bar;
    private final LinearLayout findBar;
    private final LinearLayout lookBar;
    private final EditText findBox;
    private final TextView findCount;
    private final TextView sizeWords;
    private final TextView wrapButton;
    private final WideFrame sideways;
    private final ListView list;
    private final ProgressBar busy;
    private final TextView end;
    private final ProblemView problem;
    private List<TextParts.Match> matches = new ArrayList<>();
    private String wanted = "";
    private int match;
    private int size;
    private boolean wrap;
    private boolean reaching;
    private float widest;

    private final BaseAdapter adapter = new BaseAdapter() {
        @Override
        public int getCount() {
            return text.count();
        }

        @Override
        public Object getItem(int position) {
            return text.get(position);
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public View getView(int position, View old, ViewGroup parent) {
            PartView view = old instanceof PartView ? (PartView) old : createPart();
            fill(view, position);
            return view;
        }
    };

    public TextViewer(Activity activity, Desk desk, Thumbs thumbs, FileActions actions, FileItem item, Runnable close) {
        super(activity);
        this.item = item;
        prefs = activity.getSharedPreferences(Transfers.PREFS, Context.MODE_PRIVATE);
        boolean plain = PLAIN.contains(" " + RemotePath.extension(item.name) + " ");
        face = plain && !RemotePath.extension(item.name).equals("log") ? Typeface.DEFAULT : Typeface.MONOSPACE;
        wrap = prefs.getBoolean(WRAP, true);
        size = prefs.getInt(SIZE, 16);
        setOrientation(VERTICAL);
        setBackgroundColor(Parts.BACK);
        setClickable(true);
        bar = new ViewerBar(activity, "Close text", close);
        bar.words(item.name, Sizes.size(item.size));
        bar.button(Glyph.SEARCH, "Find in this text", this::startFind);
        bar.button(Glyph.LETTERS, "Text size and lines", this::toggleLook);
        bar.button(Glyph.MORE, "More", () -> actions.viewerMenu(item, thumbs, Collections.emptyList()));
        addView(bar);

        findBar = Parts.row(activity);
        findBar.setMinimumHeight(Parts.dp(this, 56));
        findBar.setPadding(Parts.dp(this, 4), 0, Parts.dp(this, 4), 0);
        findBar.addView(Parts.icon(activity, Glyph.CLOSE, "Stop finding", v -> endFind()));
        findBox = new EditText(activity);
        findBox.setTextSize(16);
        findBox.setTextColor(PanelStyle.TEXT);
        findBox.setHintTextColor(PanelStyle.TEXT_DIM);
        findBox.setHint("Find in this text");
        findBox.setSingleLine(true);
        findBox.setBackground(null);
        findBox.setImeOptions(EditorInfo.IME_ACTION_SEARCH | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        findBox.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        findBox.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                find(s.toString());
            }
        });
        findBox.setOnEditorActionListener((view, action, event) -> {
            stepFind(1);
            return true;
        });
        findBar.addView(findBox, Parts.rest());
        findCount = Parts.text(activity, 13, PanelStyle.TEXT_DIM);
        findBar.addView(findCount);
        findBar.addView(Parts.icon(activity, Glyph.UP, "Previous match", v -> stepFind(-1)));
        findBar.addView(Parts.icon(activity, Glyph.DOWN, "Next match", v -> stepFind(1)));
        findBar.setVisibility(GONE);
        addView(findBar);

        lookBar = Parts.row(activity);
        lookBar.setBackgroundColor(Parts.BAR);
        lookBar.setPadding(Parts.dp(this, 12), Parts.dp(this, 8), Parts.dp(this, 12), Parts.dp(this, 8));
        lookBar.addView(sizeButton("A\u2212", "Smaller text", -1));
        sizeWords = Parts.text(activity, 14, PanelStyle.TEXT_DIM);
        sizeWords.setGravity(Gravity.CENTER);
        lookBar.addView(sizeWords, new LayoutParams(Parts.dp(this, 44), Parts.WRAP));
        lookBar.addView(sizeButton("A+", "Larger text", 1));
        lookBar.addView(new View(activity), new LayoutParams(0, 1, 1f));
        wrapButton = Parts.button(activity, "Fit lines to the screen", false, v -> toggleWrap());
        lookBar.addView(wrapButton);
        lookBar.setVisibility(GONE);
        addView(lookBar);

        FrameLayout frame = new FrameLayout(activity);
        addView(frame, new LayoutParams(Parts.FILL, 0, 1f));
        sideways = new WideFrame(activity);
        list = new ListView(activity);
        list.setDivider(null);
        list.setSelector(android.R.color.transparent);
        list.setItemsCanFocus(true);
        list.setFastScrollEnabled(true);
        end = Parts.text(activity, 13, PanelStyle.TEXT_DIM);
        end.setPadding(Parts.dp(this, 20), Parts.dp(this, 16), Parts.dp(this, 20), Parts.dp(this, 40));
        end.setLineSpacing(0, 1.2f);
        list.addFooterView(end, null, false);
        list.setAdapter(adapter);
        list.setOnScrollListener(new AbsListView.OnScrollListener() {
            @Override
            public void onScrollStateChanged(AbsListView view, int state) {
            }

            @Override
            public void onScroll(AbsListView view, int first, int shown, int total) {
                if (shown > 0 && first + shown >= total - 30) {
                    next();
                }
            }
        });
        sideways.addView(list, new FrameLayout.LayoutParams(Parts.FILL, Parts.FILL));
        frame.addView(sideways, Parts.filled());
        busy = new ProgressBar(activity);
        frame.addView(busy, Parts.placed(Parts.WRAP, Parts.WRAP, Gravity.CENTER));
        problem = new ProblemView(activity);
        problem.setBackgroundColor(Parts.BACK);
        frame.addView(problem, Parts.filled());
        showLook();
        loader = new TextLoader(desk, item, this);
        loader.next();
    }

    private TextView sizeButton(String words, String meaning, int by) {
        TextView button = Parts.button(getContext(), words, false, v -> resize(by));
        button.setTextSize(16);
        button.setContentDescription(meaning);
        return button;
    }

    private void next() {
        if (loader != null && problem.getVisibility() != VISIBLE) {
            loader.next();
        }
    }

    private PartView createPart() {
        PartView view = new PartView(getContext());
        view.setTextColor(PanelStyle.TEXT);
        view.setTypeface(face);
        view.setTextIsSelectable(true);
        view.setIncludeFontPadding(false);
        view.setLineSpacing(0, lines());
        view.setLayoutParams(new AbsListView.LayoutParams(Parts.FILL, Parts.WRAP));
        return view;
    }

    private float lines() {
        return face == Typeface.MONOSPACE ? 1.3f : 1.4f;
    }

    private int side() {
        int side = Parts.dp(this, 20);
        return wrap ? Math.max(side, (getWidth() - Parts.dp(this, WIDEST_DP)) / 2) : side;
    }

    private void fill(PartView view, int position) {
        view.part = position;
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, size);
        view.setHorizontallyScrolling(!wrap);
        int side = side();
        int gap = Math.round(view.getPaint().getFontMetricsInt(null) * (lines() - 1));
        view.setPadding(side, position == 0 ? Parts.dp(this, 12) : 0, side, gap);
        String words = text.get(position);
        if (wanted.isEmpty()) {
            view.setText(words);
            return;
        }
        SpannableString marked = new SpannableString(words);
        TextParts.Match now = matches.isEmpty() ? null : matches.get(match);
        for (int at = TextParts.find(words, wanted, 0); at >= 0; at = TextParts.find(words, wanted, at + wanted.length())) {
            boolean current = now != null && now.part == position && now.start == at;
            marked.setSpan(new BackgroundColorSpan(current ? PanelStyle.LIGHT : 0xFF4A4A4A), at, at + wanted.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            if (current) {
                marked.setSpan(new ForegroundColorSpan(PanelStyle.TEXT_DARK), at, at + wanted.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
        }
        view.setText(marked);
    }

    @Override
    public void onText(String piece) {
        busy.setVisibility(GONE);
        int before = text.count();
        text.add(piece);
        if (!wrap) {
            measure(before);
        }
        adapter.notifyDataSetChanged();
        end.setText(loader.hasMore() ? "Loading more\u2026" : loader.isCut()
                ? "Only the first " + Sizes.size(TextLoader.MOST) + " are shown here. Download the file to see all of it."
                : text.count() == 0 ? "This file is empty." : "");
        if (!wanted.isEmpty()) {
            int known = matches.size();
            matches = text.matches(wanted, MOST_MATCHES);
            if (matches.size() > known && (known == 0 || reaching)) {
                match = known;
                reaching = false;
                adapter.notifyDataSetChanged();
                goToMatch();
            } else if (loader.hasMore() && (matches.isEmpty() || reaching)) {
                next();
            } else if (reaching) {
                reaching = false;
                match = 0;
                adapter.notifyDataSetChanged();
                goToMatch();
            }
            showFound();
        }
    }

    @Override
    public void onStopped(Exception e) {
        busy.setVisibility(GONE);
        String code = Problems.code(e);
        problem.show(Glyph.WARNING, Problems.title(code), Problems.text(code), Collections.singletonList(new SheetAction(null, "Try again", () -> {
            problem.hide();
            Parts.show(busy, text.count() == 0);
            loader.next();
        })));
    }

    private void toggleLook() {
        Parts.show(lookBar, lookBar.getVisibility() != VISIBLE);
    }

    private void showLook() {
        sizeWords.setText(Integer.toString(size));
        wrapButton.setTextColor(wrap ? PanelStyle.TEXT_DARK : PanelStyle.TEXT);
        wrapButton.setBackground(Parts.press(getContext(), wrap ? PanelStyle.LIGHT : Parts.TILE, 12));
        wrapButton.setContentDescription("Fit lines to the screen, " + (wrap ? "on" : "off"));
        sideways.setRoom(wrap ? 0 : Math.round(widest) + 2 * Parts.dp(this, 20) + 2);
    }

    private void measure(int from) {
        TextView probe = createPart();
        probe.setTextSize(TypedValue.COMPLEX_UNIT_SP, size);
        for (int i = from; i < text.count(); i++) {
            widest = Math.max(widest, Layout.getDesiredWidth(text.get(i), probe.getPaint()));
        }
        post(this::showLook);
    }

    private void resize(int by) {
        size = Math.max(SMALLEST, Math.min(LARGEST, size + by * (size >= 20 ? 2 : 1)));
        prefs.edit().putInt(SIZE, size).apply();
        relook();
    }

    private void toggleWrap() {
        wrap = !wrap;
        prefs.edit().putBoolean(WRAP, wrap).apply();
        relook();
    }

    private void relook() {
        int position = list.getFirstVisiblePosition();
        widest = 0;
        if (!wrap) {
            measure(0);
        }
        sideways.scrollTo(0, 0);
        showLook();
        adapter.notifyDataSetChanged();
        list.setSelection(position);
    }

    private InputMethodManager keyboard() {
        return (InputMethodManager) getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
    }

    private void startFind() {
        Parts.show(bar, false);
        Parts.show(lookBar, false);
        Parts.show(findBar, true);
        findBox.requestFocus();
        findBox.post(() -> keyboard().showSoftInput(findBox, 0));
        showFound();
    }

    public boolean endFind() {
        if (findBar.getVisibility() != VISIBLE) {
            return false;
        }
        keyboard().hideSoftInputFromWindow(findBox.getWindowToken(), 0);
        findBox.setText("");
        Parts.show(findBar, false);
        Parts.show(bar, true);
        return true;
    }

    public void find(String words) {
        wanted = words;
        reaching = false;
        matches = text.matches(words, MOST_MATCHES);
        match = 0;
        int first = list.getFirstVisiblePosition();
        while (match < matches.size() && matches.get(match).part < first) {
            match++;
        }
        match = match >= matches.size() ? 0 : match;
        adapter.notifyDataSetChanged();
        showFound();
        if (!matches.isEmpty()) {
            goToMatch();
        } else if (!words.isEmpty()) {
            next();
        }
    }

    private void showFound() {
        findCount.setText(wanted.isEmpty() ? "" : reaching || matches.isEmpty() && loader.hasMore() ? "Looking\u2026" : matches.isEmpty() ? "Not found"
                : loader.hasMore() || matches.size() >= MOST_MATCHES ? "Match " + (match + 1) : match + 1 + " of " + matches.size());
    }

    private void stepFind(int by) {
        if (matches.isEmpty() || reaching) {
            return;
        }
        if (match + by >= matches.size() && loader.hasMore()) {
            reaching = true;
            showFound();
            next();
            return;
        }
        match = (match + by + matches.size()) % matches.size();
        adapter.notifyDataSetChanged();
        showFound();
        goToMatch();
    }

    private void goToMatch() {
        TextParts.Match to = matches.get(match);
        list.setSelection(to.part);
        settle(to, SETTLE_TRIES, SETTLE_MOVES);
    }

    private boolean isCurrent(TextParts.Match one) {
        if (match >= matches.size()) {
            return false;
        }
        TextParts.Match now = matches.get(match);
        return now.part == one.part && now.start == one.start;
    }

    public boolean isFoundVisible() {
        if (match >= matches.size()) {
            return false;
        }
        TextParts.Match now = matches.get(match);
        PartView view = shown(now.part);
        Layout layout = view == null ? null : view.getLayout();
        if (layout == null) {
            return false;
        }
        int line = layout.getLineForOffset(now.start);
        int top = view.getTop() + view.getPaddingTop();
        return top + layout.getLineTop(line) >= 0 && top + layout.getLineBottom(line) <= list.getHeight();
    }

    private void settle(TextParts.Match to, int tries, int moves) {
        list.postDelayed(() -> {
            if (!isCurrent(to) || tries == 0 || moves == 0) {
                return;
            }
            PartView view = shown(to.part);
            Layout layout = view == null || list.isLayoutRequested() ? null : view.getLayout();
            if (layout == null) {
                settle(to, tries - 1, moves);
            } else {
                int line = view.getPaddingTop() + layout.getLineTop(layout.getLineForOffset(to.start));
                int wantedTop = list.getHeight() / 4 - line;
                if (Math.abs(view.getTop() - wantedTop) > line(layout)) {
                    list.setSelectionFromTop(to.part, wantedTop);
                }
                if (!wrap) {
                    sideways.scrollTo(Math.max(0, (int) layout.getPrimaryHorizontal(to.start) - getWidth() / 3), 0);
                }
                settle(to, tries - 1, moves - 1);
            }
        }, SETTLE_MS);
    }

    private static int line(Layout layout) {
        return layout.getLineBottom(0) - layout.getLineTop(0);
    }

    private PartView shown(int part) {
        for (int i = 0; i < list.getChildCount(); i++) {
            View child = list.getChildAt(i);
            if (child instanceof PartView && ((PartView) child).part == part) {
                return (PartView) child;
            }
        }
        return null;
    }

    public int getPartCount() {
        return text.count();
    }

    public String getPart(int number) {
        return text.get(number);
    }

    public CharSequence getFound() {
        return findCount.getText();
    }

    public FileItem getItem() {
        return item;
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        super.onSizeChanged(w, h, oldW, oldH);
        if (w != oldW) {
            post(() -> {
                showLook();
                adapter.notifyDataSetChanged();
            });
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        loader.close();
        super.onDetachedFromWindow();
    }
}
