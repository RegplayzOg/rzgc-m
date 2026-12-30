package com.limelight.ui.files;

import com.limelight.preferences.PreferenceConfiguration;
import android.preference.PreferenceManager;
import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.database.Cursor;
import android.graphics.Insets;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.DocumentsContract;
import android.provider.OpenableColumns;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import com.limelight.LimeLog;
import com.limelight.files.FileItem;
import com.limelight.files.FileKind;
import com.limelight.files.FileOrder;
import com.limelight.files.FileProvider;
import com.limelight.files.PcLink;
import com.limelight.files.PhoneStore;
import com.limelight.files.Problems;
import com.limelight.files.RemoteFiles;
import com.limelight.files.RemotePath;
import com.limelight.files.Sizes;
import com.limelight.files.Transfer;
import com.limelight.files.TransferText;
import com.limelight.files.Transfers;
import com.limelight.nvstream.http.ComputerDetails;
import com.limelight.ui.keys.PanelStyle;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;

public class FilesActivity extends Activity implements Desk, Transfers.Listener {
    private static final String PREF_ORDER = "order";
    private static final String PREF_GRID = "grid";
    private static final String PREF_HIDDEN = "hidden";
    private static final String STATE_PATH = "path";
    private static final int PICK_FILES = 1;
    private static final int ASK_PERMISSION = 2;
    private static final int GRID_CELL_DP = 112;
    private static final long JOB_CHECK_MS = 400;
    private static final long SPINNER_DELAY_MS = 180;
    private static final long TEXT_LIMIT = 8L << 20;

    private static final class Spot {
        final String path;
        final String query;
        RemoteFiles.Listing listing;
        int position;
        int offset;

        Spot(String path, String query) {
            this.path = path;
            this.query = query;
        }
    }

    private static final class Task {
        final String label;
        final Runnable action;

        Task(String label, Runnable action) {
            this.label = label;
            this.action = action;
        }
    }

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService loader = Executors.newSingleThreadExecutor();
    private final ExecutorService workers = Executors.newFixedThreadPool(2);
    private final List<Spot> trail = new ArrayList<>();
    private final Set<String> chosen = new LinkedHashSet<>();
    private final List<String> held = new ArrayList<>();

    private PcLink pc;
    private Transfers transfers;
    private SharedPreferences prefs;
    private RemoteFiles.Places places;
    private Thumbs thumbs;
    private ItemAdapter adapter;
    private FileOrder order;
    private boolean gridOn;
    private boolean showHidden;
    private boolean holdToMove;
    private String filter;
    private String job;
    private int turn;
    private int lastDone = -1;
    private boolean gone;

    private FrameLayout root;
    private FrameLayout overlay;
    private LinearLayout top;
    private LinearLayout titleWords;
    private TextView title;
    private TextView subtitle;
    private EditText searchBox;
    private ImageView backButton;
    private ImageView searchButton;
    private ImageView viewButton;
    private ImageView moreButton;
    private HorizontalScrollView crumbScroll;
    private LinearLayout crumbs;
    private HomeView home;
    private GridView files;
    private LinearLayout message;
    private TextView messageTitle;
    private TextView messageText;
    private TextView messageButton;
    private ProgressBar spinner;
    private ImageView addButton;
    private LinearLayout choiceBar;
    private Strip searchStrip;
    private Strip pasteStrip;
    private Strip jobStrip;
    private Strip transferStrip;

    private final Runnable showSpinner = new Runnable() {
        @Override
        public void run() {
            spinner.setVisibility(View.VISIBLE);
        }
    };

    public static void open(Activity from, ComputerDetails computer) {
        Intent intent = new Intent(from, FilesActivity.class);
        PcLink.describe(intent, computer);
        from.startActivity(intent);
    }

    protected boolean isOverStream() {
        return false;
    }

    protected PcLink createLink() {
        return PcLink.read(getIntent());
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        pc = createLink();
        setTitle("Files on " + pc.name);
        transfers = Transfers.get(this);
        prefs = getSharedPreferences(Transfers.PREFS, MODE_PRIVATE);
        order = FileOrder.read(prefs.getString(PREF_ORDER, null));
        gridOn = prefs.getBoolean(PREF_GRID, false);
        showHidden = prefs.getBoolean(PREF_HIDDEN, false);
        thumbs = new Thumbs(() -> pc.files(this));
        adapter = new ItemAdapter(this, thumbs, chosen, this::showMenu);
        build();
        trail.add(new Spot(null, null));
        String path = state == null ? null : state.getString(STATE_PATH);
        if (path != null) {
            trail.add(new Spot(path, null));
        }
        transfers.addListener(this);
        load();
    }

