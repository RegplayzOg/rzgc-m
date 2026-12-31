package com.limelight.ui.files;

import android.app.Activity;
import android.content.Intent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import com.limelight.files.FileItem;
import com.limelight.files.FileKind;
import com.limelight.files.PcLink;
import com.limelight.files.PcMemory;
import com.limelight.files.play.Music;
import com.limelight.files.play.PlayOrder;
import com.limelight.ui.files.music.NowPlaying;
import com.limelight.ui.files.pdf.PdfViewer;
import com.limelight.ui.files.picture.PictureViewer;
import com.limelight.ui.files.text.TextViewer;
import com.limelight.ui.files.video.VideoActivity;

import java.util.Collections;
import java.util.List;

public final class Viewers extends FrameLayout {
    static final String SHOW_MUSIC = "show_music";

    private final Activity activity;
    private final PcLink pc;
    private final Desk desk;
    private final Thumbs thumbs;
    private final FileActions actions;
    private final PcMemory memory;
    private final boolean overStream;

    Viewers(Activity activity, PcLink pc, Desk desk, Thumbs thumbs, FileActions actions, PcMemory memory, boolean overStream) {
        super(activity);
        this.activity = activity;
        this.pc = pc;
        this.desk = desk;
        this.thumbs = thumbs;
        this.actions = actions;
        this.memory = memory;
        this.overStream = overStream;
        setVisibility(GONE);
        actions.setQuiet(true);
    }

    static boolean canShow(FileItem item) {
        FileKind kind = item.kind();
        return kind == FileKind.VIDEO || kind == FileKind.SOUND || kind == FileKind.PICTURE || kind == FileKind.PDF
                || FileKind.isReadable(item.name);
    }

    static String verb(FileItem item) {
        FileKind kind = item.kind();
        return kind == FileKind.VIDEO || kind == FileKind.SOUND ? "Play" : kind == FileKind.PICTURE ? "View" : "Read";
    }

    static String glyph(FileItem item) {
        FileKind kind = item.kind();
        return kind == FileKind.VIDEO || kind == FileKind.SOUND ? Glyph.PLAY : kind == FileKind.PICTURE ? Glyph.EYE : Glyph.BOOK;
    }

    void open(FileItem item, List<FileItem> folder) {
        memory.opened(item);
        switch (item.kind()) {
            case VIDEO:
                VideoActivity.open(activity, activity.getIntent(), item, actions, overStream);
                break;
            case SOUND:
                play(item, folder);
                break;
            case PICTURE:
                List<FileItem> pictures = PlayOrder.of(folder, FileKind.PICTURE, item);
                show(new PictureViewer(activity, desk, thumbs, actions, pictures, PlayOrder.indexOf(pictures, item), this::close));
                break;
            case PDF:
                show(new PdfViewer(activity, pc, thumbs, actions, item, this::close));
                break;
            default:
                read(item);
                break;
        }
    }

    void read(FileItem item) {
        show(new TextViewer(activity, desk, thumbs, actions, item, this::close));
    }

    private void play(FileItem item, List<FileItem> folder) {
        Music music = Music.current();
        if (music == null || !music.pc.uuid.equals(pc.uuid) || !music.item().path().equals(item.path()) || music.problem() != null) {
            List<FileItem> songs = PlayOrder.of(folder, FileKind.SOUND, item);
            Music.play(activity, pc, songs, PlayOrder.indexOf(songs, item), back());
            actions.askToNotify();
        }
        showMusic();
    }

    private Intent back() {
        Intent launcher = activity.getPackageManager().getLaunchIntentForPackage(activity.getPackageName());
        if (overStream && launcher != null) {
            return launcher;
        }
        Intent back = new Intent(activity, FilesActivity.class).putExtra(SHOW_MUSIC, true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PcLink.copy(activity.getIntent(), back);
        return back;
    }

    void showMusic() {
        if (Music.current() != null) {
            show(new NowPlaying(activity, thumbs, actions, this::close));
        }
    }

    void show(View view) {
        removeAllViews();
        addView(view, Parts.filled());
        setVisibility(VISIBLE);
        cover(true);
        view.requestFocus();
        view.setAlpha(0f);
        view.animate().alpha(1f).setDuration(140);
    }

    private void cover(boolean on) {
        actions.setQuiet(!on);
        ViewGroup root = (ViewGroup) getParent();
        for (int i = 0; i < root.getChildCount(); i++) {
            if (root.getChildAt(i) != this) {
                root.getChildAt(i).setImportantForAccessibility(on ? IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS : IMPORTANT_FOR_ACCESSIBILITY_AUTO);
            }
        }
    }

    View shown() {
        return getVisibility() == VISIBLE && getChildCount() > 0 ? getChildAt(0) : null;
    }

    boolean close() {
        View view = shown();
        if (view == null) {
            return false;
        }
        removeAllViews();
        setVisibility(GONE);
        cover(false);
        return true;
    }

    boolean back(View view) {
        return view instanceof TextViewer && ((TextViewer) view).endFind();
    }

    void openAlone(FileItem item) {
        desk.ask(remote -> remote.list(item.folder), listing -> open(item, listing.items), problem -> open(item, Collections.singletonList(item)));
    }
}
