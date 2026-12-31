package com.limelight.files.play;

import androidx.media3.common.PlaybackException;

import com.limelight.files.Problems;

public final class Trouble {
    public static final Trouble FORMAT = new Trouble(null);

    private final Throwable cause;

    private Trouble(Throwable cause) {
        this.cause = cause;
    }

    public static Trouble of(PlaybackException error) {
        for (Throwable cause = error.getCause(); cause != null; cause = cause.getCause()) {
            if (Problems.isFinal(cause)) {
                return new Trouble(cause);
            }
        }
        boolean network = error.errorCode >= PlaybackException.ERROR_CODE_IO_UNSPECIFIED
                && error.errorCode < PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED;
        return network ? new Trouble(error) : FORMAT;
    }

    public boolean isNetwork() {
        return cause instanceof PlaybackException;
    }

    public String title(String what) {
        return this == FORMAT ? "Your phone can't play " + what : isNetwork() ? "Can't reach the PC" : Problems.title(Problems.code(cause));
    }

    public String words(String what) {
        return this == FORMAT ? "Your phone can't play " + what : isNetwork() ? Problems.text("") : Problems.text(cause);
    }
}
