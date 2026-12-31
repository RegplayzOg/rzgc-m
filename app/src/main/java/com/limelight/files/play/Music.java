package com.limelight.files.play;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import androidx.media3.common.MediaItem;
import androidx.media3.common.MediaMetadata;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.source.ShuffleOrder;
import androidx.media3.session.MediaSession;

import com.limelight.LimeLog;
import com.limelight.files.FileItem;
import com.limelight.files.PcLink;
import com.limelight.files.PcMemory;
import com.limelight.files.Problems;
import com.limelight.files.RemotePath;
import com.limelight.files.Transfers;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class Music implements Player.Listener {
    public interface Listener {
        void onMusicChanged();
    }

    private static final String SHUFFLE = "music_shuffle";
    private static final String REPEAT = "music_repeat";
    private static final int COVER_SIDE = 1024;
    private static final long LONG_SOUND_MS = 15 * 60_000;

    private static final List<Listener> listeners = new CopyOnWriteArrayList<>();
    private static Music current;

    public final PcLink pc;
    private final Context context;
    private final SharedPreferences prefs;
    private final List<FileItem> songs;
    private final OpenFiles files;
    private final ExoPlayer player;
    private final MediaSession session;
    private final PcMemory memory;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService painter = Executors.newSingleThreadExecutor();
    private Bitmap cover;
    private byte[] coverData;
    private String problem;
    private int failures;
    private boolean closed;

    private Music(Context context, PcLink pc, List<FileItem> songs, Intent back) {
        this.context = context.getApplicationContext();
        this.pc = pc;
        this.songs = new ArrayList<>(songs);
        prefs = this.context.getSharedPreferences(Transfers.PREFS, Context.MODE_PRIVATE);
        memory = PcMemory.of(this.context, pc);
        files = new OpenFiles(() -> pc.files(this.context), Players.PATIENCE_MS);
        player = Players.create(this.context, () -> new PcDataSource(files), false);
        player.addListener(this);
        session = new MediaSession.Builder(this.context, player).setId("music")
                .setSessionActivity(PendingIntent.getActivity(this.context, 0, back,
                        PendingIntent.FLAG_UPDATE_CURRENT
                                | (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M ? PendingIntent.FLAG_IMMUTABLE : 0))).build();
    }

    public static Music current() {
        return current;
    }

    public static void addListener(Listener listener) {
        listeners.add(listener);
    }

    public static void removeListener(Listener listener) {
        listeners.remove(listener);
    }

    private static void tell() {
        for (Listener listener : listeners) {
            listener.onMusicChanged();
        }
    }

    public static void play(Context context, PcLink pc, List<FileItem> songs, int index, Intent back) {
        if (current != null) {
            current.end();
        }
        Music music = new Music(context, pc, songs, back);
        current = music;
        music.start(index);
        try {
            music.context.startService(new Intent(music.context, MusicService.class));
        } catch (IllegalStateException e) {
            LimeLog.warning("Music plays without its service: " + e.getMessage());
        }
        tell();
    }

    public static void close() {
        Music music = current;
        if (music == null) {
            return;
        }
        current = null;
        music.end();
        music.context.stopService(new Intent(music.context, MusicService.class));
        tell();
    }

    private void start(int index) {
        List<MediaItem> items = new ArrayList<>();
        for (FileItem song : songs) {
            items.add(new MediaItem.Builder().setMediaId(song.path()).setUri(PcDataSource.uri(song, false)).build());
        }
        PcMemory.Spot spot = memory.spot(songs.get(index).path());
        player.setMediaItems(items, index, spot == null ? 0 : spot.position);
        player.setRepeatMode(prefs.getInt(REPEAT, Player.REPEAT_MODE_OFF));
        if (prefs.getBoolean(SHUFFLE, false)) {
            mix(index);
        }
        player.prepare();
        player.play();
    }

    private void end() {
        remember();
        closed = true;
        session.release();
        player.release();
        files.close();
        painter.shutdownNow();
    }

    private void remember() {
        if (player.getDuration() >= LONG_SOUND_MS) {
            memory.stopped(item().path(), player.getCurrentPosition(), player.getDuration());
        }
    }

    private void mix(int first) {
        Random random = new Random();
        player.setShuffleOrder(new ShuffleOrder.DefaultShuffleOrder(PlayOrder.shuffled(songs.size(), first, random), random.nextLong()));
        player.setShuffleModeEnabled(true);
    }

    MediaSession session() {
        return session;
    }

    public Player player() {
        return player;
    }

    public FileItem item() {
        return songs.get(Math.max(0, Math.min(songs.size() - 1, player.getCurrentMediaItemIndex())));
    }

    public String title() {
        CharSequence title = player.getMediaMetadata().title;
        return title == null || title.length() == 0 ? RemotePath.stem(item().name) : title.toString();
    }

    public String artist() {
        MediaMetadata data = player.getMediaMetadata();
        CharSequence artist = data.artist != null ? data.artist : data.albumArtist;
        return artist == null || artist.length() == 0 ? RemotePath.name(item().folder) : artist.toString();
    }

    public Bitmap cover() {
        return cover;
    }

    public String problem() {
        return problem;
    }

    public boolean isPlaying() {
        return player.getPlayWhenReady() && player.getPlaybackState() != Player.STATE_ENDED && player.getPlayerError() == null;
    }

    public void toggle() {
        if (isPlaying()) {
            player.pause();
            return;
        }
        problem = null;
        if (player.getPlaybackState() == Player.STATE_ENDED) {
            player.seekToDefaultPosition();
        }
        player.prepare();
        player.play();
    }

    public void next() {
        go(true);
    }

    public void previous() {
        go(false);
    }

    private void go(boolean forward) {
        remember();
        problem = null;
        failures = 0;
        if (forward) {
            player.seekToNextMediaItem();
        } else {
            player.seekToPrevious();
        }
        player.prepare();
        player.play();
    }

    public void pick(int index) {
        remember();
        problem = null;
        failures = 0;
        player.seekToDefaultPosition(index);
        player.prepare();
        player.play();
    }

    public void toggleShuffle() {
        boolean on = !player.getShuffleModeEnabled();
        prefs.edit().putBoolean(SHUFFLE, on).apply();
        if (on) {
            mix(player.getCurrentMediaItemIndex());
        } else {
            player.setShuffleModeEnabled(false);
        }
        tell();
    }

    public void nextRepeat() {
        int mode = player.getRepeatMode();
        int next = mode == Player.REPEAT_MODE_OFF ? Player.REPEAT_MODE_ALL
                : mode == Player.REPEAT_MODE_ALL ? Player.REPEAT_MODE_ONE : Player.REPEAT_MODE_OFF;
        prefs.edit().putInt(REPEAT, next).apply();
        player.setRepeatMode(next);
        tell();
    }

    public List<Integer> upNext(int most) {
        List<Integer> out = new ArrayList<>();
        int at = player.getCurrentMediaItemIndex();
        while (out.size() < Math.min(most, songs.size() - 1)) {
            at = player.getCurrentTimeline().getNextWindowIndex(at,
                    player.getRepeatMode() == Player.REPEAT_MODE_ALL ? Player.REPEAT_MODE_ALL : Player.REPEAT_MODE_OFF,
                    player.getShuffleModeEnabled());
            if (at < 0 || at == player.getCurrentMediaItemIndex()) {
                break;
            }
            out.add(at);
        }
        return out;
    }

    public FileItem song(int index) {
        return songs.get(index);
    }

    @Override
    public void onEvents(Player from, Player.Events events) {
        if (closed) {
            return;
        }
        if (events.contains(Player.EVENT_MEDIA_METADATA_CHANGED) || events.contains(Player.EVENT_MEDIA_ITEM_TRANSITION)) {
            paint();
        }
        if (events.contains(Player.EVENT_PLAYBACK_STATE_CHANGED) && player.getPlaybackState() == Player.STATE_READY) {
            nameIt();
        }
        if (events.contains(Player.EVENT_IS_PLAYING_CHANGED)) {
            if (player.isPlaying()) {
                failures = 0;
                problem = null;
            } else {
                remember();
            }
        }
        tell();
    }

    private void nameIt() {
        MediaItem item = player.getCurrentMediaItem();
        CharSequence title = player.getMediaMetadata().title;
        if (item != null && (title == null || title.length() == 0)) {
            player.replaceMediaItem(player.getCurrentMediaItemIndex(), item.buildUpon()
                    .setMediaMetadata(new MediaMetadata.Builder().setTitle(title()).setArtist(artist()).build()).build());
        }
    }

    private void paint() {
        byte[] data = player.getMediaMetadata().artworkData;
        if (data == coverData || data != null && coverData != null && Arrays.equals(data, coverData)) {
            return;
        }
        coverData = data;
        cover = null;
        if (data == null) {
            return;
        }
        painter.execute(() -> {
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(data, 0, data.length, options);
            options.inSampleSize = 1;
            while (Math.max(options.outWidth, options.outHeight) / options.inSampleSize > COVER_SIDE) {
                options.inSampleSize *= 2;
            }
            options.inJustDecodeBounds = false;
            Bitmap ready = BitmapFactory.decodeByteArray(data, 0, data.length, options);
            main.post(() -> {
                if (!closed && data == coverData) {
                    cover = ready;
                    tell();
                }
            });
        });
    }

    @Override
    public void onPlayerError(PlaybackException error) {
        LimeLog.warning("Music: " + error.getErrorCodeName());
        problem = Trouble.of(error).words("this song");
        failures++;
        if (Trouble.of(error) == Trouble.FORMAT && player.hasNextMediaItem() && failures < songs.size()) {
            player.seekToNextMediaItem();
            player.prepare();
        }
        tell();
    }
}
