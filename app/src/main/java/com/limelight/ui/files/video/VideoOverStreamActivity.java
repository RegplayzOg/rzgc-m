package com.limelight.ui.files.video;

import com.limelight.binding.audio.AndroidAudioRenderer;
import com.limelight.files.Transfers;

public class VideoOverStreamActivity extends VideoActivity {
    @Override
    protected boolean isOverStream() {
        return true;
    }

    @Override
    protected void onStart() {
        super.onStart();
        Transfers.coverStream(true);
        AndroidAudioRenderer.setHushed(true);
    }

    @Override
    protected void onStop() {
        AndroidAudioRenderer.setHushed(false);
        Transfers.coverStream(false);
        super.onStop();
    }
}
