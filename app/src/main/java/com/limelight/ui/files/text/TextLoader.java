package com.limelight.ui.files.text;

import com.limelight.files.FileItem;
import com.limelight.files.RemoteFiles;
import com.limelight.files.TextBytes;
import com.limelight.ui.files.Desk;

final class TextLoader {
    interface Listener {
        void onText(String text);

        void onStopped(Exception problem);
    }

    static final long MOST = 16L << 20;

    private static final int STEP = 256 << 10;

    private static final class Piece {
        String text;
        int length;
        String tag;
        long total;
    }

    private final Desk desk;
    private final FileItem item;
    private final Listener listener;
    private final TextBytes decoder = new TextBytes();
    private long at;
    private long total = -1;
    private String tag;
    private boolean busy;
    private boolean closed;

    TextLoader(Desk desk, FileItem item, Listener listener) {
        this.desk = desk;
        this.item = item;
        this.listener = listener;
    }

    boolean hasMore() {
        return total < 0 || at < Math.min(total, MOST);
    }

    boolean isCut() {
        return total > MOST;
    }

    long total() {
        return total;
    }

    void next() {
        if (busy || closed || !hasMore()) {
            return;
        }
        busy = true;
        desk.ask(files -> {
            Piece piece = new Piece();
            byte[] data = new byte[STEP];
            try (RemoteFiles.Part part = files.open(item.path(), at, at + STEP - 1, tag)) {
                int got;
                while (piece.length < STEP && (got = part.stream.read(data, piece.length, STEP - piece.length)) > 0) {
                    piece.length += got;
                }
                piece.tag = part.tag;
                piece.total = part.total;
            }
            piece.text = decoder.next(data, piece.length, at + piece.length < piece.total);
            return piece;
        }, piece -> {
            busy = false;
            tag = piece.tag;
            total = piece.length == 0 ? at : piece.total;
            at += piece.length;
            if (!closed) {
                listener.onText(piece.text);
            }
        }, problem -> {
            busy = false;
            if (!closed) {
                listener.onStopped(problem);
            }
        });
    }

    void close() {
        closed = true;
    }
}
