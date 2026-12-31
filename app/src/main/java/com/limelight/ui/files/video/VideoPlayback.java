package com.limelight.ui.files.video;

import android.content.Context;
import android.net.Uri;

import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.ForwardingPlayer;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MediaMetadata;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.TrackSelectionOverride;
import androidx.media3.common.Tracks;
import androidx.media3.common.VideoSize;
import androidx.media3.common.text.Cue;
import androidx.media3.common.text.CueGroup;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.session.MediaSession;

import com.limelight.LimeLog;
import com.limelight.files.FileItem;
import com.limelight.files.FileKind;
import com.limelight.files.FileOrder;
import com.limelight.files.PcLink;
import com.limelight.files.PcMemory;
import com.limelight.files.RemoteFiles;
import com.limelight.files.RemotePath;
import com.limelight.files.Subtitles;
import com.limelight.files.Transfers;
import com.limelight.files.play.OpenFiles;
import com.limelight.files.play.PcDataSource;
import com.limelight.files.play.PlayOrder;
import com.limelight.files.play.Players;
import com.limelight.files.play.Trouble;
import com.limelight.ui.files.Desk;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

final class VideoPlayback implements Player.Listener {
    interface Listener {
        void onItem();

        void onState();

        void onCues(List<Cue> cues);

        void onShape(float ratio);

        void onContinued(long at);

        void onNoSound();

        void onTrouble(Trouble trouble);
    }

    static final class Track {
        final String name;
        final boolean chosen;
        final Tracks.Group group;
        final int index;

        Track(String name, boolean chosen, Tracks.Group group, int index) {
            this.name = name;
            this.chosen = chosen;
            this.group = group;
            this.index = index;
        }
    }

    private static final String CAPTIONS_OFF = "captions_off";
    private static final long SAVE_MS = 5000;
    private static int sessions;

    private final Context context;
    private final Desk desk;
    private final Listener listener;
    private final PcMemory memory;
    private final OpenFiles files;
    private final ExoPlayer player;
    private final MediaSession session;
    private List<FileItem> folder;
    private List<FileItem> queue;
    private FileItem item;
    private long savedAt;
    private boolean settled;
    private boolean closed;

    VideoPlayback(Context context, PcLink pc, Desk desk, Listener listener) {
        this.context = context.getApplicationContext();
        this.desk = desk;
        this.listener = listener;
        memory = PcMemory.of(this.context, pc);
        files = new OpenFiles(() -> pc.files(this.context), Players.PATIENCE_MS);
        player = Players.create(this.context, () -> new PcDataSource(files), true);
        player.addListener(this);
        session = new MediaSession.Builder(this.context, new ForwardingPlayer(player) {
            @Override
            public Commands getAvailableCommands() {
                return super.getAvailableCommands().buildUpon()
                        .addIf(COMMAND_SEEK_TO_NEXT, hasNext()).addIf(COMMAND_SEEK_TO_NEXT_MEDIA_ITEM, hasNext())
                        .addIf(COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM, hasPrevious()).build();
            }

            @Override
            public boolean isCommandAvailable(int command) {
                return getAvailableCommands().contains(command);
            }

            @Override
            public void seekToNext() {
                step(1);
            }

            @Override
            public void seekToNextMediaItem() {
                step(1);
            }

            @Override
            public void seekToPrevious() {
                previous();
            }

            @Override
            public void seekToPreviousMediaItem() {
                step(-1);
            }
        }).setId("video" + ++sessions).build();
        Transfers.get(this.context).lendToPlayer(1);
    }

    ExoPlayer player() {
        return player;
    }

    FileItem item() {
        return item;
    }

    void open(FileItem wanted) {
        remember();
        item = wanted;
        settled = false;
        player.stop();
        player.clearMediaItems();
        memory.opened(wanted);
        listener.onItem();
        if (folder != null) {
            start(wanted);
            return;
        }
        FileOrder order = FileOrder.read(context.getSharedPreferences(Transfers.PREFS, Context.MODE_PRIVATE).getString("order", null));
        desk.ask(remote -> {
            RemoteFiles.Listing listing = remote.list(wanted.folder);
            List<FileItem> sorted = new ArrayList<>(listing.items);
            Collections.sort(sorted, order);
            return sorted;
        }, sorted -> {
            if (!closed && item == wanted) {
                folder = sorted;
                start(wanted);
            }
        }, problem -> {
            if (!closed && item == wanted) {
                start(wanted);
            }
        });
    }

