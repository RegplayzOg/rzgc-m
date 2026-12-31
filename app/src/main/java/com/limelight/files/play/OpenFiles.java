package com.limelight.files.play;

import com.limelight.files.Problems;
import com.limelight.files.RemoteFile;
import com.limelight.files.RemoteFiles;
import com.limelight.files.TextBytes;

import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

public final class OpenFiles implements Closeable {
    public interface Source {
        RemoteFiles files() throws IOException;
    }

    private static final int KEPT = 3;
    private static final int LONGEST_TEXT = 8 << 20;

    private final Source source;
    private final long patienceMs;
    private final Map<String, RemoteFile> open = new LinkedHashMap<>(KEPT, 0.75f, true);
    private boolean closed;

    public OpenFiles(Source source, long patienceMs) {
        this.source = source;
        this.patienceMs = patienceMs;
    }

    RemoteFile get(String path) throws IOException {
        synchronized (open) {
            RemoteFile known = open.get(path);
            if (known != null) {
                return known;
            }
        }
        RemoteFile fresh = RemoteFile.forPlayer(source.files(), path, patienceMs);
        synchronized (open) {
            RemoteFile known = open.get(path);
            if (known != null || closed) {
                fresh.close();
                if (known == null) {
                    throw new IOException("Playing is over");
                }
                return known;
            }
            open.put(path, fresh);
            if (open.size() > KEPT) {
                String oldest = open.keySet().iterator().next();
                open.remove(oldest).close();
            }
            return fresh;
        }
    }

    void failed(String path, IOException problem) {
        if (Problems.isFinal(problem)) {
            synchronized (open) {
                RemoteFile file = open.remove(path);
                if (file != null) {
                    file.close();
                }
            }
        }
    }

    byte[] text(String path) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (RemoteFiles.Part part = source.files().open(path, 0, LONGEST_TEXT - 1, null)) {
            byte[] buffer = new byte[16 << 10];
            int got;
            while ((got = part.stream.read(buffer)) > 0) {
                out.write(buffer, 0, got);
            }
        }
        return TextBytes.decode(out.toByteArray(), out.size() >= LONGEST_TEXT).getBytes(StandardCharsets.UTF_8);
    }

    @Override
    public void close() {
        synchronized (open) {
            closed = true;
            for (RemoteFile file : open.values()) {
                file.close();
            }
            open.clear();
        }
    }
}
