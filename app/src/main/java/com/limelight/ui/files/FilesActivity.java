package com.limelight.ui.files;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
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

import com.limelight.files.FileGroup;
import com.limelight.files.FileItem;
import com.limelight.files.FileOrder;
import com.limelight.files.FolderLook;
import com.limelight.files.PcLink;
import com.limelight.files.PcMemory;
import com.limelight.files.Problems;
import com.limelight.files.RemoteFiles;
import com.limelight.files.RemotePath;
import com.limelight.files.Sizes;
import com.limelight.files.Transfer;
import com.limelight.files.TransferText;
import com.limelight.files.Transfers;
import com.limelight.nvstream.http.ComputerDetails;
import com.limelight.ui.files.browse.ChipRow;
import com.limelight.ui.files.browse.PcJobs;
import com.limelight.ui.files.browse.PullFrame;
import com.limelight.ui.files.browse.Uploads;
import com.limelight.ui.files.music.MusicBar;
import com.limelight.ui.files.sheet.Sheet;
import com.limelight.ui.files.sheet.SheetAction;
import com.limelight.ui.keys.PanelStyle;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public class FilesActivity extends Activity implements Transfers.Listener, FileMenus.Host, HomeView.Host {
    private static final String PREF_ORDER = "order";
    private static final String PREF_GRID = "grid";
    private static final String PREF_MEDIA_GRID = "grid_pictures";
    private static final String PREF_HIDDEN = "hidden";
    private static final String STATE_PATH = "path";
    private static final int GRID_CELL_DP = 112;
    private static final int PICTURE_CELL_DP = 124;
    private static final int LOW_SCREEN_DP = 440;
    private static final int VIDEO_CELL_DP = 200;
    private static final long SPINNER_DELAY_MS = 180;

    private static final class Spot {
        final String path;
        final String query;
        RemoteFiles.Listing listing;
        FileGroup group;
        int position;
        int offset;

        Spot(String path, String query) {
            this.path = path;
            this.query = query;
        }
    }

    private final Handler main = new Handler(Looper.getMainLooper());
    private final List<Spot> trail = new ArrayList<>();
    private final Set<String> chosen = new LinkedHashSet<>();
    private final List<String> held = new ArrayList<>();

    private PcLink pc;
    private Errands loader;
    private Errands desk;
    private FileActions actions;
    private PcMemory memory;
    private Viewers viewers;
    private FileMenus menus;
    private PcJobs jobs;
    private Uploads uploads;
    private Transfers transfers;
    private SharedPreferences prefs;
    private RemoteFiles.Places places;
    private Thumbs thumbs;
    private ItemAdapter adapter;
    private FileOrder order;
    private boolean gridOn;
    private boolean mediaGridOn;
    private boolean showHidden;
    private boolean holdToMove;
    private String filter;
    private FolderLook folderLook = FolderLook.PLAIN;
    private int turn;
    private int lastDone = -1;
    private boolean gone;

    private FrameLayout root;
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
    private ChipRow chips;
    private PullFrame pull;
    private ProblemView message;
    private ProgressBar spinner;
    private ImageView addButton;
    private LinearLayout choiceBar;
    private Strip searchStrip;
    private Strip pasteStrip;
    private Strip transferStrip;

    private final Runnable showSpinner = () -> spinner.setVisibility(View.VISIBLE);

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
        loader = new Errands(this, pc, 1);
        desk = new Errands(this, pc, 2);
        memory = PcMemory.of(this, pc);
        actions = new FileActions(this, pc, desk, isOverStream());
        uploads = new Uploads(this, pc, desk, actions);
        prefs = getSharedPreferences(Transfers.PREFS, MODE_PRIVATE);
        order = FileOrder.read(prefs.getString(PREF_ORDER, null));
        gridOn = prefs.getBoolean(PREF_GRID, false);
        mediaGridOn = prefs.getBoolean(PREF_MEDIA_GRID, true);
        showHidden = prefs.getBoolean(PREF_HIDDEN, false);
        thumbs = new Thumbs(() -> pc.files(this));
        viewers = new Viewers(this, pc, desk, thumbs, actions, memory, isOverStream());
        menus = new FileMenus(this, desk, thumbs, actions, memory, viewers, this, this::refresh);
        adapter = new ItemAdapter(this, thumbs, chosen, menus::show);
        build();
        trail.add(new Spot(null, null));
        String path = state == null ? null : state.getString(STATE_PATH);
        if (path != null) {
            trail.add(new Spot(path, null));
        }
        transfers.addListener(this);
        load();
        if (state == null && getIntent().getBooleanExtra(Viewers.SHOW_MUSIC, false)) {
            viewers.showMusic();
        }
    }

    private void build() {
        root = new FrameLayout(this);
        root.setBackgroundColor(Parts.BACK);
        LinearLayout page = Parts.column(this);
        root.addView(page, new FrameLayout.LayoutParams(Parts.FILL, Parts.FILL));
        root.addView(viewers, Parts.filled());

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
        chips = new ChipRow(this, group -> {
            here().group = group;
            showListing(here());
            files.setSelection(0);
        });
        top.addView(chips, new LinearLayout.LayoutParams(Parts.FILL, Parts.dp(bar, 48)));
        page.addView(top);

        pull = new PullFrame(this, this::refresh);
        FrameLayout middle = pull;
        page.addView(middle, new LinearLayout.LayoutParams(Parts.FILL, 0, 1f));
        home = new HomeView(this, memory, thumbs, this);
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
        message = new ProblemView(this);
        message.letThrough();
        middle.addView(message, Parts.filled());
        spinner = new ProgressBar(this);
        middle.addView(spinner, new FrameLayout.LayoutParams(Parts.WRAP, Parts.WRAP, Gravity.CENTER));
        addButton = Parts.icon(this, Glyph.PLUS, "Add files or a folder", v -> menus.showAdd(here().path, uploads::pick));
        addButton.setImageDrawable(new Glyph(this, Glyph.PLUS, 24, PanelStyle.TEXT_DARK));
        addButton.setBackground(Parts.press(this, PanelStyle.LIGHT, 18));
        addButton.setElevation(Parts.dp(files, 4));
        int side = Parts.dp(files, 56);
        FrameLayout.LayoutParams corner = new FrameLayout.LayoutParams(side, side, Gravity.BOTTOM | Gravity.END);
        corner.setMargins(0, 0, Parts.dp(files, 16), Parts.dp(files, 16));
        middle.addView(addButton, corner);
        pull.build();

        searchStrip = new Strip(this);
        pasteStrip = new Strip(this);
        Strip jobStrip = new Strip(this);
        jobs = new PcJobs(desk, actions, jobStrip, this::refresh);
        transferStrip = new Strip(this);
        choiceBar = Parts.row(this);
        choiceBar.setBackgroundColor(Parts.BAR);
        choiceBar.setVisibility(View.GONE);
        page.addView(searchStrip);
        page.addView(pasteStrip);
        page.addView(jobStrip);
        page.addView(transferStrip);
        page.addView(choiceBar, new LinearLayout.LayoutParams(Parts.FILL, Parts.dp(files, 64)));
        page.addView(new MusicBar(this, viewers::showMusic));
        setContentView(root);
        fitScreen();
    }

    private void fitScreen() {
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                | WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN);
        Edges.follow(getWindow(), root, root::setPadding);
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

    private Spot here() {
        return trail.get(trail.size() - 1);
    }

    private boolean isHome() {
        return here().path == null;
    }

    private void keepScroll() {
        Spot spot = here();
        View first = files.getChildAt(0);
        spot.position = files.getFirstVisiblePosition();
        spot.offset = first == null ? 0 : first.getTop();
    }

    @Override
    public void go(String path) {
        viewers.close();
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
        message.hide();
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
        loader.ask(remote -> {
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
            actions.setRights(places.canWrite, places.canOpen);
            showContent(spot);
            updateBars();
        }, problem -> {
            if (ticket != turn) {
                return;
            }
            loaded();
            if (known && !Problems.isFinal(problem)) {
                actions.toast(Problems.text(problem));
                return;
            }
            spot.listing = null;
            home.setVisibility(View.GONE);
            files.setVisibility(View.GONE);
            String code = Problems.code(problem);
            message.show(Glyph.WARNING, Problems.title(code), Problems.text(code),
                    Collections.singletonList(new SheetAction(null, "Try again", this::load)));
            updateBars();
        });
    }

    private void loaded() {
        main.removeCallbacks(showSpinner);
        spinner.setVisibility(View.GONE);
        message.hide();
        pull.done();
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
        List<FileItem> all = visible(spot);
        List<FileGroup> choices = spot.query == null ? FileGroup.choices(all) : Collections.emptyList();
        spot.group = choices.contains(spot.group) ? spot.group : null;
        chips.show(choices, FileGroup.count(all), spot.group);
        for (FileItem item : FileGroup.only(all, spot.group)) {
            if (wanted.isEmpty() || item.name.toLowerCase(Locale.getDefault()).contains(wanted)) {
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
        folderLook = spot.query == null ? FolderLook.of(items) : FolderLook.PLAIN;
        adapter.setLook(!isGrid() ? ItemView.Look.LIST : folderLook == FolderLook.PLAIN ? ItemView.Look.GRID
                : folderLook == FolderLook.VIDEOS ? ItemView.Look.VIDEOS : ItemView.Look.PICTURES);
        adapter.setPercents(memory.percents());
        fitColumns();
        adapter.show(items, spot.query != null);
        message.hide();
        if (items.isEmpty()) {
            boolean looking = spot.query != null || !wanted.isEmpty();
            int hidden = spot.listing.items.size();
            message.show(looking ? Glyph.SEARCH : Glyph.FOLDER, looking ? "Nothing found" : "Empty folder",
                    looking ? spot.query == null ? "Nothing in this folder has that in its name." : ""
                            : hidden > 0 ? Sizes.count(hidden, "hidden item") + " not shown." : "", Collections.emptyList());
        }
        updateBars();
    }

    private List<FileItem> visible(Spot spot) {
        List<FileItem> out = new ArrayList<>();
        for (FileItem item : spot.listing.items) {
            if (showHidden || !item.hidden) {
                out.add(item);
            }
        }
        return out;
    }

    private boolean isGrid() {
        return folderLook == FolderLook.PLAIN ? gridOn : mediaGridOn;
    }

    private void fitColumns() {
        int cell = Parts.dp(files, adapter.getLook() == ItemView.Look.VIDEOS ? VIDEO_CELL_DP
                : adapter.getLook() == ItemView.Look.PICTURES ? PICTURE_CELL_DP : GRID_CELL_DP);
        int least = adapter.getLook() == ItemView.Look.PICTURES ? 3 : 2;
        int wanted = isGrid() ? Math.max(least, files.getWidth() / cell) : 1;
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
            Parts.change(viewButton, isGrid() ? Glyph.LIST : Glyph.GRID, isGrid() ? "Show as list" : "Show as grid");
            title.setText(spot.path == null ? pc.name : spot.query != null ? "Found \"" + spot.query + "\"" : RemotePath.name(spot.path));
            subtitle.setText(spot.path == null ? "Files on this PC" : !ready ? "" : Sizes.count(adapter.getCount(), "item")
                    + (spot.listing.more ? ", there are more" : ""));
        }
        Parts.show(subtitle, subtitle.length() > 0);
        showCrumbs(spot);
        Parts.show(chips, ready && !choosing && !searching && spot.query == null && !FileGroup.choices(visible(spot)).isEmpty());
        pull.allow(!choosing && !searching);
        Parts.show(addButton, ready && actions.canWrite() && !choosing && !searching && spot.query == null && held.isEmpty());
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
        Parts.show(crumbScroll, spot.path != null && chosen.isEmpty() && filter == null
                && getResources().getConfiguration().screenHeightDp >= LOW_SCREEN_DP);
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
        if (folderLook == FolderLook.PLAIN) {
            gridOn = !gridOn;
            prefs.edit().putBoolean(PREF_GRID, gridOn).apply();
        } else {
            mediaGridOn = !mediaGridOn;
            prefs.edit().putBoolean(PREF_MEDIA_GRID, mediaGridOn).apply();
        }
        int position = files.getFirstVisiblePosition();
        showListing(here());
        files.setSelection(position);
    }

    private void tap(FileItem item) {
        if (!chosen.isEmpty()) {
            choose(item);
        } else if (item.isFolder) {
            go(item.path());
        } else if (Viewers.canShow(item)) {
            open(item);
        } else {
            menus.show(item);
        }
    }

    @Override
    public void open(FileItem item) {
        if (isHome()) {
            viewers.openAlone(item);
        } else {
            viewers.open(item, here().query == null ? adapter.getItems() : Collections.singletonList(item));
        }
    }

    @Override
    public void onRecent(FileItem item) {
        menus.showRecent(item);
    }

    @Override
    public void onPlace(String path) {
        menus.showPlace(path);
    }

    @Override
    public void clearRecent() {
        memory.forgetRecent();
        pinned();
    }

    @Override
    public void pinned() {
        if (isHome() && places != null) {
            home.show(places);
        }
    }

    @Override
    public boolean isSearch() {
        return here().query != null;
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
        addChoice(Glyph.DOWNLOAD, "Download", () -> {
            if (actions.download(chosenItems())) {
                chooseNone();
            }
        });
        if (actions.canWrite()) {
            addChoice(Glyph.COPY, "Copy", () -> hold(chosenItems(), false));
            addChoice(Glyph.MOVE, "Move", () -> hold(chosenItems(), true));
            addChoice(Glyph.TRASH, "Delete", () -> trash(chosenItems()));
        }
        addChoice(Glyph.MORE, "More", () -> menus.showChosen(chosenItems()));
    }

    private void addChoice(String shape, String words, Runnable action) {
        choiceBar.addView(Parts.tile(this, shape, words, 0, v -> action.run()), new LinearLayout.LayoutParams(0, Parts.WRAP, 1f));
    }

    private void showPageMenu() {
        boolean folder = !isHome() && here().listing != null;
        Sheet sheet = actions.sheet();
        if (folder) {
            sheet.title(RemotePath.name(here().path));
            sheet.row(Glyph.SORT, "Sort by", order.label, false, () -> menus.showOrders(order, wanted -> {
                order = wanted;
                prefs.edit().putString(PREF_ORDER, order.name()).apply();
                showListing(here());
                files.setSelection(0);
            }));
            sheet.row(Glyph.EYE, showHidden ? "Don't show hidden files" : "Show hidden files", null, false, () -> {
                showHidden = !showHidden;
                prefs.edit().putBoolean(PREF_HIDDEN, showHidden).apply();
                showListing(here());
            });
            SheetAction pin = menus.pinning(here().path);
            sheet.row(pin.glyph, pin.label, "Keeps this folder on the first page", false, pin.action);
        }
        sheet.row(Glyph.REFRESH, "Refresh", null, false, this::refresh);
        sheet.row(Glyph.TRANSFERS, "Downloads and uploads", null, false, this::showTransfers);
        sheet.show();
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

    @Override
    public void hold(List<FileItem> items, boolean move) {
        viewers.close();
        held.clear();
        held.addAll(paths(items));
        holdToMove = move;
        chooseNone();
        actions.toast("Go to the folder where you want " + (items.size() == 1 ? "it" : "them"));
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
            jobs.start(holdToMove ? "move" : "copy", holdToMove ? "Moving" : "Copying", what2, here().path);
            updateBars();
        });
    }

    @Override
    public void trash(List<FileItem> items) {
        actions.sheet().title("Delete " + name(items) + "?")
                .text("It goes to the Recycle Bin on the PC, so you can still get it back there.")
                .buttons("Cancel", "Delete", () -> {
                    viewers.close();
                    chooseNone();
                    jobs.start("trash", "Deleting", paths(items), null);
                }).show();
    }

    @Override
    public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {
        actions.onPermission(results);
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        if (request == Uploads.PICK_FILES && result == RESULT_OK && data != null) {
            uploads.onPicked(data, here().path);
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (intent.getBooleanExtra(Viewers.SHOW_MUSIC, false)) {
            viewers.showMusic();
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        pinned();
        if (!isHome() && here().listing != null) {
            adapter.setPercents(memory.percents());
            adapter.notifyDataSetChanged();
        }
    }

    private void showTransfers() {
        viewers.show(new TransfersView(this, transfers, prefs, new TransfersView.Actions() {
            @Override
            public void close() {
                viewers.close();
            }

            @Override
            public void open(Transfer transfer) {
                actions.leaveStream("Opening it in another app closes the stream.", "Open", () -> actions.view(transfer.getResult(), transfer.name));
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
        if (viewers.shown() instanceof TransfersView) {
            ((TransfersView) viewers.shown()).update();
        }
        if (summary.uploading && lastDone >= 0 && summary.done > lastDone && !isHome() && chosen.isEmpty() && here().query == null) {
            load();
        }
        lastDone = summary.done;
    }

    @Override
    public void onBackPressed() {
        View shown = viewers.shown();
        if (shown != null) {
            if (!viewers.back(shown)) {
                viewers.close();
                pinned();
            }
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
        loader.close();
        desk.close();
        jobs.close();
        super.onDestroy();
    }
}