    private void start(FileItem wanted) {
        queue = PlayOrder.of(folder == null ? Collections.singletonList(wanted) : folder, FileKind.VIDEO, wanted);
        List<MediaItem.SubtitleConfiguration> captions = new ArrayList<>();
        List<Subtitles.Found> found = Subtitles.match(wanted.name, folder == null ? Collections.emptyList() : folder);
        for (int i = 0; i < found.size(); i++) {
            Subtitles.Found one = found.get(i);
            Uri uri = PcDataSource.uri(one.item, true);
            captions.add(new MediaItem.SubtitleConfiguration.Builder(uri).setMimeType(captionType(one.item.name))
                    .setLanguage(one.language).setLabel(one.label).setSelectionFlags(i == 0 ? C.SELECTION_FLAG_DEFAULT : 0).build());
        }
        player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon().clearOverrides()
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, captionsOff()).build());
        PcMemory.Spot spot = memory.spot(wanted.path());
        player.setMediaItem(new MediaItem.Builder().setMediaId(wanted.path()).setUri(PcDataSource.uri(wanted, false))
                .setSubtitleConfigurations(captions)
                .setMediaMetadata(new MediaMetadata.Builder().setTitle(RemotePath.stem(wanted.name)).build())
                .build(), spot == null ? 0 : spot.position);
        player.prepare();
        player.play();
        listener.onItem();
        if (spot != null) {
            listener.onContinued(spot.position);
        }
    }

    private static String captionType(String name) {
        switch (RemotePath.extension(name)) {
            case "vtt":
                return MimeTypes.TEXT_VTT;
            case "ass":
            case "ssa":
                return MimeTypes.TEXT_SSA;
            default:
                return MimeTypes.APPLICATION_SUBRIP;
        }
    }

    private boolean captionsOff() {
        return context.getSharedPreferences(Transfers.PREFS, Context.MODE_PRIVATE).getBoolean(CAPTIONS_OFF, false);
    }

    private int index() {
        return queue == null ? -1 : PlayOrder.indexOf(queue, item);
    }

    boolean hasNext() {
        return queue != null && index() + 1 < queue.size();
    }

    boolean hasPrevious() {
        return queue != null && index() > 0;
    }

    FileItem next() {
        return hasNext() ? queue.get(index() + 1) : null;
    }

    boolean hasMany() {
        return queue != null && queue.size() > 1;
    }

    String place() {
        return hasMany() ? index() + 1 + " of " + queue.size() : "";
    }

    void step(int by) {
        int wanted = index() + by;
        if (queue != null && wanted >= 0 && wanted < queue.size()) {
            open(queue.get(wanted));
        }
    }

    void previous() {
        if (player.getCurrentPosition() > 4000 || !hasPrevious()) {
            seek(0);
        } else {
            step(-1);
        }
    }

    boolean isOver() {
        return player.getPlaybackState() == Player.STATE_ENDED;
    }

    boolean isGoing() {
        return player.getPlayWhenReady() && !isOver() && player.getPlayerError() == null;
    }

    boolean isWaiting() {
        return item != null && !isOver() && player.getPlayerError() == null && player.getPlaybackState() != Player.STATE_READY;
    }

    void toggle() {
        if (isOver()) {
            seek(0);
            player.play();
        } else if (player.getPlayWhenReady()) {
            player.pause();
        } else {
            player.play();
        }
    }

    boolean canSeek() {
        return player.isCurrentMediaItemSeekable();
    }

    void seek(long to) {
        long length = player.getDuration();
        player.seekTo(Math.max(0, length == C.TIME_UNSET ? to : Math.min(length, to)));
        savedAt = 0;
    }

    void again() {
        player.prepare();
        player.play();
    }

    void remember() {
        if (item != null && settled && player.getDuration() > 0 && player.isCurrentMediaItemSeekable()) {
            memory.stopped(item.path(), isOver() ? player.getDuration() : player.getCurrentPosition(), player.getDuration());
        }
    }

    void tick(long now) {
        if (player.isPlaying() && now - savedAt > SAVE_MS) {
            savedAt = now;
            remember();
        }
    }

    List<Track> tracks(int type) {
        List<Track> out = new ArrayList<>();
        String what = type == C.TRACK_TYPE_AUDIO ? "Sound" : "Subtitles";
        for (Tracks.Group group : player.getCurrentTracks().getGroups()) {
            if (group.getType() != type) {
                continue;
            }
            for (int i = 0; i < group.length; i++) {
                if (group.isTrackSupported(i, true)) {
                    Format format = group.getTrackFormat(i);
                    out.add(new Track(TrackNames.of(format.language, format.label, format.channelCount, out.size() + 1, what),
                            group.isTrackSelected(i), group, i));
                }
            }
        }
        return out;
    }

    void choose(int type, Track track) {
        if (type == C.TRACK_TYPE_TEXT) {
            context.getSharedPreferences(Transfers.PREFS, Context.MODE_PRIVATE).edit().putBoolean(CAPTIONS_OFF, track == null).apply();
        }
        player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon().setTrackTypeDisabled(type, track == null)
                .clearOverridesOfType(type).build());
        if (track != null) {
            player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon()
                    .setOverrideForType(new TrackSelectionOverride(track.group.getMediaTrackGroup(), track.index)).build());
        }
    }

    @Override
    public void onEvents(Player from, Player.Events events) {
        if (closed) {
            return;
        }
        if (events.contains(Player.EVENT_PLAYBACK_STATE_CHANGED) && player.getPlaybackState() == Player.STATE_READY) {
            settled = true;
        }
        if (events.contains(Player.EVENT_IS_PLAYING_CHANGED) && !player.isPlaying()) {
            remember();
        }
        listener.onState();
    }

    @Override
    public void onTracksChanged(Tracks tracks) {
        if (closed || tracks.isEmpty()) {
            return;
        }
        if (tracks.containsType(C.TRACK_TYPE_VIDEO) && !tracks.isTypeSupported(C.TRACK_TYPE_VIDEO, true)) {
            player.pause();
            player.stop();
            listener.onTrouble(Trouble.FORMAT);
        } else if (tracks.containsType(C.TRACK_TYPE_AUDIO) && !tracks.isTypeSupported(C.TRACK_TYPE_AUDIO, true)) {
            listener.onNoSound();
        }
    }

    @Override
    public void onVideoSizeChanged(VideoSize size) {
        if (!closed && size.width > 0 && size.height > 0) {
            listener.onShape(size.width * size.pixelWidthHeightRatio / size.height);
        }
    }

    @Override
    public void onCues(CueGroup group) {
        if (!closed) {
            listener.onCues(group.cues);
        }
    }

    @Override
    public void onPlayerError(PlaybackException error) {
        if (!closed) {
            LimeLog.warning("Video: " + error.getErrorCodeName());
            listener.onTrouble(Trouble.of(error));
        }
    }

    void close() {
        if (closed) {
            return;
        }
        remember();
        closed = true;
        session.release();
        player.release();
        files.close();
        Transfers.get(context).lendToPlayer(-1);
    }
}
