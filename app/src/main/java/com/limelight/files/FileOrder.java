package com.limelight.files;

import java.util.Comparator;

public enum FileOrder implements Comparator<FileItem> {
    NAME("Name"),
    NEWEST("Newest first"),
    OLDEST("Oldest first"),
    LARGEST("Largest first"),
    TYPE("Type");

    public final String label;

    FileOrder(String label) {
        this.label = label;
    }

    public static FileOrder read(String saved) {
        for (FileOrder order : values()) {
            if (order.name().equals(saved)) {
                return order;
            }
        }
        return NAME;
    }

    @Override
    public int compare(FileItem a, FileItem b) {
        if (a.isFolder != b.isFolder) {
            return a.isFolder ? -1 : 1;
        }
        int out = 0;
        switch (this) {
            case NEWEST:
                out = Long.compare(b.modified, a.modified);
                break;
            case OLDEST:
                out = Long.compare(a.modified, b.modified);
                break;
            case LARGEST:
                out = Long.compare(b.size, a.size);
                break;
            case TYPE:
                out = a.isFolder ? 0 : RemotePath.extension(a.name).compareTo(RemotePath.extension(b.name));
                break;
            default:
                break;
        }
        return out != 0 ? out : names(a.name, b.name);
    }

    private static boolean digit(char c) {
        return c >= '0' && c <= '9';
    }

    public static int names(String a, String b) {
        int i = 0;
        int j = 0;
        while (i < a.length() && j < b.length()) {
            char x = a.charAt(i);
            char y = b.charAt(j);
            if (digit(x) && digit(y)) {
                int startX = i;
                int startY = j;
                while (i < a.length() && a.charAt(i) == '0') {
                    i++;
                }
                while (j < b.length() && b.charAt(j) == '0') {
                    j++;
                }
                int fromX = i;
                int fromY = j;
                while (i < a.length() && digit(a.charAt(i))) {
                    i++;
                }
                while (j < b.length() && digit(b.charAt(j))) {
                    j++;
                }
                int out = Integer.compare(i - fromX, j - fromY);
                if (out == 0) {
                    out = a.substring(fromX, i).compareTo(b.substring(fromY, j));
                }
                if (out == 0) {
                    out = Integer.compare(i - startX, j - startY);
                }
                if (out != 0) {
                    return out;
                }
                continue;
            }
            int out = Character.compare(Character.toLowerCase(x), Character.toLowerCase(y));
            if (out != 0) {
                return out;
            }
            i++;
            j++;
        }
        int out = Integer.compare(a.length() - i, b.length() - j);
        return out != 0 ? out : a.compareTo(b);
    }
}
