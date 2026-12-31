package com.limelight.ui.files.picture;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.drawable.AnimatedImageDrawable;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.view.Gravity;
import android.view.KeyEvent;
import android.widget.FrameLayout;
import android.widget.ProgressBar;

import com.limelight.files.FileItem;
import com.limelight.files.Problems;
import com.limelight.ui.files.Desk;
import com.limelight.ui.files.FileActions;
import com.limelight.ui.files.Glyph;
import com.limelight.ui.files.ItemView;
import com.limelight.ui.files.Parts;
import com.limelight.ui.files.ProblemView;
import com.limelight.ui.files.Thumbs;
import com.limelight.ui.files.ViewerBar;
import com.limelight.ui.files.sheet.SheetAction;

import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class PictureViewer extends FrameLayout implements PicturePager.Pages {
    private static final float SHARPER = 1.4f;

    private final Desk desk;
    private final Thumbs thumbs;
    private final FileActions actions;
    private final List<FileItem> items;
    private final PictureLoader loader;
    private final PicturePager pager;
    private final ViewerBar bar;
    private final ProblemView problem;
    private final ProgressBar busy;
    private final Set<Integer> ready = new HashSet<>();
    private final Set<Integer> whole = new HashSet<>();
    private final Set<Integer> bad = new HashSet<>();
    private boolean gone;

    public PictureViewer(Activity activity, Desk desk, Thumbs thumbs, FileActions actions, List<FileItem> items, int start, Runnable close) {
        super(activity);
        this.desk = desk;
        this.thumbs = thumbs;
        this.actions = actions;
        this.items = items;
        loader = new PictureLoader(getResources());
        setBackgroundColor(Parts.BACK);
        setClickable(true);
        setFocusableInTouchMode(true);
        pager = new PicturePager(activity, this);
        addView(pager, Parts.filled());
        busy = new ProgressBar(activity);
        addView(busy, Parts.placed(Parts.WRAP, Parts.WRAP, Gravity.CENTER));
        problem = new ProblemView(activity);
        problem.letThrough();
        addView(problem, Parts.filled());
        bar = new ViewerBar(activity, "Close picture", close);
        bar.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xD9000000, 0x99000000, 0}));
        bar.setPadding(Parts.dp(this, 4), 0, Parts.dp(this, 4), Parts.dp(this, 16));
        bar.button(Glyph.DOWNLOAD, "Download", () -> actions.downloading(now()).action.run());
        bar.button(Glyph.MORE, "More", () -> actions.viewerMenu(now(), thumbs, Collections.emptyList()));
        addView(bar, Parts.placed(Parts.FILL, Parts.WRAP, Gravity.TOP));
        pager.open(start);
    }

    private FileItem now() {
        return items.get(pager.getIndex());
    }

    public int getIndex() {
        return pager.getIndex();
    }

    public boolean isReady() {
        return ready.contains(pager.getIndex());
    }

    public float getZoom() {
        return pager.view(pager.getIndex()).getZoom();
    }

    private int side() {
        return Math.max(getResources().getDisplayMetrics().widthPixels, getResources().getDisplayMetrics().heightPixels);
    }

    @Override
    public int count() {
        return items.size();
    }

    @Override
    public void fill(ZoomPicture view, int index) {
        FileItem item = items.get(index);
        Bitmap small = thumbs.known(item, ItemView.GRID_THUMB);
        small = small == null ? thumbs.known(item, ItemView.LIST_THUMB) : small;
        view.show(small == null ? null : new BitmapDrawable(getResources(), small), false);
        ready.remove(index);
        whole.remove(index);
        bad.remove(index);
        load(index, side());
    }

    private void load(int index, int side) {
        FileItem item = items.get(index);
        desk.ask(files -> gone || pager.view(index) == null ? null : loader.load(files, item, side), picture -> {
            ZoomPicture view = pager.view(index);
            if (gone || picture == null || view == null) {
                return;
            }
            ready.add(index);
            if (picture.whole) {
                whole.add(index);
            }
            view.show(picture.drawable, true);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && picture.drawable instanceof AnimatedImageDrawable) {
                ((AnimatedImageDrawable) picture.drawable).start();
            }
            showState();
        }, e -> {
            if (!gone && pager.view(index) != null && !ready.contains(index)) {
                bad.add(index);
                if (index == pager.getIndex()) {
                    fail(e);
                }
            }
        });
    }

    private void fail(Exception e) {
        busy.setVisibility(GONE);
        if (e instanceof PictureLoader.BadPicture) {
            problem.show(Glyph.PICTURES, "Your phone can't show this picture", "Another way to open it:", actions.waysOut(now()));
        } else {
            String code = Problems.code(e);
            problem.show(Glyph.WARNING, Problems.title(code), Problems.text(code), Collections.singletonList(new SheetAction(null, "Try again", this::again)));
        }
    }

    private void again() {
        bad.remove(pager.getIndex());
        showState();
        load(pager.getIndex(), side());
    }

    private void showState() {
        int index = pager.getIndex();
        Parts.show(busy, !ready.contains(index) && !bad.contains(index));
        if (!bad.contains(index)) {
            problem.hide();
        }
    }

    @Override
    public void onPage(int index) {
        bar.words(items.get(index).name, items.size() > 1 ? index + 1 + " of " + items.size() : "");
        showState();
        if (bad.contains(index)) {
            again();
        }
    }

    @Override
    public void onTap() {
        Parts.show(bar, bar.getVisibility() != VISIBLE);
    }

    @Override
    public void onZoom(int index, float zoom) {
        if (zoom > SHARPER && ready.contains(index) && whole.add(index)) {
            load(index, PictureLoader.LARGEST_SIDE);
        }
    }

    public boolean step(int by) {
        return pager.step(by);
    }

    @Override
    public boolean onKeyDown(int code, KeyEvent event) {
        if (code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT) {
            step(code == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : -1);
            return true;
        }
        return super.onKeyDown(code, event);
    }

    @Override
    protected void onDetachedFromWindow() {
        gone = true;
        super.onDetachedFromWindow();
    }
}
