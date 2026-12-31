package com.limelight.ui.files.video;

import android.app.Activity;
import android.app.PictureInPictureParams;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Rect;
import android.media.AudioManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.Rational;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.media3.common.C;
import androidx.media3.common.Player;
import androidx.media3.common.text.Cue;

import com.limelight.files.FileItem;
import com.limelight.files.PcLink;
import com.limelight.files.play.Players;
import com.limelight.files.play.Trouble;
import com.limelight.ui.files.Clock;
import com.limelight.ui.files.Edges;
import com.limelight.ui.files.Errands;
import com.limelight.ui.files.FileActions;
import com.limelight.ui.files.FileIntent;
import com.limelight.ui.files.Glyph;
import com.limelight.ui.files.Parts;
import com.limelight.ui.files.ProblemView;
import com.limelight.ui.files.Thumbs;
import com.limelight.ui.files.sheet.Sheet;
import com.limelight.ui.files.sheet.SheetAction;
import com.limelight.ui.keys.PanelStyle;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

public class VideoActivity extends Activity implements VideoControls.Actions, VideoGestures.Listener, VideoPlayback.Listener {
    private static final int HIDE_MS = 3500;
    private static final int TICK_MS = 250;
    private static final int FADE_MS = 160;
    private static final int RETRY_MS = 5000;
    private static final int PATIENT_MS = 6000;
    private static final int BUSY_MS = 400;
    private static final int LOW_SCREEN_DP = 480;
    private static final int LARGE_SCREEN_DP = 600;
    private static final float[] SPEEDS = {0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f};
    private static final String[] SPEED_WORDS = {"0.5x", "0.75x", "Normal", "1.25x", "1.5x", "1.75x", "2x"};

    private final Handler main = new Handler(Looper.getMainLooper());
    private PcLink pc;
    private Errands errands;
    private FileActions actions;
    private Thumbs thumbs;
    private VideoPlayback playback;
    private VideoGestures gestures;
    private AudioManager sound;

    private FrameLayout root;
    private VideoFrame frame;
    private CaptionView captions;
    private VideoControls controls;
    private ProblemView problem;
    private SlideHint hint;
    private SlideHint backHint;
    private SlideHint onHint;
    private LinearLayout continued;
    private TextView continuedWords;
    private boolean continuedIsNew;
    private TextView unlock;
    private TextView patience;
    private ProgressBar busy;
    private View problemBack;

    private int[] edges = new int[4];
    private boolean locked;
    private boolean small;
    private boolean turned;
    private boolean leaving;
    private boolean started;
    private boolean wasGoing;
    private boolean fast;
    private float speed = 1f;
    private float slideFrom;
    private int jumps;
    private long waitingSince;