    private void build() {
        root = new FrameLayout(this);
        root.setBackgroundColor(Parts.BACK);
        LinearLayout page = Parts.column(this);
        root.addView(page, new FrameLayout.LayoutParams(Parts.FILL, Parts.FILL));
        overlay = new FrameLayout(this);
        overlay.setVisibility(View.GONE);
        root.addView(overlay, new FrameLayout.LayoutParams(Parts.FILL, Parts.FILL));

        top = Parts.column(this);
        LinearLayout bar = Parts.row(this);
        bar.setMinimumHeight(Parts.dp(bar, 56));
        bar.setPadding(Parts.dp(bar, 4), 0, Parts.dp(bar, 4), 0);
        backButton = Parts.icon(this, Glyph.BACK, "Back", v -> onBackPressed());
        bar.addView(backButton);
        titleWords = Parts.column(this);
        title = Parts.line(this, 17, PanelStyle.TEXT, TextUtils.TruncateAt.MIDDLE);
        subtitle = Parts.line(this, 12, PanelStyle.TEXT_DIM, TextUtils.TruncateAt.END);
        titleWords.addView(title);
        titleWords.addView(subtitle, Parts.spaced(this, Parts.FILL, Parts.WRAP, 0, 2));
        LinearLayout.LayoutParams rest = Parts.rest();
        rest.leftMargin = Parts.dp(bar, 4);
        bar.addView(titleWords, rest);
        bar.addView(createSearchBox(), Parts.rest());
        searchButton = Parts.icon(this, Glyph.SEARCH, "Search this folder", v -> startSearch());
        bar.addView(searchButton);
        viewButton = Parts.icon(this, Glyph.GRID, "Show as grid", v -> toggleGrid());
        bar.addView(viewButton);
        moreButton = Parts.icon(this, Glyph.MORE, "More", v -> showPageMenu());
        bar.addView(moreButton);
        top.addView(bar);
        crumbScroll = new HorizontalScrollView(this);
        crumbScroll.setHorizontalScrollBarEnabled(false);
        crumbs = Parts.row(this);
        crumbs.setPadding(Parts.dp(bar, 8), 0, Parts.dp(bar, 16), 0);
        crumbScroll.addView(crumbs);
        top.addView(crumbScroll, new LinearLayout.LayoutParams(Parts.FILL, Parts.dp(bar, 40)));
        page.addView(top);

        FrameLayout middle = new FrameLayout(this);
        page.addView(middle, new LinearLayout.LayoutParams(Parts.FILL, 0, 1f));
        home = new HomeView(this, this::go);
        middle.addView(home);
        files = new GridView(this) {
            @Override
            protected void onSizeChanged(int w, int h, int oldW, int oldH) {
                super.onSizeChanged(w, h, oldW, oldH);
                if (w != oldW) {
                    post(FilesActivity.this::fitColumns);
                }
            }
        };
        files.setAdapter(adapter);
        files.setClipToPadding(false);
        files.setPadding(0, 0, 0, Parts.dp(files, 88));
        files.setFastScrollEnabled(true);
        files.setOnItemClickListener((parent, view, position, id) -> tap(adapter.getItem(position)));
        files.setOnItemLongClickListener((parent, view, position, id) -> {
            choose(adapter.getItem(position));
            return true;
        });
        middle.addView(files);
        buildMessage(middle);
        spinner = new ProgressBar(this);
        middle.addView(spinner, new FrameLayout.LayoutParams(Parts.WRAP, Parts.WRAP, Gravity.CENTER));
        addButton = Parts.icon(this, Glyph.PLUS, "Add files or a folder", v -> showAddMenu());
        addButton.setImageDrawable(new Glyph(this, Glyph.PLUS, 24, PanelStyle.TEXT_DARK));
        addButton.setBackground(Parts.press(this, PanelStyle.LIGHT, 18));
        addButton.setElevation(Parts.dp(files, 4));
        int side = Parts.dp(files, 56);
        FrameLayout.LayoutParams corner = new FrameLayout.LayoutParams(side, side, Gravity.BOTTOM | Gravity.END);
        corner.setMargins(0, 0, Parts.dp(files, 16), Parts.dp(files, 16));
        middle.addView(addButton, corner);

        searchStrip = new Strip(this);
        pasteStrip = new Strip(this);
        jobStrip = new Strip(this);
        transferStrip = new Strip(this);
        choiceBar = Parts.row(this);
        choiceBar.setBackgroundColor(Parts.BAR);
        choiceBar.setVisibility(View.GONE);
        page.addView(searchStrip);
        page.addView(pasteStrip);
        page.addView(jobStrip);
        page.addView(transferStrip);
        page.addView(choiceBar, new LinearLayout.LayoutParams(Parts.FILL, Parts.dp(files, 60)));
        setContentView(root);
        fitScreen();
    }

