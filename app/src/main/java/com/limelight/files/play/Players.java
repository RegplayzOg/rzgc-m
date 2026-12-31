package com.limelight.files.play;

import android.content.Context;

import androidx.media3.common.AudioAttributes;
import androidx.media3.common.C;
import androidx.media3.datasource.DataSource;
import androidx.media3.exoplayer.DefaultLoadControl;
import androidx.media3.exoplayer.DefaultRenderersFactory;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy;
import androidx.media3.extractor.DefaultExtractorsFactory;

import com.limelight.files.Problems;

public final class Players {
    public static final long PATIENCE_MS = 25_000;
    public static final long JUMP_MS = 10_000;

    private static final int MOST_BUFFER = 64 << 20;

    private Players() {
    }

    public static ExoPlayer create(Context context, DataSource.Factory files, boolean video) {
        int room = (int) Math.min(MOST_BUFFER, Runtime.getRuntime().maxMemory() / 5);
        DefaultMediaSourceFactory sources = new DefaultMediaSourceFactory(files,
                new DefaultExtractorsFactory().setConstantBitrateSeekingEnabled(true));
        sources.setLoadErrorHandlingPolicy(new DefaultLoadErrorHandlingPolicy() {
            @Override
            public long getRetryDelayMsFor(LoadErrorInfo info) {
                return Problems.isFinal(info.exception) ? C.TIME_UNSET : super.getRetryDelayMsFor(info);
            }
        });
        return new ExoPlayer.Builder(context.getApplicationContext())
                .setRenderersFactory(new DefaultRenderersFactory(context.getApplicationContext()).setEnableDecoderFallback(true))
                .setMediaSourceFactory(sources)
                .setLoadControl(new DefaultLoadControl.Builder().setTargetBufferBytes(video ? room : room / 4).build())
                .setAudioAttributes(new AudioAttributes.Builder().setUsage(C.USAGE_MEDIA)
                        .setContentType(video ? C.AUDIO_CONTENT_TYPE_MOVIE : C.AUDIO_CONTENT_TYPE_MUSIC).build(), true)
                .setHandleAudioBecomingNoisy(true)
                .setWakeMode(video ? C.WAKE_MODE_NONE : C.WAKE_MODE_NETWORK)
                .setSeekBackIncrementMs(JUMP_MS)
                .setSeekForwardIncrementMs(JUMP_MS)
                .build();
    }
}
