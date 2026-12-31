package com.limelight.files.play;

import android.content.Intent;

import androidx.media3.session.DefaultMediaNotificationProvider;
import androidx.media3.session.MediaSession;
import androidx.media3.session.MediaSessionService;

import com.limelight.R;

public class MusicService extends MediaSessionService {
    private static final String CHANNEL = "music";

    @Override
    public void onCreate() {
        super.onCreate();
        DefaultMediaNotificationProvider look = new DefaultMediaNotificationProvider.Builder(this)
                .setChannelId(CHANNEL).setChannelName(R.string.music_channel).build();
        look.setSmallIcon(R.drawable.ic_music);
        setMediaNotificationProvider(look);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        Music music = Music.current();
        if (music == null) {
            stopSelf();
            return START_NOT_STICKY;
        }
        for (MediaSession session : getSessions()) {
            if (session != music.session()) {
                removeSession(session);
            }
        }
        if (!isSessionAdded(music.session())) {
            addSession(music.session());
        }
        super.onStartCommand(intent, flags, startId);
        return START_NOT_STICKY;
    }

    @Override
    public MediaSession onGetSession(MediaSession.ControllerInfo controller) {
        Music music = Music.current();
        return music == null ? null : music.session();
    }

    @Override
    public void onDestroy() {
        Music.close();
        super.onDestroy();
    }
}
