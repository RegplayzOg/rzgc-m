package com.limelight.ui.files;

import android.app.Activity;
import android.content.Intent;

import com.limelight.files.PcLink;

public class FilesOverStreamActivity extends FilesActivity {
    public static void open(Activity stream, Intent streamIntent) {
        Intent intent = new Intent(stream, FilesOverStreamActivity.class);
        PcLink.copy(streamIntent, intent);
        intent.addFlags(Intent.FLAG_ACTIVITY_NO_USER_ACTION | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        stream.startActivity(intent);
    }

    @Override
    protected boolean isOverStream() {
        return true;
    }
}
