package com.limelight.ui.files.pdf;

import android.app.Activity;
import android.os.Build;
import android.os.ParcelFileDescriptor;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import com.limelight.LimeLog;
import com.limelight.files.FileItem;
import com.limelight.files.PcLink;
import com.limelight.files.Problems;
import com.limelight.files.RemoteFile;
import com.limelight.files.RemoteFiles;
import com.limelight.files.Sizes;
import com.limelight.ui.files.FileActions;
import com.limelight.ui.files.Glyph;
import com.limelight.ui.files.Parts;
import com.limelight.ui.files.ProblemView;
import com.limelight.ui.files.Thumbs;
import com.limelight.ui.files.ViewerBar;
import com.limelight.ui.files.sheet.SheetAction;
import com.limelight.ui.keys.PanelStyle;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.Collections;

public final class PdfViewer extends LinearLayout {
    private final Activity activity;
    private final PcLink pc;
    private final FileItem item;
    private final FileActions actions;
    private final ViewerBar bar;
    private final FrameLayout frame;
    private final ProgressBar busy;
    private final ProblemView problem;
    private final TextView pill;
    private PdfPages pages;
    private PdfView view;
    private volatile boolean gone;

    public PdfViewer(Activity activity, PcLink pc, Thumbs thumbs, FileActions actions, FileItem item, Runnable close) {
        super(activity);
        this.activity = activity;
        this.pc = pc;
        this.item = item;
        this.actions = actions;
        setOrientation(VERTICAL);
        setBackgroundColor(Parts.BACK);
        setClickable(true);
        bar = new ViewerBar(activity, "Close PDF", close);
        bar.words(item.name, Sizes.size(item.size));
        bar.button(Glyph.DOWNLOAD, "Download", actions.downloading(item).action);
        bar.button(Glyph.MORE, "More", () -> actions.viewerMenu(item, thumbs, Collections.emptyList()));
        addView(bar);
        frame = new FrameLayout(activity);
        addView(frame, new LayoutParams(Parts.FILL, 0, 1f));
        busy = new ProgressBar(activity);
        frame.addView(busy, Parts.placed(Parts.WRAP, Parts.WRAP, Gravity.CENTER));
        pill = Parts.text(activity, 14, PanelStyle.TEXT);
        pill.setGravity(Gravity.CENTER);
        pill.setBackground(Parts.press(activity, 0xE6202020, 20));
        pill.setPadding(Parts.dp(this, 18), 0, Parts.dp(this, 18), 0);
        pill.setVisibility(GONE);
        pill.setFocusable(true);
        pill.setOnClickListener(v -> askPage());
        FrameLayout.LayoutParams low = Parts.placed(Parts.WRAP, Parts.dp(this, 40), Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        low.bottomMargin = Parts.dp(this, 16);
        frame.addView(pill, low);
        problem = new ProblemView(activity);
        frame.addView(problem, Parts.filled());
        load();
    }

    private void load() {
        problem.hide();
        busy.setVisibility(VISIBLE);
        if (pages != null) {
            pages.close();
            frame.removeView(view);
        }
        pages = new PdfPages(activity);
        view = new PdfView(activity, pages, new PdfView.Listener() {
            @Override
            public void onPage(int page) {
                showPage();
            }

            @Override
            public void onTap() {
                Parts.show(pill, pill.getVisibility() != VISIBLE && view.getCount() > 1);
            }
        });
        frame.addView(view, 0, Parts.filled());
        pages.open(this::open, new PdfPages.Opened() {
            @Override
            public void onOpened(int count, float firstRatio) {
                busy.setVisibility(GONE);
                view.show(count, firstRatio);
                view.requestFocus();
                Parts.show(pill, count > 1);
                showPage();
            }

            @Override
            public void onFailed(Exception e) {
                busy.setVisibility(GONE);
                fail(e);
            }
        });
    }

    private void showPage() {
        String words = view.getPage() + 1 + " of " + view.getCount();
        pill.setText(words);
        pill.setContentDescription("Page " + words + ". Tap to go to a page");
    }

    private void askPage() {
        actions.sheet().title("Go to page").field("1 to " + view.getCount(), "", 0, true, "Go", words -> {
            int page;
            try {
                page = Integer.parseInt(words.trim());
            } catch (NumberFormatException e) {
                page = 0;
            }
            if (page < 1 || page > view.getCount()) {
                return "Type a number from 1 to " + view.getCount();
            }
            view.goTo(page - 1);
            return null;
        }).show();
    }

    private void fail(Exception e) {
        SheetAction again = new SheetAction(null, "Try again", this::load);
        if (e instanceof SecurityException) {
            problem.show(Glyph.LOCK, "This PDF has a password", "Open it in an app that can ask for the password.", actions.waysOut(item));
        } else if (Problems.isFinal(e) || Problems.isFinal(e.getCause())) {
            Throwable cause = Problems.isFinal(e) ? e : e.getCause();
            problem.show(Glyph.WARNING, Problems.title(Problems.code(cause)), Problems.text(cause), Collections.singletonList(again));
        } else {
            actions.check(ok -> {
                if (ok) {
                    problem.show(Glyph.DOCUMENTS, "Your phone can't show this PDF", "Another way to open it:", actions.waysOut(item));
                } else {
                    problem.show(Glyph.WARNING, Problems.title(""), Problems.text(""), Collections.singletonList(again));
                }
            });
        }
    }

    private ParcelFileDescriptor open() throws IOException {
        RemoteFiles files = pc.files(activity);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            return RemoteFile.descriptor(activity, files, item.path());
        }
        File copy = File.createTempFile("page", ".pdf", activity.getCacheDir());
        try {
            try (RemoteFiles.Part part = files.open(item.path(), 0, -1, null); OutputStream out = new FileOutputStream(copy)) {
                byte[] buffer = new byte[64 << 10];
                int got;
                while (!gone && (got = part.stream.read(buffer)) > 0) {
                    out.write(buffer, 0, got);
                }
            }
            return ParcelFileDescriptor.open(copy, ParcelFileDescriptor.MODE_READ_ONLY);
        } finally {
            if (!copy.delete()) {
                LimeLog.info("The copy of the PDF is still there");
            }
        }
    }

    public int getPage() {
        return view.getPage();
    }

    public int getCount() {
        return view.getCount();
    }

    public View getPages() {
        return view;
    }

    public boolean isSharp() {
        return view.isSharp();
    }

    @Override
    protected void onDetachedFromWindow() {
        gone = true;
        pages.close();
        super.onDetachedFromWindow();
    }
}
