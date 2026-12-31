package com.limelight.files.play;

import android.net.Uri;

import androidx.media3.common.C;
import androidx.media3.common.PlaybackException;
import androidx.media3.datasource.BaseDataSource;
import androidx.media3.datasource.DataSourceException;
import androidx.media3.datasource.DataSpec;

import com.limelight.files.FileItem;
import com.limelight.files.RemoteFile;

import java.io.IOException;

public final class PcDataSource extends BaseDataSource {
    private static final String SCHEME = "pc";
    private static final String PATH = "path";
    private static final String TEXT = "text";

    private final OpenFiles files;
    private RemoteFile file;
    private byte[] text;
    private String path;
    private Uri uri;
    private long at;
    private long left;
    private boolean started;

    public PcDataSource(OpenFiles files) {
        super(true);
        this.files = files;
    }

    public static Uri uri(FileItem item, boolean asText) {
        Uri.Builder uri = new Uri.Builder().scheme(SCHEME).authority("file").appendPath(item.name)
                .appendQueryParameter(PATH, item.path());
        return (asText ? uri.appendQueryParameter(TEXT, "1") : uri).build();
    }

    @Override
    public long open(DataSpec spec) throws IOException {
        uri = spec.uri;
        path = uri.getQueryParameter(PATH);
        transferInitializing(spec);
        long size;
        if (uri.getQueryParameter(TEXT) != null) {
            text = files.text(path);
            size = text.length;
        } else {
            file = files.get(path);
            size = file.size;
        }
        if (spec.position > size) {
            throw new DataSourceException(PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE);
        }
        at = spec.position;
        left = spec.length == C.LENGTH_UNSET ? size - at : Math.min(spec.length, size - at);
        started = true;
        transferStarted(spec);
        return left;
    }

    @Override
    public int read(byte[] buffer, int offset, int length) throws IOException {
        if (length == 0) {
            return 0;
        }
        if (left == 0) {
            return C.RESULT_END_OF_INPUT;
        }
        int wanted = (int) Math.min(length, left);
        int got;
        if (text != null) {
            got = wanted;
            System.arraycopy(text, (int) at, buffer, offset, got);
        } else {
            try {
                got = file.read(at, buffer, offset, wanted);
            } catch (IOException e) {
                files.failed(path, e);
                throw e;
            }
        }
        if (got < 0) {
            return C.RESULT_END_OF_INPUT;
        }
        at += got;
        left -= got;
        bytesTransferred(got);
        return got;
    }

    @Override
    public Uri getUri() {
        return uri;
    }

    @Override
    public void close() {
        file = null;
        text = null;
        if (started) {
            started = false;
            transferEnded();
        }
    }
}
