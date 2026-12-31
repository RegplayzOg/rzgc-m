package com.limelight.files;

import java.util.ArrayList;
import java.util.List;

public final class RemotePath {
    public static final class Crumb {
        public final String name;
        public final String path;

        Crumb(String name, String path) {
            this.name = name;
            this.path = path;
        }
    }

    private RemotePath() {
    }

    public static String join(String folder, String name) {
        return folder.endsWith("\\") ? folder + name : folder + "\\" + name;
    }

    public static boolean isShare(String path) {
        return path.startsWith("\\\\");
    }

    public static boolean isRoot(String path) {
        return parent(path) == null;
    }

    public static String parent(String path) {
        int cut = path.lastIndexOf('\\');
        if (isShare(path)) {
            int server = path.indexOf('\\', 2);
            int share = server < 0 ? -1 : path.indexOf('\\', server + 1);
            return share < 0 ? null : path.substring(0, cut);
        }
        if (path.length() <= 3 || cut < 2) {
            return null;
        }
        return cut == 2 ? path.substring(0, 3) : path.substring(0, cut);
    }

    public static String name(String path) {
        if (isRoot(path)) {
            return path.endsWith("\\") && !isShare(path) ? path.substring(0, path.length() - 1) : path;
        }
        return path.substring(path.lastIndexOf('\\') + 1);
    }

    public static List<Crumb> crumbs(String path) {
        List<Crumb> out = new ArrayList<>();
        String at = path;
        while (at != null) {
            out.add(0, new Crumb(name(at), at));
            at = parent(at);
        }
        return out;
    }

    public static String extension(String name) {
        int dot = name.lastIndexOf('.');
        return dot <= 0 || dot == name.length() - 1 ? "" : name.substring(dot + 1).toLowerCase(java.util.Locale.ROOT);
    }

    public static String stem(String name) {
        String extension = extension(name);
        return extension.isEmpty() ? name : name.substring(0, name.length() - extension.length() - 1);
    }

    public static String cleanName(String name) {
        String out = name == null ? "" : name.replaceAll("[\\x00-\\x1F<>:\"/\\\\|?*]", "_").replaceAll("[. ]+$", "").trim();
        if (out.length() > 200) {
            String extension = extension(out);
            boolean keep = !extension.isEmpty() && extension.length() < 12;
            out = out.substring(0, 180).trim() + (keep ? "." + extension : "");
        }
        return out.isEmpty() ? "Phone file" : out;
    }

    public static String nameProblem(String name) {
        if (name.trim().isEmpty()) {
            return "Type a name first.";
        }
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            if (c < 32 || "<>:\"/\\|?*".indexOf(c) >= 0) {
                return "Windows names can't contain  < > : \" / \\ | ? *";
            }
        }
        if (name.endsWith(".") || name.endsWith(" ") || name.startsWith(" ")) {
            return "Windows names can't start with a space or end with a space or a dot.";
        }
        return name.length() > 240 ? "That name is too long." : null;
    }
}