    private void fitScreen() {
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                | WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN);
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            root.setFitsSystemWindows(true);
            return;
        }
        getWindow().setDecorFitsSystemWindows(false);
        getWindow().getAttributes().layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            Insets safe = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout()
                    | WindowInsets.Type.ime());
            view.setPadding(safe.left, safe.top, safe.right, safe.bottom);
            return WindowInsets.CONSUMED;
        });
    }

    private EditText createSearchBox() {
        searchBox = new EditText(this);
        searchBox.setTextSize(16);
        searchBox.setTextColor(PanelStyle.TEXT);
        searchBox.setHintTextColor(PanelStyle.TEXT_DIM);
        searchBox.setHint("Search this folder");
        searchBox.setSingleLine(true);
        searchBox.setBackground(null);
        searchBox.setImeOptions(EditorInfo.IME_ACTION_SEARCH | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        searchBox.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        searchBox.setVisibility(View.GONE);
        searchBox.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                if (filter != null) {
                    filter = s.toString().trim();
                    showListing(here());
                }
            }
        });
        searchBox.setOnEditorActionListener((view, action, event) -> {
            if (event == null || event.getAction() == KeyEvent.ACTION_DOWN) {
                searchDeep();
            }
            return true;
        });
        return searchBox;
    }

    private void buildMessage(FrameLayout parent) {
        message = Parts.column(this);
        message.setGravity(Gravity.CENTER_HORIZONTAL);
        int side = Parts.dp(message, 32);
        message.setPadding(side, side, side, side);
        messageTitle = Parts.text(this, 18, PanelStyle.TEXT);
        messageTitle.setGravity(Gravity.CENTER);
        messageText = Parts.text(this, 14, PanelStyle.TEXT_DIM);
        messageText.setGravity(Gravity.CENTER);
        messageText.setLineSpacing(0, 1.2f);
        messageText.setMaxWidth(Parts.dp(message, 420));
        messageButton = Parts.button(this, "Try again", true, v -> load());
        message.addView(messageTitle, Parts.spaced(this, Parts.WRAP, Parts.WRAP, 0, 0));
        message.addView(messageText, Parts.spaced(this, Parts.WRAP, Parts.WRAP, 0, 10));
        message.addView(messageButton, Parts.spaced(this, Parts.WRAP, Parts.WRAP, 0, 20));
        message.setVisibility(View.GONE);
        parent.addView(message, new FrameLayout.LayoutParams(Parts.FILL, Parts.WRAP, Gravity.CENTER));
    }

    private Spot here() {
        return trail.get(trail.size() - 1);
    }

    private boolean isHome() {
        return here().path == null;
    }

    private boolean canWrite() {
        return places != null && places.canWrite;
    }

    private boolean canOpenOnPc() {
        return places != null && places.canOpen;
    }

    private void keepScroll() {
        Spot spot = here();
        View first = files.getChildAt(0);
        spot.position = files.getFirstVisiblePosition();
        spot.offset = first == null ? 0 : first.getTop();
    }

    private void go(String path) {
        keepScroll();
        endSearch();
        chosen.clear();
        trail.add(new Spot(path, null));
        load();
    }

    private void load() {
        Spot spot = here();
        int ticket = ++turn;
        boolean known = spot.path == null ? places != null : spot.listing != null;
        main.removeCallbacks(showSpinner);
        spinner.setVisibility(View.GONE);
        message.setVisibility(View.GONE);
        if (known) {
            showContent(spot);
        } else {
            home.setVisibility(View.GONE);
            files.setVisibility(View.GONE);
            main.postDelayed(showSpinner, SPINNER_DELAY_MS);
        }
        updateBars();
        if (known && spot.query != null) {
            return;
        }
        ask(loader, remote -> {
            if (ticket != turn) {
                return null;
            }
            if (spot.path == null) {
                return remote.places();
            }
            if (places == null) {
                places = remote.places();
            }
            return spot.query != null ? remote.search(spot.path, spot.query) : remote.list(spot.path);
        }, value -> {
            if (ticket != turn || value == null) {
                return;
            }
            loaded();
            if (value instanceof RemoteFiles.Places) {
                places = (RemoteFiles.Places) value;
            } else {
                spot.listing = (RemoteFiles.Listing) value;
            }
            showContent(spot);
            updateBars();
        }, problem -> {
            if (ticket != turn) {
                return;
            }
            loaded();
            if (known && !Problems.isFinal(problem)) {
                toast(Problems.text(problem));
                return;
            }
            spot.listing = null;
            home.setVisibility(View.GONE);
            files.setVisibility(View.GONE);
            String code = Problems.code(problem);
            say(Problems.title(code), Problems.text(code), true);
            updateBars();
        });
    }

    private void loaded() {
        main.removeCallbacks(showSpinner);
        spinner.setVisibility(View.GONE);
        message.setVisibility(View.GONE);
    }

    private void say(String words, String detail, boolean retry) {
        messageTitle.setText(words);
        messageText.setText(detail);
        Parts.show(messageText, !detail.isEmpty());
        Parts.show(messageButton, retry);
        message.setVisibility(View.VISIBLE);
    }

    private void showContent(Spot spot) {
        if (spot.path == null) {
            files.setVisibility(View.GONE);
            home.setVisibility(View.VISIBLE);
            home.show(places);
            return;
        }
        home.setVisibility(View.GONE);
        files.setVisibility(View.VISIBLE);
        boolean moved = files.getTag() != spot;
        files.setTag(spot);
        showListing(spot);
        if (moved) {
            files.setSelection(spot.position);
            if (spot.position > 0 || spot.offset != 0) {
                files.post(() -> files.scrollListBy(files.getChildCount() == 0 ? 0 : files.getChildAt(0).getTop() - spot.offset));
            }
        }
    }

    private void showListing(Spot spot) {
        if (spot.listing == null) {
            return;
        }
        List<FileItem> items = new ArrayList<>();
        String wanted = filter == null ? "" : filter.toLowerCase(Locale.getDefault());
        for (FileItem item : spot.listing.items) {
            if ((showHidden || !item.hidden) && (wanted.isEmpty() || item.name.toLowerCase(Locale.getDefault()).contains(wanted))) {
                items.add(item);
            }
        }
        Collections.sort(items, order);
        Set<String> still = new LinkedHashSet<>();
        for (FileItem item : items) {
            if (chosen.contains(item.path())) {
                still.add(item.path());
            }
        }
        chosen.retainAll(still);
        adapter.setGrid(gridOn);
        fitColumns();
        adapter.show(items, spot.query != null);
        message.setVisibility(View.GONE);
        if (items.isEmpty()) {
            if (spot.query != null || !wanted.isEmpty()) {
                say("Nothing found", spot.query == null ? "Nothing in this folder has that in its name." : "", false);
            } else {
                int hidden = spot.listing.items.size();
                say("Empty folder", hidden > 0 ? Sizes.count(hidden, "hidden item") + " not shown." : "", false);
            }
        }
        updateBars();
    }

    private void fitColumns() {
        int wanted = gridOn ? Math.max(2, files.getWidth() / Parts.dp(files, GRID_CELL_DP)) : 1;
        if (files.getNumColumns() != wanted) {
            files.setNumColumns(wanted);
        }
    }

    private void refresh() {
        for (Spot spot : trail) {
            if (spot != here()) {
                spot.listing = null;
            }
        }
        load();
    }

    private void updateBars() {
        Spot spot = here();
        boolean choosing = !chosen.isEmpty();
        boolean searching = filter != null;
        boolean ready = spot.path != null && spot.listing != null;
        Parts.show(titleWords, !searching || choosing);
        Parts.show(searchBox, searching && !choosing);
        Parts.show(searchButton, ready && !choosing && !searching && spot.query == null);
        Parts.show(viewButton, ready && !searching || choosing);
        Parts.show(moreButton, !searching && !choosing);
        if (choosing) {
            Parts.change(backButton, Glyph.CLOSE, "Stop selecting");
            Parts.change(viewButton, Glyph.CHECK, "Select everything");
            title.setText(chosen.size() + " selected");
            long size = 0;
            for (FileItem item : chosenItems()) {
                size += item.size;
            }
            subtitle.setText(size == 0 ? "" : Sizes.size(size));
        } else {
            Parts.change(backButton, isHome() ? Glyph.CLOSE : Glyph.BACK, isHome() ? "Close files" : "Back");
            Parts.change(viewButton, gridOn ? Glyph.LIST : Glyph.GRID, gridOn ? "Show as list" : "Show as grid");
            title.setText(spot.path == null ? pc.name : spot.query != null ? "Found \"" + spot.query + "\"" : RemotePath.name(spot.path));
            subtitle.setText(spot.path == null ? "Files on this PC" : !ready ? "" : Sizes.count(adapter.getCount(), "item")
                    + (spot.listing.more ? ", there are more" : ""));
        }
        Parts.show(subtitle, subtitle.length() > 0);
        showCrumbs(spot);
        Parts.show(addButton, ready && canWrite() && !choosing && !searching && spot.query == null && held.isEmpty());
        searchStrip.setVisibility(searching && !choosing ? View.VISIBLE : View.GONE);
        if (searching) {
            searchStrip.progress(-1);
            searchStrip.words(filter.isEmpty() ? "Type part of a name" : (adapter.getCount() == 1 ? "1 match"
                    : adapter.getCount() + " matches") + " in this folder", "");
            searchStrip.buttons(null, null, filter.isEmpty() ? null : "Search subfolders too", v -> searchDeep());
        }
        updatePaste(ready && spot.query == null && !choosing);
        updateChoices(choosing);
    }

    private void showCrumbs(Spot spot) {
        Parts.show(crumbScroll, spot.path != null && chosen.isEmpty() && filter == null);
        if (spot.path == null || spot.path.equals(crumbs.getTag())) {
            return;
        }
        crumbs.setTag(spot.path);
        crumbs.removeAllViews();
        addCrumb(pc.name, null, false);
        List<RemotePath.Crumb> parts = RemotePath.crumbs(spot.path);
        for (int i = 0; i < parts.size(); i++) {
            TextView arrow = Parts.text(this, 14, PanelStyle.TEXT_DIM);
            arrow.setText("›");
            arrow.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            crumbs.addView(arrow);
            addCrumb(parts.get(i).name, parts.get(i).path, i == parts.size() - 1);
        }
        crumbScroll.post(() -> crumbScroll.fullScroll(View.FOCUS_RIGHT));
    }

    private void addCrumb(String words, String path, boolean last) {
        TextView crumb = Parts.line(this, 13, last ? PanelStyle.TEXT : PanelStyle.TEXT_DIM, TextUtils.TruncateAt.MIDDLE);
        crumb.setText(words);
        crumb.setMaxWidth(Parts.dp(crumb, 180));
        crumb.setGravity(Gravity.CENTER);
        crumb.setPadding(Parts.dp(crumb, 10), 0, Parts.dp(crumb, 10), 0);
        if (!last) {
            crumb.setBackground(Parts.press(this, 0, 8));
            crumb.setOnClickListener(v -> go(path));
        }
        crumbs.addView(crumb, new LinearLayout.LayoutParams(Parts.WRAP, Parts.FILL));
    }

    private void startSearch() {
        filter = "";
        searchBox.setText("");
        updateBars();
        searchBox.requestFocus();
        searchBox.post(() -> keyboard().showSoftInput(searchBox, 0));
    }

    private InputMethodManager keyboard() {
        return (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
    }

    private void endSearch() {
        if (filter != null) {
            filter = null;
            searchBox.setText("");
            keyboard().hideSoftInputFromWindow(searchBox.getWindowToken(), 0);
        }
    }

    private void searchDeep() {
        String words = filter;
        if (words == null || words.isEmpty()) {
            return;
        }
        String path = here().path;
        keepScroll();
        endSearch();
        chosen.clear();
        trail.add(new Spot(path, words));
        load();
    }

    private void toggleGrid() {
        if (!chosen.isEmpty()) {
            for (FileItem item : adapter.getItems()) {
                chosen.add(item.path());
            }
            adapter.notifyDataSetChanged();
            updateBars();
            return;
        }
        gridOn = !gridOn;
        prefs.edit().putBoolean(PREF_GRID, gridOn).apply();
        int position = files.getFirstVisiblePosition();
        showListing(here());
        files.setSelection(position);
    }

    private void tap(FileItem item) {
        if (!chosen.isEmpty()) {
            choose(item);
        } else if (item.isFolder) {
            go(item.path());
        } else if (FileKind.isViewablePicture(item.name)) {
            viewPicture(item);
        } else if (item.kind() == FileKind.TEXT && item.size <= TEXT_LIMIT) {
            viewText(item);
        } else {
            showMenu(item);
        }
    }

    private void choose(FileItem item) {
        String path = item.path();
        if (!chosen.remove(path)) {
            chosen.add(path);
        }
        adapter.notifyDataSetChanged();
        updateBars();
    }

    private void chooseNone() {
        chosen.clear();
        adapter.notifyDataSetChanged();
        updateBars();
    }

    private List<FileItem> chosenItems() {
        List<FileItem> out = new ArrayList<>();
        for (FileItem item : adapter.getItems()) {
            if (chosen.contains(item.path())) {
                out.add(item);
            }
        }
        return out;
    }

    private void updateChoices(boolean choosing) {
        Parts.show(choiceBar, choosing);
        if (!choosing) {
            return;
        }
        choiceBar.removeAllViews();
        addChoice(Glyph.DOWNLOAD, "Download", () -> download(chosenItems()));
        if (canWrite()) {
            addChoice(Glyph.COPY, "Copy", () -> hold(chosenItems(), false));
            addChoice(Glyph.MOVE, "Move", () -> hold(chosenItems(), true));
            addChoice(Glyph.TRASH, "Delete", () -> confirmTrash(chosenItems()));
        }
        addChoice(Glyph.MORE, "More", () -> showChoiceMenu(chosenItems()));
    }

    private void addChoice(String shape, String words, Runnable action) {
        LinearLayout button = Parts.column(this);
        button.setGravity(Gravity.CENTER);
        button.setBackground(Parts.press(this, 0, 8));
        button.setFocusable(true);
        button.setContentDescription(words);
        ImageView icon = new ImageView(this);
        icon.setImageDrawable(new Glyph(this, shape, 22, PanelStyle.TEXT));
        button.addView(icon, new LinearLayout.LayoutParams(Parts.WRAP, Parts.WRAP));
        TextView label = Parts.line(this, 12, PanelStyle.TEXT, TextUtils.TruncateAt.END);
        label.setText(words);
        button.addView(label, Parts.spaced(this, Parts.WRAP, Parts.WRAP, 0, 4));
        button.setOnClickListener(v -> action.run());
        choiceBar.addView(button, new LinearLayout.LayoutParams(0, Parts.FILL, 1f));
    }

    private void showTasks(String heading, List<Task> tasks) {
        String[] labels = new String[tasks.size()];
        for (int i = 0; i < labels.length; i++) {
            labels[i] = tasks.get(i).label;
        }
        AlertDialog.Builder builder = new AlertDialog.Builder(this)
                .setItems(labels, (dialog, which) -> tasks.get(which).action.run());
        if (heading != null) {
            TextView words = Parts.text(this, 16, PanelStyle.TEXT);
            words.setText(heading);
            words.setLineSpacing(0, 1.15f);
            words.setMaxLines(5);
            int side = Parts.dp(words, 24);
            words.setPadding(side, Parts.dp(words, 20), side, Parts.dp(words, 8));
            builder.setCustomTitle(words);
        }
        builder.show();
    }

    private void showMenu(FileItem item) {
        List<FileItem> one = Collections.singletonList(item);
        List<Task> tasks = new ArrayList<>();
        if (item.isFolder) {
            tasks.add(new Task("Open", () -> go(item.path())));
        } else {
            if (FileKind.isViewablePicture(item.name) && overlay.getVisibility() != View.VISIBLE) {
                tasks.add(new Task("View", () -> viewPicture(item)));
            } else if (item.kind() == FileKind.TEXT && item.size <= TEXT_LIMIT && overlay.getVisibility() != View.VISIBLE) {
                tasks.add(new Task("Read", () -> viewText(item)));
            }
            if (FileProvider.canLend()) {
                tasks.add(new Task("Open in another app", () -> openElsewhere(item)));
            }
        }
        tasks.add(new Task("Download", () -> download(one)));
        addTasks(tasks, one);
        showTasks(item.name + (item.isFolder ? "" : "\n" + Sizes.size(item.size)), tasks);
    }

    private void showChoiceMenu(List<FileItem> items) {
        List<Task> tasks = new ArrayList<>();
        addTasks(tasks, items);
        showTasks(null, tasks);
    }

    private void addTasks(List<Task> tasks, List<FileItem> items) {
        FileItem only = items.size() == 1 ? items.get(0) : null;
        boolean folders = false;
        for (FileItem item : items) {
            folders |= item.isFolder;
        }
        if (!folders && FileProvider.canLend()) {
            tasks.add(new Task("Share", () -> share(items)));
        }
        if (only != null && canOpenOnPc()) {
            tasks.add(new Task("Open on the PC", () -> openOnPc(only)));
        }
        if (canWrite()) {
            tasks.add(new Task("Copy", () -> hold(items, false)));
            tasks.add(new Task("Move", () -> hold(items, true)));
            if (only != null) {
                tasks.add(new Task("Rename", () -> askName("Rename", only.name, only.isFolder, "Rename",
                        name -> change(remote -> remote.rename(only.path(), name)))));
            }
            tasks.add(new Task("Delete", () -> confirmTrash(items)));
        }
        if (only != null) {
            if (here().query != null) {
                tasks.add(new Task("Show in its folder", () -> go(only.folder)));
            }
            tasks.add(new Task("Copy its PC path", () -> {
                ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE))
                        .setPrimaryClip(ClipData.newPlainText("PC path", only.path()));
                toast("Path copied");
            }));
            tasks.add(new Task("Details", () -> showDetails(only)));
        }
    }

    private void showPageMenu() {
        List<Task> tasks = new ArrayList<>();
        boolean folder = !isHome() && here().listing != null;
        if (folder) {
            tasks.add(new Task("Sort by: " + order.label, this::showOrders));
            tasks.add(new Task(showHidden ? "Don't show hidden files" : "Show hidden files", () -> {
                showHidden = !showHidden;
                prefs.edit().putBoolean(PREF_HIDDEN, showHidden).apply();
                showListing(here());
            }));
        }
        tasks.add(new Task("Refresh", this::refresh));
        tasks.add(new Task("Transfers", this::showTransfers));
        showTasks(null, tasks);
    }

    private void showOrders() {
        FileOrder[] orders = FileOrder.values();
        String[] labels = new String[orders.length];
        for (int i = 0; i < labels.length; i++) {
            labels[i] = orders[i].label;
        }
        new AlertDialog.Builder(this).setTitle("Sort by").setSingleChoiceItems(labels, order.ordinal(), (dialog, which) -> {
            order = orders[which];
            prefs.edit().putString(PREF_ORDER, order.name()).apply();
            showListing(here());
            files.setSelection(0);
            dialog.dismiss();
        }).show();
    }

    private void showAddMenu() {
        List<Task> tasks = new ArrayList<>();
        tasks.add(new Task("Send files from this phone", this::pickFiles));
        tasks.add(new Task("New folder", () -> askName("New folder", "", true, "Create",
                name -> change(remote -> remote.makeFolder(here().path, name)))));
        showTasks(null, tasks);
    }

    private interface NameUser {
        void use(String name);
    }

    private void askName(String heading, String old, boolean folder, String button, NameUser user) {
        EditText field = new EditText(this);
        field.setSingleLine(true);
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        field.setImeOptions(EditorInfo.IME_ACTION_DONE | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        field.setText(old);
        String extension = folder ? "" : RemotePath.extension(old);
        field.setSelection(0, extension.isEmpty() ? old.length() : old.length() - extension.length() - 1);
        FrameLayout frame = new FrameLayout(this);
        int side = Parts.dp(frame, 20);
        frame.setPadding(side, Parts.dp(frame, 8), side, 0);
        frame.addView(field);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle(heading).setView(frame)
                .setPositiveButton(button, null).setNegativeButton("Cancel", null).create();
        dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
        dialog.show();
        field.requestFocus();
        View.OnClickListener done = v -> {
            String name = field.getText().toString();
            String problem = RemotePath.nameProblem(name);
            if (problem != null) {
                field.setError(problem);
                return;
            }
            dialog.dismiss();
            if (!name.equals(old)) {
                user.use(name);
            }
        };
        dialog.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener(done);
        field.setOnEditorActionListener((view, action, event) -> {
            done.onClick(view);
            return true;
        });
    }

    private void showDetails(FileItem item) {
        String words = (item.isFolder ? "Folder" : item.kind().label + ", " + Sizes.size(item.size)
                + String.format(Locale.US, " (%,d bytes)", item.size))
                + "\n\nChanged " + ItemAdapter.date(this, item.modified) + "\n\nIn " + item.folder
                + (item.hidden ? "\n\nHidden on the PC" : "") + (item.onlineOnly ? "\n\nOnly online, not stored on the PC yet" : "");
        new AlertDialog.Builder(this).setTitle(item.name).setMessage(words).setPositiveButton("OK", null).show();
    }

    private <T> void change(Work<T> work) {
        ask(work, value -> refresh(), problem -> {
            complain(problem);
            refresh();
        });
    }

    private void complain(Exception problem) {
        String code = Problems.code(problem);
        new AlertDialog.Builder(this).setTitle(Problems.title(code)).setMessage(Problems.text(code))
                .setPositiveButton("OK", null).show();
    }

    private void toast(String words) {
        Toast.makeText(this, words, Toast.LENGTH_SHORT).show();
    }

    private static List<String> paths(List<FileItem> items) {
        List<String> out = new ArrayList<>();
        for (FileItem item : items) {
            out.add(item.path());
        }
        return out;
    }

    private static String name(List<FileItem> items) {
        return items.size() == 1 ? "\"" + items.get(0).name + "\"" : items.size() + " items";
    }

    private void hold(List<FileItem> items, boolean move) {
        closeOverlay();
        held.clear();
        held.addAll(paths(items));
        holdToMove = move;
        chooseNone();
        toast("Go to the folder where you want " + (items.size() == 1 ? "it" : "them"));
    }

    private void updatePaste(boolean place) {
        Parts.show(pasteStrip, !held.isEmpty() && chosen.isEmpty() && filter == null);
        if (held.isEmpty()) {
            return;
        }
        String what = held.size() == 1 ? RemotePath.name(held.get(0)) : held.size() + " items";
        pasteStrip.progress(-1);
        pasteStrip.words((holdToMove ? "Move " : "Copy ") + what, place ? "" : "Open a folder first");
        pasteStrip.buttons("Cancel", v -> {
            held.clear();
            updateBars();
        }, place ? holdToMove ? "Move here" : "Copy here" : null, v -> {
            List<String> what2 = new ArrayList<>(held);
            held.clear();
            startJob(holdToMove ? "move" : "copy", holdToMove ? "Moving" : "Copying", what2, here().path);
            updateBars();
        });
    }

    private void confirmTrash(List<FileItem> items) {
        new AlertDialog.Builder(this).setTitle("Delete " + name(items) + "?")
                .setMessage("It goes to the Recycle Bin on the PC, so you can still get it back there.")
                .setPositiveButton("Delete", (dialog, which) -> {
                    closeOverlay();
                    chooseNone();
                    startJob("trash", "Deleting", paths(items), null);
                }).setNegativeButton("Cancel", null).show();
    }

    private void confirmErase(List<String> paths) {
        String what = paths.size() == 1 ? "\"" + RemotePath.name(paths.get(0)) + "\"" : paths.size() + " items";
        new AlertDialog.Builder(this).setTitle("Delete " + what + " for good?")
                .setMessage("This drive has no Recycle Bin, so you can't get it back.")
                .setPositiveButton("Delete for good", (dialog, which) -> startJob("erase", "Deleting", paths, null))
                .setNegativeButton("Cancel", null).show();
    }

    private void startJob(String work, String doing, List<String> paths, String target) {
        if (job != null) {
            toast("Wait until the PC is done with the last one");
            return;
        }
        job = "";
        String what = doing + " " + (paths.size() == 1 ? RemotePath.name(paths.get(0)) : paths.size() + " items");
        jobStrip.words(what, "");
        jobStrip.progress(0);
        jobStrip.buttons(null, null, null, null);
        jobStrip.setVisibility(View.VISIBLE);
        ask(remote -> remote.startJob(work, paths, target), state -> followJob(state, work, paths, 0), this::jobFailed);
    }

    private void jobFailed(Exception problem) {
        job = null;
        jobStrip.setVisibility(View.GONE);
        complain(problem);
        refresh();
    }

    private void followJob(RemoteFiles.Job state, String work, List<String> paths, int misses) {
        if (state.done) {
            job = null;
            jobStrip.setVisibility(View.GONE);
            refresh();
            if (state.error.equals("no_recycle_bin")) {
                confirmErase(paths);
            } else if (!state.error.isEmpty() && !state.error.equals("cancelled")) {
                new AlertDialog.Builder(this).setTitle(Problems.title(state.error)).setMessage(Problems.text(state.error))
                        .setPositiveButton("OK", null).show();
            }
            return;
        }
        job = state.id;
        jobStrip.progress(state.of <= 0 ? 0 : (int) (state.at * 100 / state.of));
        jobStrip.buttons("Cancel", v -> {
            jobStrip.buttons(null, null, null, null);
            ask(remote -> {
                remote.cancelJob(state.id);
                return true;
            }, done -> {
            }, this::complain);
        }, null, null);
        main.postDelayed(() -> ask(remote -> remote.job(state.id), next -> followJob(next, work, paths, 0), problem -> {
            if (Problems.isFinal(problem) || misses > 8) {
                jobFailed(problem);
            } else {
                followJob(state, work, paths, misses + 1);
            }
        }), JOB_CHECK_MS);
    }

    private void openOnPc(FileItem item) {
        ask(remote -> {
            remote.openOnPc(item.path());
            return true;
        }, done -> toast("Opened on the PC"), this::complain);
    }

    private boolean mayStore(List<FileItem> wanted) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q || Build.VERSION.SDK_INT < Build.VERSION_CODES.M
                || checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED) {
            return true;
        }
        waiting = wanted;
        requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE}, ASK_PERMISSION);
        return false;
    }

    private List<FileItem> waiting;

    @Override
    public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {
        List<FileItem> wanted = waiting;
        waiting = null;
        if (wanted != null) {
            if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) {
                download(wanted);
            } else {
                toast("Allow storage first, so the file can be saved");
            }
        }
    }

    private void askToNotify() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                && !prefs.getBoolean("asked_to_notify", false)) {
            prefs.edit().putBoolean("asked_to_notify", true).apply();
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, ASK_PERMISSION);
        }
    }

    private void download(List<FileItem> items) {
        if (!mayStore(items)) {
            return;
        }
        List<Transfer> wanted = new ArrayList<>();
        for (FileItem item : items) {
            wanted.add(Transfer.download(pc, item, ""));
        }
        transfers.add(wanted);
        if (overlay.getVisibility() == View.VISIBLE) {
            toast("Downloading");
        }
        chooseNone();
        askToNotify();
    }

    private void leaveStream(String why, String button, Runnable action) {
        if (!isOverStream() || PreferenceConfiguration.backgroundMinutes(
                PreferenceManager.getDefaultSharedPreferences(this)) != PreferenceConfiguration.BACKGROUND_OFF) {
            action.run();
            return;
        }
        new AlertDialog.Builder(this).setTitle("This ends the stream").setMessage(why)
                .setPositiveButton(button, (dialog, which) -> action.run()).setNegativeButton("Cancel", null).show();
    }

    private void launch(Intent intent, String missing) {
        try {
            startActivity(intent);
        } catch (ActivityNotFoundException | SecurityException e) {
            LimeLog.warning("No app took the file: " + e.getClass().getSimpleName());
            toast(missing);
        }
    }

    private void view(Uri uri, String name) {
        launch(new Intent(Intent.ACTION_VIEW).setDataAndType(uri, PhoneStore.mimeType(name))
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "No app on this phone opens that kind of file");
    }

    private void openElsewhere(FileItem item) {
        leaveStream("Opening " + item.name + " in another app closes the stream. You can also download it and open it later.",
                "Open", () -> view(FileProvider.pcFile(this, pc, item), item.name));
    }

    private void share(List<FileItem> items) {
        leaveStream("Sharing to another app closes the stream.", "Share", () -> {
            ArrayList<Uri> uris = new ArrayList<>();
            String type = null;
            for (FileItem item : items) {
                String mime = PhoneStore.mimeType(item.name);
                type = type == null || type.equals(mime) ? mime : "*/*";
                uris.add(FileProvider.pcFile(this, pc, item));
            }
            Intent send = new Intent(uris.size() == 1 ? Intent.ACTION_SEND : Intent.ACTION_SEND_MULTIPLE).setType(type)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            ClipData clip = ClipData.newRawUri(null, uris.get(0));
            for (int i = 1; i < uris.size(); i++) {
                clip.addItem(new ClipData.Item(uris.get(i)));
            }
            send.setClipData(clip);
            if (uris.size() == 1) {
                send.putExtra(Intent.EXTRA_STREAM, uris.get(0));
            } else {
                send.putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris);
            }
            chooseNone();
            launch(Intent.createChooser(send, null), "No app on this phone takes that");
        });
    }

    private void pickFiles() {
        leaveStream("Your phone's file picker opens over the stream and closes it. The files still go to this folder on the PC.",
                "Choose files", () -> {
                    Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
                            .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
                    try {
                        startActivityForResult(pick, PICK_FILES);
                    } catch (ActivityNotFoundException e) {
                        toast("This phone has no file picker");
                    }
                });
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        if (request != PICK_FILES || result != RESULT_OK || data == null) {
            return;
        }
        List<Uri> uris = new ArrayList<>();
        if (data.getClipData() != null) {
            for (int i = 0; i < data.getClipData().getItemCount(); i++) {
                uris.add(data.getClipData().getItemAt(i).getUri());
            }
        } else if (data.getData() != null) {
            uris.add(data.getData());
        }
        String folder = here().path;
        if (folder == null || uris.isEmpty()) {
            return;
        }
        ask(workers, remote -> {
            List<Transfer> wanted = new ArrayList<>();
            for (Uri uri : uris) {
                wanted.add(describe(uri, folder));
            }
            return wanted;
        }, wanted -> {
            transfers.add(wanted);
            askToNotify();
        }, this::complain);
    }

    private Transfer describe(Uri uri, String folder) {
        try {
            getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } catch (SecurityException e) {
            LimeLog.info("The phone file can only be read for now");
        }
        String name = null;
        long size = -1;
        long modified = 0;
        try (Cursor cursor = getContentResolver().query(uri, null, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                int at = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                name = at < 0 ? null : cursor.getString(at);
                at = cursor.getColumnIndex(OpenableColumns.SIZE);
                size = at < 0 || cursor.isNull(at) ? -1 : cursor.getLong(at);
                at = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED);
                modified = at < 0 || cursor.isNull(at) ? 0 : cursor.getLong(at);
            }
        } catch (RuntimeException e) {
            LimeLog.warning("The phone file has no details: " + e.getClass().getSimpleName());
        }
        return Transfer.upload(pc, uri, RemotePath.cleanName(name), size, modified, folder);
    }

    private void showOverlay(View view) {
        overlay.removeAllViews();
        overlay.addView(view, new FrameLayout.LayoutParams(Parts.FILL, Parts.FILL));
        overlay.setVisibility(View.VISIBLE);
        view.requestFocus();
    }

    private boolean closeOverlay() {
        if (overlay.getVisibility() != View.VISIBLE) {
            return false;
        }
        overlay.removeAllViews();
        overlay.setVisibility(View.GONE);
        return true;
    }

    private PictureViewer.Actions viewerActions() {
        return new PictureViewer.Actions() {
            @Override
            public void close() {
                closeOverlay();
            }

            @Override
            public void download(FileItem item) {
                FilesActivity.this.download(Collections.singletonList(item));
            }

            @Override
            public void more(FileItem item) {
                showMenu(item);
            }
        };
    }

    private void viewPicture(FileItem item) {
        List<FileItem> pictures = new ArrayList<>();
        for (FileItem other : adapter.getItems()) {
            if (!other.isFolder && FileKind.isViewablePicture(other.name)) {
                pictures.add(other);
            }
        }
        int index = pictures.indexOf(item);
        if (index < 0) {
            pictures = Collections.singletonList(item);
            index = 0;
        }
        showOverlay(new PictureViewer(this, this, thumbs, pictures, index, viewerActions()));
    }

    private void viewText(FileItem item) {
        showOverlay(new TextViewer(this, this, item, viewerActions()));
    }

    private void showTransfers() {
        showOverlay(new TransfersView(this, transfers, prefs, new TransfersView.Actions() {
            @Override
            public void close() {
                closeOverlay();
            }

            @Override
            public void open(Transfer transfer) {
                leaveStream("Opening it in another app closes the stream.", "Open", () -> view(transfer.getResult(), transfer.name));
            }
        }));
    }

    @Override
    public void onTransfersChanged(Transfers.Summary summary) {
        if (gone || transferStrip == null) {
            return;
        }
        boolean over = !summary.isBusy();
        Parts.show(transferStrip, summary.isBusy() || summary.done + summary.failed > 0);
        String detail = over ? summary.failed > 0 && summary.problem != null ? Problems.text(summary.problem) : ""
                : TransferText.detail(summary) + (summary.slowed ? "  ·  Slowed for the stream" : "");
        transferStrip.words(TransferText.title(summary), detail);
        transferStrip.progress(over ? -1 : summary.percent());
        transferStrip.buttons(over ? "Dismiss" : null, v -> transfers.forgetFinished(), "Show", v -> showTransfers());
        if (overlay.getChildCount() > 0 && overlay.getChildAt(0) instanceof TransfersView) {
            ((TransfersView) overlay.getChildAt(0)).update();
        }
        if (summary.uploading && lastDone >= 0 && summary.done > lastDone && !isHome() && chosen.isEmpty() && here().query == null) {
            load();
        }
        lastDone = summary.done;
    }

    @Override
    public <T> void ask(Work<T> work, Then<T> done, Then<Exception> failed) {
        ask(workers, work, done, failed);
    }

    private <T> void ask(ExecutorService lane, Work<T> work, Then<T> done, Then<Exception> failed) {
        try {
            lane.execute(() -> {
                try {
                    T value = work.run(pc.files(this));
                    main.post(() -> {
                        if (!gone) {
                            done.done(value);
                        }
                    });
                } catch (IOException | RuntimeException e) {
                    LimeLog.warning("Files: " + e.getClass().getSimpleName() + " " + Problems.code(e));
                    main.post(() -> {
                        if (!gone) {
                            failed.done(e);
                        }
                    });
                }
            });
        } catch (RejectedExecutionException e) {
            LimeLog.info("The file screen is already closed");
        }
    }

    @Override
    public void onBackPressed() {
        if (closeOverlay()) {
            return;
        }
        if (!chosen.isEmpty()) {
            chooseNone();
        } else if (filter != null) {
            endSearch();
            showListing(here());
            updateBars();
        } else if (trail.size() > 1) {
            trail.remove(trail.size() - 1);
            load();
        } else {
            finish();
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putString(STATE_PATH, here().path);
    }

    @Override
    public void onConfigurationChanged(Configuration configuration) {
        super.onConfigurationChanged(configuration);
        updateBars();
    }

    @Override
    protected void onDestroy() {
        gone = true;
        transfers.removeListener(this);
        main.removeCallbacksAndMessages(null);
        thumbs.close();
        loader.shutdownNow();
        workers.shutdownNow();
        super.onDestroy();
    }
}