    private final Runnable hide = () -> showControls(false);
    private final Runnable hideUnlock = () -> Parts.show(unlock, false);
    private final Runnable hideContinued = () -> Parts.show(continued, false);
    private final Runnable forgetJumps = () -> jumps = 0;
    private final Runnable retry = () -> {
        if (problem.getVisibility() == View.VISIBLE) {
            tryAgain();
        }
    };
    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            onTick();
            main.postDelayed(this, TICK_MS);
        }
    };

    public static void open(Activity from, Intent pcIntent, FileItem item, FileActions rights, boolean overStream) {
        Intent intent = new Intent(from, overStream ? VideoOverStreamActivity.class : VideoActivity.class);
        PcLink.copy(pcIntent, intent);
        from.startActivity(FileIntent.put(intent, item, rights).addFlags(overStream ? Intent.FLAG_ACTIVITY_NO_USER_ACTION : 0));
    }

    protected boolean isOverStream() {
        return false;
    }

    public Player getPlayer() {
        return playback.player();
    }

    public FileItem getItem() {
        return playback.item();
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        FileItem item = FileIntent.item(getIntent());
        if (item == null) {
            finish();
            return;
        }
        sound = (AudioManager) getSystemService(AUDIO_SERVICE);
        setVolumeControlStream(AudioManager.STREAM_MUSIC);
        build();
        begin(item);
    }

    private void begin(FileItem item) {
        pc = PcLink.read(getIntent());
        errands = new Errands(this, pc, 2);
        actions = new FileActions(this, pc, errands, isOverStream());
        FileIntent.rights(getIntent(), actions);
        thumbs = new Thumbs(() -> pc.files(this));
        playback = new VideoPlayback(this, pc, errands, this);
        playback.player().setVideoSurfaceView(frame.surface);
        playback.open(item);
    }

    private void end() {
        if (playback != null) {
            playback.close();
            errands.close();
            thumbs.close();
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        FileItem item = FileIntent.item(intent);
        if (item == null) {
            return;
        }
        setIntent(intent);
        end();
        problem.hide();
        setSpeed(1f);
        begin(item);
        showControls(true);
    }

    private void build() {
        root = new FrameLayout(this);
        root.setBackgroundColor(0xFF000000);
        frame = new VideoFrame(this);
        root.addView(frame, Parts.filled());
        captions = new CaptionView(this);
        root.addView(captions, Parts.filled());
        View touch = new View(this);
        touch.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        gestures = new VideoGestures(this, touch, this);
        touch.setOnTouchListener((view, event) -> onTouch(event));
        root.addView(touch, Parts.filled());
        controls = new VideoControls(this, this);
        root.addView(controls, Parts.filled());
        controls.canShrink(canShrink());
        controls.canTurn(canTurn());

        busy = new ProgressBar(this);
        busy.setVisibility(View.GONE);
        busy.setContentDescription("Loading");
        int ring = Parts.dp(root, 72);
        root.addView(busy, Parts.placed(ring, ring, Gravity.CENTER));
        patience = Parts.text(this, 14, PanelStyle.TEXT);
        patience.setText("Waiting for the PC");
        patience.setBackground(Parts.round(this, 0xCC161616, 18));
        patience.setPadding(Parts.dp(root, 16), Parts.dp(root, 9), Parts.dp(root, 16), Parts.dp(root, 9));
        patience.setVisibility(View.GONE);
        FrameLayout.LayoutParams below = Parts.placed(Parts.WRAP, Parts.WRAP, Gravity.CENTER);
        below.topMargin = Parts.dp(root, 116);
        root.addView(patience, below);

        hint = new SlideHint(this);
        FrameLayout.LayoutParams high = Parts.placed(Parts.WRAP, Parts.WRAP, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        high.topMargin = Parts.dp(root, 56);
        root.addView(hint, high);
        backHint = new SlideHint(this);
        onHint = new SlideHint(this);
        FrameLayout.LayoutParams left = Parts.placed(Parts.WRAP, Parts.WRAP, Gravity.CENTER_VERTICAL | Gravity.LEFT);
        left.leftMargin = Parts.dp(root, 40);
        root.addView(backHint, left);
        FrameLayout.LayoutParams right = Parts.placed(Parts.WRAP, Parts.WRAP, Gravity.CENTER_VERTICAL | Gravity.RIGHT);
        right.rightMargin = Parts.dp(root, 40);
        root.addView(onHint, right);

        buildContinued();
        unlock = Parts.button(this, "Tap to unlock", true, v -> lock(false));
        unlock.setBackground(Parts.press(this, PanelStyle.LIGHT, 24));
        unlock.setVisibility(View.GONE);
        FrameLayout.LayoutParams low = Parts.placed(Parts.WRAP, Parts.dp(root, 48), Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        low.bottomMargin = Parts.dp(root, 48);
        root.addView(unlock, low);

        problem = new ProblemView(this);
        problem.setBackgroundColor(0xE6000000);
        root.addView(problem, Parts.filled());
        FrameLayout.LayoutParams corner = Parts.placed(Parts.dp(root, 48), Parts.dp(root, 48), Gravity.TOP | Gravity.LEFT);
        problemBack = Parts.icon(this, Glyph.BACK, "Close video", v -> finish());
        problemBack.setVisibility(View.GONE);
        root.addView(problemBack, corner);
        setContentView(root);
        controls.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> makeRoom());
        Edges.follow(getWindow(), root, true, (l, t, r, b) -> {
            edges = new int[]{l, t, r, b};
            controls.edges(l, t, r, b);
            placeContinued();
            corner.setMargins(l + Parts.dp(root, 4), t + Parts.dp(root, 4), 0, 0);
            problemBack.requestLayout();
        });
    }

    private void buildContinued() {
        continued = Parts.row(this);
        continued.setBackground(Parts.round(this, 0xE6161616, 24));
        continued.setPadding(Parts.dp(root, 18), 0, Parts.dp(root, 6), 0);
        continuedWords = Parts.text(this, 14, PanelStyle.TEXT);
        continued.addView(continuedWords);
        TextView over = Parts.button(this, "Start over", false, v -> {
            playback.seek(0);
            Parts.show(continued, false);
        });
        over.setBackground(Parts.press(this, 0xFF333333, 18));
        over.setMinHeight(Parts.dp(root, 36));
        continued.addView(over, Parts.spaced(this, Parts.WRAP, Parts.dp(root, 36), 14, 0));
        continued.setVisibility(View.GONE);
        root.addView(continued, Parts.placed(Parts.WRAP, Parts.dp(root, 46), Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL));
    }

    private void makeRoom() {
        captions.setRoomBelow(isShown() ? controls.roomBelow() : 0);
    }

    private void placeContinued() {
        boolean low = getResources().getConfiguration().screenHeightDp < LOW_SCREEN_DP;
        FrameLayout.LayoutParams place = (FrameLayout.LayoutParams) continued.getLayoutParams();
        place.gravity = (low ? Gravity.TOP : Gravity.BOTTOM) | Gravity.CENTER_HORIZONTAL;
        place.topMargin = low ? edges[1] + Parts.dp(root, 64) : 0;
        place.bottomMargin = low ? 0 : edges[3] + Parts.dp(root, 140);
        continued.setLayoutParams(place);
    }

    private void tip(String glyph, String words, boolean stays) {
        Parts.show(continued, false);
        hint.show(glyph, words, stays);
    }

    private boolean onTouch(MotionEvent event) {
        if (small) {
            return false;
        }
        if (locked) {
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                offerUnlock();
            }
            return true;
        }
        return gestures.onTouch(event);
    }

    private boolean isShown() {
        return controls.getVisibility() == View.VISIBLE;
    }

    private void showControls(boolean on) {
        main.removeCallbacks(hide);
        boolean wanted = on && !locked && !small && problem.getVisibility() != View.VISIBLE;
        if (wanted) {
            controls.animate().cancel();
            controls.setAlpha(controls.getVisibility() == View.VISIBLE ? controls.getAlpha() : 0f);
            controls.setVisibility(View.VISIBLE);
            controls.animate().alpha(1f).setDuration(FADE_MS).withEndAction(null);
            onTick();
            hideLater();
        } else if (isShown()) {
            controls.animate().alpha(0f).setDuration(FADE_MS).withEndAction(() -> {
                controls.setVisibility(View.GONE);
                makeRoom();
            });
        }
        captions.setRoomBelow(wanted ? controls.roomBelow() : 0);
        Edges.setBars(getWindow(), wanted);
    }

    private void hideLater() {
        main.removeCallbacks(hide);
        AccessibilityManager helper = (AccessibilityManager) getSystemService(ACCESSIBILITY_SERVICE);
        if (playback != null && playback.isGoing() && !helper.isTouchExplorationEnabled()) {
            main.postDelayed(hide, HIDE_MS);
        }
    }

    private void onTick() {
        if (playback == null) {
            return;
        }
        Player player = playback.player();
        long now = SystemClock.elapsedRealtime();
        playback.tick(now);
        if (isShown()) {
            controls.time(player.getCurrentPosition(), player.getBufferedPosition(), Math.max(0, player.getDuration()));
        }
        if (!playback.isWaiting()) {
            waitingSince = 0;
            if (continuedIsNew) {
                continuedIsNew = false;
                main.postDelayed(hideContinued, PATIENT_MS);
            }
        } else if (waitingSince == 0) {
            waitingSince = now;
        }
        long waited = waitingSince == 0 || problem.getVisibility() == View.VISIBLE ? 0 : now - waitingSince;
        Parts.show(busy, waited > BUSY_MS);
        Parts.show(patience, waited > PATIENT_MS && !small);
    }

    @Override
    public void onItem() {
        controls.name(playback.item().name, playback.place());
        controls.neighbours(playback.hasPrevious(), playback.hasNext(), playback.hasMany());
        problem.hide();
        Parts.show(problemBack, false);
        Parts.show(continued, false);
        captions.show(Collections.emptyList());
        main.removeCallbacks(retry);
        setTitle(playback.item().name);
    }

    @Override
    public void onState() {
        boolean going = playback.isGoing();
        controls.state(going, playback.isOver());
        if (going) {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        } else {
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }
        if (going != wasGoing) {
            wasGoing = going;
            updateSmall();
            if (going) {
                hideLater();
            } else if (!small) {
                showControls(true);
            }
        }
        if (playback.isWaiting() && !isShown() && !locked && !small && playback.player().getCurrentPosition() == 0) {
            showControls(true);
        }
        if (playback.isOver() && playback.next() != null && !small) {
            FileItem next = playback.next();
            say(Glyph.NEXT, "Next video", next.name, Arrays.asList(
                    new SheetAction(null, "Play next", () -> playback.open(next)),
                    new SheetAction(null, "Watch again", () -> {
                        onItem();
                        playback.toggle();
                    })));
        }
        onTick();
    }

    @Override
    public void onCues(List<Cue> cues) {
        captions.show(cues);
    }

    @Override
    public void onShape(float ratio) {
        frame.setRatio(ratio);
        controls.filled(frame.isFilled(), true);
        updateSmall();
        if (!turned && canTurn()) {
            setRequestedOrientation(ratio > 1.1f ? ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                    : ratio < 0.9f ? ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT : ActivityInfo.SCREEN_ORIENTATION_USER);
        }
    }

    @Override
    public void onContinued(long at) {
        continuedWords.setText("Continues at " + Clock.text(at));
        Parts.show(continued, !small);
        main.removeCallbacks(hideContinued);
        continuedIsNew = true;
    }

    @Override
    public void onNoSound() {
        actions.toast("Your phone can't play this video's sound");
    }

    private void say(String glyph, String title, String text, List<SheetAction> ways) {
        showControls(false);
        locked = false;
        Parts.show(unlock, false);
        problem.show(glyph, title, text, ways);
        Parts.show(problemBack, true);
        problemBack.bringToFront();
    }

    @Override
    public void onTrouble(Trouble trouble) {
        if (trouble == Trouble.FORMAT) {
            say(Glyph.VIDEOS, "Your phone can't play this kind of video", "Another way to watch it:", actions.waysOut(playback.item()));
        } else if (trouble.isNetwork()) {
            say(Glyph.WARNING, trouble.title("this video"), "It goes on by itself as soon as the PC answers.",
                    Collections.singletonList(new SheetAction(null, "Try now", this::tryAgain)));
            main.removeCallbacks(retry);
            main.postDelayed(retry, RETRY_MS);
        } else {
            say(Glyph.WARNING, trouble.title("this video"), trouble.words("this video"),
                    Collections.singletonList(new SheetAction(null, "Try again", this::tryAgain)));
        }
    }

    private void tryAgain() {
        onItem();
        playback.again();
    }

    @Override
    public void back() {
        finish();
    }

    @Override
    public void more() {
        FileItem item = playback.item();
        List<SheetAction> extra = new ArrayList<>();
        extra.add(new SheetAction(Glyph.HELP, "Tips", this::showTips));
        actions.setBarsHidden(false);
        actions.viewerMenu(item, thumbs, extra);
    }

    private void showTips() {
        sheet().title("Good to know")
                .row(Glyph.ON_TEN, "Double tap left or right", "Jumps 10 seconds", false, this::touched)
                .row(Glyph.SPEED, "Hold a finger down", "Plays at double speed", false, this::touched)
                .row(Glyph.VOLUME, "Swipe up or down on the right", "Changes the volume", false, this::touched)
                .row(Glyph.BRIGHT, "Swipe up or down on the left", "Changes the brightness", false, this::touched)
                .row(Glyph.SPREAD, "Pinch with two fingers", "Fills the screen or shows everything", false, this::touched).show();
    }

    private Sheet sheet() {
        return new Sheet(this);
    }

    @Override
    public void toggle() {
        playback.toggle();
        hideLater();
    }

    @Override
    public void previous() {
        playback.step(-1);
        touched();
    }

    @Override
    public void next() {
        playback.step(1);
        touched();
    }

    @Override
    public void jump(boolean forward) {
        onJump(forward);
        touched();
    }

    @Override
    public void seek(long to) {
        if (playback.canSeek()) {
            playback.seek(to);
        } else {
            actions.toast("This video can't jump. Download it to do that");
        }
        touched();
    }

    @Override
    public void lock() {
        lock(true);
    }

    private void lock(boolean on) {
        locked = on;
        if (on) {
            showControls(false);
            offerUnlock();
        } else {
            Parts.show(unlock, false);
            showControls(true);
        }
    }

    private void offerUnlock() {
        Parts.show(unlock, true);
        main.removeCallbacks(hideUnlock);
        main.postDelayed(hideUnlock, HIDE_MS);
    }

    @Override
    public void speed() {
        int chosen = 2;
        for (int i = 0; i < SPEEDS.length; i++) {
            chosen = SPEEDS[i] == speed ? i : chosen;
        }
        sheet().title("Speed").choices(SPEED_WORDS, chosen, index -> setSpeed(SPEEDS[index])).show();
    }

    private void setSpeed(float value) {
        speed = value;
        playback.player().setPlaybackSpeed(value);
        controls.speed(value == 1f ? "Speed" : words(value));
    }

    private static String words(float value) {
        return (value == (int) value ? Integer.toString((int) value) : String.format(Locale.US, value * 10 % 1 == 0 ? "%.1f" : "%.2f", value)) + "x";
    }

    @Override
    public void tracks() {
        List<VideoPlayback.Track> sounds = playback.tracks(C.TRACK_TYPE_AUDIO);
        List<VideoPlayback.Track> texts = playback.tracks(C.TRACK_TYPE_TEXT);
        Sheet sheet = sheet().title(sounds.size() > 1 ? "Subtitles and sound" : "Subtitles");
        if (texts.isEmpty()) {
            sheet.text("This video has none. Put a subtitle file with the same name next to the video on the PC, "
                    + "like Holiday.srt for Holiday.mp4, and it shows up here.");
        } else {
            boolean any = false;
            for (VideoPlayback.Track track : texts) {
                any |= track.chosen;
            }
            sheet.row(null, "Off", null, !any, () -> playback.choose(C.TRACK_TYPE_TEXT, null));
            for (VideoPlayback.Track track : texts) {
                sheet.row(null, track.name, null, track.chosen, () -> playback.choose(C.TRACK_TYPE_TEXT, track));
            }
        }
        if (sounds.size() > 1) {
            sheet.heading("Sound");
            for (VideoPlayback.Track track : sounds) {
                sheet.row(null, track.name, null, track.chosen, () -> playback.choose(C.TRACK_TYPE_AUDIO, track));
            }
        }
        sheet.show();
    }

    @Override
    public void fill() {
        onSpread(!frame.isFilled());
        touched();
    }

    private boolean canTurn() {
        return !isOverStream() && getResources().getConfiguration().smallestScreenWidthDp < LARGE_SCREEN_DP
                && getPackageManager().hasSystemFeature(PackageManager.FEATURE_TOUCHSCREEN);
    }

    @Override
    public void turn() {
        turned = true;
        boolean wide = getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
        setRequestedOrientation(wide ? ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT : ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
        touched();
    }

    @Override
    public void touched() {
        hideLater();
    }

    @Override
    public void onTap() {
        showControls(!isShown());
    }

    @Override
    public void onMiddleTwice() {
        toggle();
    }

    @Override
    public void onJump(boolean forward) {
        if (!playback.canSeek()) {
            actions.toast("This video can't jump. Download it to do that");
            return;
        }
        jumps = jumps > 0 == forward && jumps != 0 ? jumps + (forward ? 1 : -1) : forward ? 1 : -1;
        main.removeCallbacks(forgetJumps);
        main.postDelayed(forgetJumps, 900);
        playback.seek(playback.player().getCurrentPosition() + (forward ? Players.JUMP_MS : -Players.JUMP_MS));
        (forward ? onHint : backHint).show(forward ? Glyph.ON_TEN : Glyph.BACK_TEN,
                Math.abs(jumps) * Players.JUMP_MS / 1000 + " seconds", false);
        onTick();
    }

    @Override
    public void onHold(boolean on) {
        if (on == fast || on && !playback.isGoing()) {
            return;
        }
        fast = on;
        playback.player().setPlaybackSpeed(on ? 2f : speed);
        if (on) {
            showControls(false);
            tip(Glyph.SPEED, "2x speed", true);
        } else {
            hint.end();
        }
    }

    private float brightness() {
        float now = getWindow().getAttributes().screenBrightness;
        if (now >= 0) {
            return now;
        }
        return Settings.System.getInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, 128) / 255f;
    }

    @Override
    public void onSlide(boolean right, float part, boolean begins) {
        int most = sound.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
        if (begins) {
            slideFrom = right ? (float) sound.getStreamVolume(AudioManager.STREAM_MUSIC) / most : brightness();
        }
        float wanted = Math.max(0, Math.min(1, slideFrom + part));
        if (right) {
            int level = Math.round(wanted * most);
            if (level != sound.getStreamVolume(AudioManager.STREAM_MUSIC)) {
                sound.setStreamVolume(AudioManager.STREAM_MUSIC, level, 0);
            }
            tip(Glyph.VOLUME, Math.round(wanted * 100) + "%", true);
        } else {
            WindowManager.LayoutParams look = getWindow().getAttributes();
            look.screenBrightness = Math.max(0.01f, wanted);
            getWindow().setAttributes(look);
            tip(Glyph.BRIGHT, Math.round(wanted * 100) + "%", true);
        }
    }

    @Override
    public void onSlideEnd() {
        hint.end();
    }

    @Override
    public void onSpread(boolean wide) {
        if (wide != frame.isFilled()) {
            frame.setFilled(wide);
            controls.filled(wide, true);
            tip(wide ? Glyph.SPREAD : Glyph.SHRINK, wide ? "Fills the screen" : "Whole picture", false);
        }
    }

    private boolean canShrink() {
        return !isOverStream() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                && getPackageManager().hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE);
    }

    private PictureInPictureParams smallParams() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            throw new IllegalStateException();
        }
        float ratio = frame.getRatio() <= 0 ? 16f / 9 : Math.max(0.42f, Math.min(2.38f, frame.getRatio()));
        PictureInPictureParams.Builder params = new PictureInPictureParams.Builder().setAspectRatio(new Rational((int) (ratio * 1000), 1000));
        Rect place = new Rect();
        if (frame.surface.getGlobalVisibleRect(place)) {
            params.setSourceRectHint(place);
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            params.setAutoEnterEnabled(playback.isGoing() && !leaving);
        }
        return params.build();
    }

    private void updateSmall() {
        if (canShrink() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            setPictureInPictureParams(smallParams());
        }
    }

    @Override
    public void window() {
        if (canShrink() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            showControls(false);
            enterPictureInPictureMode(smallParams());
        }
    }

    @Override
    protected void onUserLeaveHint() {
        super.onUserLeaveHint();
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S && playback.isGoing() && !leaving) {
            window();
        }
    }

    @Override
    public void onPictureInPictureModeChanged(boolean on, Configuration configuration) {
        super.onPictureInPictureModeChanged(on, configuration);
        small = on;
        if (!on && !started) {
            finish();
            return;
        }
        Parts.show(continued, false);
        if (on) {
            Parts.show(unlock, false);
            controls.setVisibility(View.GONE);
            hint.setVisibility(View.GONE);
        } else if (playback.isGoing()) {
            showControls(false);
        } else {
            showControls(true);
        }
    }

    @Override
    public void startActivity(Intent intent, Bundle options) {
        leaving = true;
        playback.player().pause();
        updateSmall();
        super.startActivity(intent, options);
    }

    @Override
    protected void onStart() {
        super.onStart();
        leaving = false;
        started = true;
        if (playback != null) {
            showControls(true);
            main.post(tick);
        }
    }

    @Override
    protected void onPause() {
        if (isFinishing()) {
            rest();
        }
        super.onPause();
    }

    @Override
    protected void onStop() {
        main.removeCallbacks(tick);
        main.removeCallbacks(retry);
        rest();
        started = false;
        super.onStop();
    }

    private void rest() {
        if (playback != null) {
            playback.player().pause();
            playback.remember();
        }
    }

    @Override
    protected void onDestroy() {
        main.removeCallbacksAndMessages(null);
        end();
        super.onDestroy();
    }

    @Override
    public void onConfigurationChanged(Configuration configuration) {
        super.onConfigurationChanged(configuration);
        root.post(() -> {
            controls.edges(edges[0], edges[1], edges[2], edges[3]);
            placeContinued();
            makeRoom();
        });
    }

    @Override
    public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {
        actions.onPermission(results);
    }

    @Override
    public void onBackPressed() {
        if (locked) {
            offerUnlock();
        } else {
            finish();
        }
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (playback == null || locked || event.getAction() != KeyEvent.ACTION_DOWN || problem.getVisibility() == View.VISIBLE) {
            return super.dispatchKeyEvent(event);
        }
        switch (event.getKeyCode()) {
            case KeyEvent.KEYCODE_SPACE:
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:
                toggle();
                return true;
            case KeyEvent.KEYCODE_MEDIA_PLAY:
                playback.player().play();
                return true;
            case KeyEvent.KEYCODE_MEDIA_PAUSE:
                playback.player().pause();
                return true;
            case KeyEvent.KEYCODE_MEDIA_NEXT:
                next();
                return true;
            case KeyEvent.KEYCODE_MEDIA_PREVIOUS:
                playback.previous();
                return true;
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                if (!isShown()) {
                    onJump(event.getKeyCode() == KeyEvent.KEYCODE_DPAD_RIGHT);
                    return true;
                }
                break;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_DPAD_UP:
            case KeyEvent.KEYCODE_DPAD_DOWN:
                if (!isShown()) {
                    showControls(true);
                    controls.focusPlay();
                    return true;
                }
                break;
            default:
                break;
        }
        hideLater();
        return super.dispatchKeyEvent(event);
    }
}
