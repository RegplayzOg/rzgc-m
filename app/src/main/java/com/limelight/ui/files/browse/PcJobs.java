package com.limelight.ui.files.browse;

import android.os.Handler;
import android.os.Looper;
import android.view.View;

import com.limelight.files.Problems;
import com.limelight.files.RemoteFiles;
import com.limelight.files.RemotePath;
import com.limelight.ui.files.Desk;
import com.limelight.ui.files.FileActions;
import com.limelight.ui.files.Strip;

import java.util.List;

public final class PcJobs {
    private static final long CHECK_MS = 400;
    private static final int MOST_MISSES = 8;

    private final Desk desk;
    private final FileActions actions;
    private final Strip strip;
    private final Runnable refresh;
    private final Handler main = new Handler(Looper.getMainLooper());
    private boolean busy;

    public PcJobs(Desk desk, FileActions actions, Strip strip, Runnable refresh) {
        this.desk = desk;
        this.actions = actions;
        this.strip = strip;
        this.refresh = refresh;
    }

    private static String name(List<String> paths) {
        return paths.size() == 1 ? RemotePath.name(paths.get(0)) : paths.size() + " items";
    }

    public void start(String work, String doing, List<String> paths, String target) {
        if (busy) {
            actions.toast("Wait until the PC is done with the last one");
            return;
        }
        busy = true;
        strip.words(doing + " " + name(paths), "");
        strip.progress(0);
        strip.buttons(null, null, null, null);
        strip.setVisibility(View.VISIBLE);
        desk.ask(remote -> remote.startJob(work, paths, target), state -> follow(state, paths, 0), this::failed);
    }

    private void end() {
        busy = false;
        strip.setVisibility(View.GONE);
        refresh.run();
    }

    private void failed(Exception problem) {
        end();
        actions.complain(problem);
    }

    private void follow(RemoteFiles.Job state, List<String> paths, int misses) {
        if (state.done) {
            end();
            if (state.error.equals("no_recycle_bin")) {
                actions.sheet().title("Delete " + name(paths) + " for good?")
                        .text("This drive has no Recycle Bin, so you can't get it back.")
                        .buttons("Cancel", "Delete for good", () -> start("erase", "Deleting", paths, null)).show();
            } else if (!state.error.isEmpty() && !state.error.equals("cancelled")) {
                actions.complain(state.error);
            }
            return;
        }
        strip.progress(state.of <= 0 ? 0 : (int) (state.at * 100 / state.of));
        strip.buttons("Cancel", v -> {
            strip.buttons(null, null, null, null);
            desk.ask(remote -> {
                remote.cancelJob(state.id);
                return true;
            }, done -> {
            }, actions::complain);
        }, null, null);
        main.postDelayed(() -> desk.ask(remote -> remote.job(state.id), next -> follow(next, paths, 0), problem -> {
            if (Problems.isFinal(problem) || misses > MOST_MISSES) {
                failed(problem);
            } else {
                follow(state, paths, misses + 1);
            }
        }), CHECK_MS);
    }

    public void close() {
        main.removeCallbacksAndMessages(null);
    }
}
