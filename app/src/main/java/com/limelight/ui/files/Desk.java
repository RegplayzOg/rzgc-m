package com.limelight.ui.files;

import com.limelight.files.RemoteFiles;

import java.io.IOException;

public interface Desk {
    interface Work<T> {
        T run(RemoteFiles files) throws IOException;
    }

    interface Then<T> {
        void done(T value);
    }

    <T> void ask(Work<T> work, Then<T> done, Then<Exception> failed);
}
