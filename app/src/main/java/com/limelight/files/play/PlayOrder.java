package com.limelight.files.play;

import com.limelight.files.FileItem;
import com.limelight.files.FileKind;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

public final class PlayOrder {
    private PlayOrder() {
    }

    public static List<FileItem> of(List<FileItem> folder, FileKind kind, FileItem opened) {
        List<FileItem> out = new ArrayList<>();
        for (FileItem item : folder) {
            if (!item.isFolder && item.kind() == kind) {
                out.add(item);
            }
        }
        if (indexOf(out, opened) < 0) {
            out.clear();
            out.add(opened);
        }
        return out;
    }

    public static int indexOf(List<FileItem> items, FileItem wanted) {
        for (int i = 0; i < items.size(); i++) {
            if (items.get(i).path().equalsIgnoreCase(wanted.path())) {
                return i;
            }
        }
        return -1;
    }

    static int[] shuffled(int count, int first, Random random) {
        List<Integer> rest = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            if (i != first) {
                rest.add(i);
            }
        }
        Collections.shuffle(rest, random);
        int[] out = new int[count];
        int at = 0;
        if (first >= 0 && first < count) {
            out[at++] = first;
        }
        for (int number : rest) {
            out[at++] = number;
        }
        return out;
    }
}
