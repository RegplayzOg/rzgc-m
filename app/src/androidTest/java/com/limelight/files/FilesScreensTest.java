package com.limelight.files;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.Manifest;
import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Rect;
import android.net.Uri;
import android.os.Build;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;

import androidx.media3.common.C;
import androidx.media3.common.Player;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry;
import androidx.test.runner.lifecycle.Stage;
import androidx.test.uiautomator.By;
import androidx.test.uiautomator.BySelector;
import androidx.test.uiautomator.Configurator;
import androidx.test.uiautomator.Direction;
import androidx.test.uiautomator.StaleObjectException;
import androidx.test.uiautomator.UiDevice;
import androidx.test.uiautomator.UiObject2;
import androidx.test.uiautomator.Until;

import com.limelight.files.play.Music;
import com.limelight.ui.files.FilesActivity;
import com.limelight.ui.files.FilesOverStreamActivity;
import com.limelight.ui.files.pdf.PdfViewer;
import com.limelight.ui.files.picture.PictureViewer;
import com.limelight.ui.files.text.TextViewer;
import com.limelight.ui.files.video.VideoActivity;
import com.limelight.ui.files.video.VideoOverStreamActivity;

import org.junit.After;
import org.junit.Before;
import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.MethodSorters;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.util.Collection;
import java.util.List;
import java.util.Random;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Pattern;

@RunWith(AndroidJUnit4.class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class FilesScreensTest {
    private static final long WAIT = 20_000;

    private final Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation();
    private final Context app = instrumentation.getTargetContext();
    private final UiDevice device = UiDevice.getInstance(instrumentation);
    private FakePc pc;

    @Before
    public void start() throws Exception {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            instrumentation.getUiAutomation().grantRuntimePermission(app.getPackageName(), Manifest.permission.POST_NOTIFICATIONS);
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            device.executeShellCommand("pm grant " + app.getPackageName() + " " + Manifest.permission.WRITE_EXTERNAL_STORAGE);
        }
        Configurator.getInstance().setWaitForIdleTimeout(0).setWaitForSelectorTimeout(0);
        turn(false);
        app.getSharedPreferences("FilesMemory", Context.MODE_PRIVATE).edit().clear().commit();
        app.getSharedPreferences(Transfers.PREFS, Context.MODE_PRIVATE).edit().clear().commit();
        pc = new FakePc(instrumentation.getContext(), app);
        PcLink.read(pc.intent(new Intent())).files(app);
    }

    @After
    public void stop() throws Exception {
        main(() -> {
            Music.close();
            for (Stage stage : Stage.values()) {
                if (stage != Stage.DESTROYED) {
                    for (Activity activity : ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(stage)) {
                        activity.finish();
                    }
                }
            }
            return null;
        });
        long end = SystemClock.elapsedRealtime() + WAIT;
        while (main(this::isAnythingOpen) && SystemClock.elapsedRealtime() < end) {
            SystemClock.sleep(100);
        }
        pc.close();
    }

    private boolean isAnythingOpen() {
        for (Stage stage : Stage.values()) {
            if (stage != Stage.DESTROYED && !ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(stage).isEmpty()) {
                return true;
            }
        }
        return false;
    }

    private void turn(boolean wide) throws Exception {
        for (int i = 0; i < 6 && isWide() != wide; i++) {
            if (wide) {
                device.setOrientationLeft();
            } else {
                device.setOrientationNatural();
            }
            SystemClock.sleep(1500);
        }
        assertEquals(wide, isWide());
    }

    private <T> T main(Callable<T> work) throws Exception {
        AtomicReference<T> out = new AtomicReference<>();
        AtomicReference<Exception> failed = new AtomicReference<>();
        instrumentation.runOnMainSync(() -> {
            try {
                out.set(work.call());
            } catch (Exception e) {
                failed.set(e);
            }
        });
        if (failed.get() != null) {
            throw failed.get();
        }
        return out.get();
    }

    private void until(String what, Callable<Boolean> check) throws Exception {
        until(what, WAIT, check);
    }

    private void until(String what, long patience, Callable<Boolean> check) throws Exception {
        long end = SystemClock.elapsedRealtime() + patience;
        while (!main(check)) {
            if (SystemClock.elapsedRealtime() > end) {
                shot("failed-" + what.replace(' ', '-'));
                throw new AssertionError("Waited too long for: " + what);
            }
            SystemClock.sleep(100);
        }
    }

    private void shot(String name) throws IOException {
        SystemClock.sleep(450);
        File folder = new File(app.getFilesDir(), "shots");
        assertTrue(folder.isDirectory() || folder.mkdirs());
        device.takeScreenshot(new File(folder, "api" + Build.VERSION.SDK_INT + "-" + name + ".png"), 1f, 90);
    }

    private void closeFrozenApps() {
        UiObject2 close = device.findObject(By.text("Close app"));
        if (close != null) {
            close.click();
            SystemClock.sleep(500);
        }
    }

    private UiObject2 find(BySelector what) throws IOException {
        UiObject2 found = null;
        long end = SystemClock.elapsedRealtime() + WAIT;
        while (found == null && SystemClock.elapsedRealtime() < end) {
            found = device.wait(Until.findObject(what), 3000);
            if (found == null) {
                closeFrozenApps();
            }
        }
        if (found == null) {
            shot("missing-" + what.toString().replaceAll("[^A-Za-z0-9]+", "-"));
        }
        assertNotNull(what.toString(), found);
        return found;
    }

    private UiObject2 described(String start) throws IOException {
        return find(By.desc(Pattern.compile(Pattern.quote(start) + ".*", Pattern.DOTALL)));
    }

    private void press(BySelector what) throws IOException {
        for (int i = 0; ; i++) {
            try {
                find(what).click();
                return;
            } catch (StaleObjectException e) {
                if (i == 5) {
                    throw e;
                }
                SystemClock.sleep(200);
            }
        }
    }

    private void tap(String description) throws IOException {
        press(By.desc(Pattern.compile(Pattern.quote(description) + ".*", Pattern.DOTALL)));
    }

    private void tapText(String text) throws IOException {
        press(By.text(text));
    }

    private void open() {
        app.startActivity(pc.intent(new Intent(app, FilesActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK)));
    }

    private void sheet(String text, String name) throws IOException {
        find(By.text(text));
        SystemClock.sleep(700);
        shot(name);
    }

    private void closeSheet() {
        device.pressBack();
        device.wait(Until.gone(By.text("Rename")), WAIT);
        device.wait(Until.gone(By.text("Tips")), WAIT);
        SystemClock.sleep(400);
    }

    private void openFolder(String name) throws IOException {
        open();
        enter(name);
    }

    private void enter(String name) throws IOException {
        for (int i = 0; i < 4; i++) {
            find(By.text("Drives"));
            tapText(name);
            if (device.wait(Until.gone(By.text("Drives")), 5000)) {
                return;
            }
        }
    }

    private Activity top() {
        Collection<Activity> resumed = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED);
        return resumed.isEmpty() ? null : resumed.iterator().next();
    }

    private static <T extends View> T inside(View root, Class<T> kind) {
        if (kind.isInstance(root)) {
            return kind.cast(root);
        }
        if (root instanceof ViewGroup) {
            for (int i = 0; i < ((ViewGroup) root).getChildCount(); i++) {
                T found = inside(((ViewGroup) root).getChildAt(i), kind);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    private <T extends View> T viewer(Class<T> kind) throws Exception {
        until(kind.getSimpleName(), () -> top() != null && inside(top().getWindow().getDecorView(), kind) != null);
        return main(() -> inside(top().getWindow().getDecorView(), kind));
    }

    private VideoActivity video() throws Exception {
        until("the video screen", () -> top() instanceof VideoActivity);
        return main(() -> (VideoActivity) top());
    }

    private void plays(Player player, long from) throws Exception {
        until("playing", () -> player.isPlaying() && player.getCurrentPosition() > from);
    }

    private long position(Player player) throws Exception {
        return main(player::getCurrentPosition);
    }

    private boolean isWide() {
        return device.getDisplayWidth() > device.getDisplayHeight();
    }

    @Test
    public void a1_firstPageAndFolders() throws Exception {
        open();
        find(By.text("Videos"));
        shot("home");
        tapText("Pictures");
        described("Picture 01");
        SystemClock.sleep(1500);
        shot("pictures");
        device.pressBack();
        tapText("Videos");
        described("Beach walk.mp4");
        SystemClock.sleep(1200);
        shot("videos");
        tap("Show as list");
        described("More for Beach walk.mp4");
        shot("videos-list");
        tap("Show as grid");
        device.pressBack();
        tapText("Desktop");
        tapText("Music  2");
        described("Morning light.mp3");
        shot("chips");
        assertNull(device.findObject(By.descStartsWith("Budget.xlsx")));
        tapText("All");
        described("Budget.xlsx");
    }

    @Test
    public void a2_sheets() throws Exception {
        openFolder("Desktop");
        tap("Budget.xlsx");
        SystemClock.sleep(900);
        sheet("Rename", "sheet-office");
        closeSheet();
        device.findObject(By.clazz("android.widget.GridView")).scroll(Direction.DOWN, 1f);
        tap("Setup.exe");
        sheet("Rename", "sheet-program");
        tapText("Open on the PC");
        until("the PC", () -> pc.openedOnPc != null);
        assertEquals(FakePc.ROOT + "\\Mixed\\Setup.exe", pc.openedOnPc);
        device.wait(Until.gone(By.text("Rename")), WAIT);
        SystemClock.sleep(400);
        device.findObject(By.clazz("android.widget.GridView")).scroll(Direction.UP, 1f);
        tap("More for Beach walk.mp4");
        sheet("Rename", "sheet-video");
        closeSheet();
        press(By.desc("More"));
        sheet("Pin to start", "sheet-page");
        tap("Sort by");
        sheet("Largest first", "sheet-sort");
        tapText("Largest first");
        device.wait(Until.gone(By.text("Largest first")), WAIT);
        SystemClock.sleep(400);
        tap("Add files or a folder");
        sheet("New folder", "sheet-add");
        tapText("New folder");
        sheet("Create", "sheet-name");
        tapText("Create");
        sheet("Type a name first.", "sheet-name-wrong");
    }

    @Test
    public void a3_noPermissionSaysWhatToDo() throws Exception {
        pc.noPermission = true;
        open();
        find(By.text("Allow files for this phone"));
        shot("no-permission");
        pc.noPermission = false;
        tapText("Try again");
        find(By.text("Videos"));
    }

    @Test
    public void a4_refreshByPulling() throws Exception {
        openFolder("Desktop");
        described("Budget.xlsx");
        int before = pc.requests.get();
        int middle = device.getDisplayWidth() / 2;
        device.swipe(middle, device.getDisplayHeight() / 3, middle, device.getDisplayHeight() * 5 / 6, 30);
        until("a refresh", () -> pc.requests.get() > before);
        described("Budget.xlsx");
    }

    @Test
    public void b1_videoPlaysSeeksAndTurns() throws Exception {
        openFolder("Videos");
        tap("Beach walk.mp4");
        VideoActivity screen = video();
        Player player = screen.getPlayer();
        plays(player, 500);
        shot("video-start");
        if (!isWide()) {
            until("a wide screen", this::isWide);
        }
        long before = position(player);
        plays(player, before + 1500);
        main(() -> {
            player.seekTo(30_000);
            return null;
        });
        plays(player, 30_500);
        SystemClock.sleep(4500);
        assertNull(device.findObject(By.desc("Lock")));
        shot("video-hidden-controls");
        showControls();
        shot("video-controls-wide");
        tapControl(screen, "Turn", null);
        until("an upright screen", () -> !isWide());
        SystemClock.sleep(1200);
        showControls();
        shot("video-controls-tall");
        assertTrue(position(player) > 30_000);
        tapControl(screen, "Speed", "Normal");
        sheet("Normal", "video-speed");
        tapText("1.5x");
        until("the speed", () -> player.getPlaybackParameters().speed == 1.5f);
        tapControl(screen, "Subtitles", "Off");
        sheet("Off", "video-subtitles");
        tapText("Off");
        main(() -> {
            player.seekTo(40_000);
            return null;
        });
        until("no subtitles", () -> player.getTrackSelectionParameters().disabledTrackTypes.contains(C.TRACK_TYPE_TEXT));
        tapControl(screen, "Lock", null);
        SystemClock.sleep(600);
        shot("video-locked");
        device.pressBack();
        assertFalse(main(screen::isFinishing));
        tapText("Tap to unlock");
        SystemClock.sleep(600);
        tapControl(screen, "More", "Tips");
        sheet("Tips", "video-more");
        closeSheet();
        long stopped = position(player);
        SystemClock.sleep(600);
        device.pressBack();
        until("the files", () -> top() instanceof FilesActivity);
        PcMemory.Spot spot = PcMemory.of(app, PcLink.read(pc.intent(new Intent()))).spot(FakePc.ROOT + "\\Videos\\Beach walk.mp4");
        assertNotNull(spot);
        assertTrue(spot.position >= stopped - 1500);
        SystemClock.sleep(500);
        shot("videos-with-progress");
        tap("Beach walk.mp4");
        VideoActivity again = video();
        find(By.text("Start over"));
        shot("video-continues");
        assertTrue(position(again.getPlayer()) >= spot.position - 500);
        device.pressBack();
        until("the files again", () -> top() instanceof FilesActivity);
        tap("Beach walk.mp4");
        until("the video again", () -> top() instanceof VideoActivity && top() != again);
        until("a wide screen", this::isWide);
        SystemClock.sleep(800);
        press(By.text("Start over"));
        Player last = video().getPlayer();
        until("the start", () -> last.getCurrentPosition() < 10_000);
    }

    private static View named(View root, String description) {
        if (root.getVisibility() != View.VISIBLE) {
            return null;
        }
        CharSequence words = root.getContentDescription();
        if (words != null && words.toString().equals(description)) {
            return root;
        }
        if (root instanceof ViewGroup) {
            for (int i = 0; i < ((ViewGroup) root).getChildCount(); i++) {
                View found = named(((ViewGroup) root).getChildAt(i), description);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    private Rect spot(String description) throws Exception {
        return main(() -> {
            View found = top() == null ? null : named(top().getWindow().getDecorView(), description);
            if (found == null) {
                return null;
            }
            int[] at = new int[2];
            found.getLocationOnScreen(at);
            return new Rect(at[0], at[1], at[0] + found.getWidth(), at[1] + found.getHeight());
        });
    }

    private void tapControl(VideoActivity screen, String description, String sheet) throws Exception {
        for (int i = 0; i < 6; i++) {
            showControls();
            main(() -> {
                screen.touched();
                return null;
            });
            Rect place = spot(description);
            if (place != null) {
                device.click(place.centerX(), place.centerY());
                if (sheet == null || device.wait(Until.hasObject(By.text(sheet)), 6000)) {
                    return;
                }
            }
        }
        shot("failed-control");
        throw new AssertionError("Could not press " + description);
    }

    private void showControls() throws Exception {
        for (int i = 0; i < 6; i++) {
            SystemClock.sleep(400);
            if (spot("Lock") != null) {
                return;
            }
            device.click(device.getDisplayWidth() / 2, device.getDisplayHeight() / 4);
            long end = SystemClock.elapsedRealtime() + 3000;
            while (spot("Lock") == null && SystemClock.elapsedRealtime() < end) {
                SystemClock.sleep(50);
            }
        }
        shot("failed-controls");
        throw new AssertionError("The controls did not come");
    }

    @Test
    public void b2_doubleTapHoldAndSwipes() throws Exception {
        openFolder("Videos");
        tap("Beach walk.mp4");
        Player player = video().getPlayer();
        plays(player, 1000);
        until("a wide screen", this::isWide);
        SystemClock.sleep(4500);
        long before = position(player);
        int right = device.getDisplayWidth() * 5 / 6;
        int middle = device.getDisplayHeight() / 2;
        instrumentation.sendPointerSync(touch(MotionEvent.ACTION_DOWN, right, middle));
        instrumentation.sendPointerSync(touch(MotionEvent.ACTION_UP, right, middle));
        SystemClock.sleep(60);
        instrumentation.sendPointerSync(touch(MotionEvent.ACTION_DOWN, right, middle));
        instrumentation.sendPointerSync(touch(MotionEvent.ACTION_UP, right, middle));
        until("the jump", () -> player.getCurrentPosition() > before + 9_500);
        shot("video-jump");
        SystemClock.sleep(1500);
        touchAt = SystemClock.uptimeMillis();
        instrumentation.sendPointerSync(touch(MotionEvent.ACTION_DOWN, right, middle));
        SystemClock.sleep(1000);
        assertEquals(2f, main(() -> player.getPlaybackParameters().speed), 0f);
        shot("video-hold");
        instrumentation.sendPointerSync(touch(MotionEvent.ACTION_UP, right, middle));
        until("normal speed", () -> player.getPlaybackParameters().speed == 1f);
        for (int x : new int[]{right, device.getDisplayWidth() / 6}) {
            instrumentation.sendPointerSync(touch(MotionEvent.ACTION_DOWN, x, middle * 3 / 2));
            for (int i = 1; i <= 10; i++) {
                instrumentation.sendPointerSync(touch(MotionEvent.ACTION_MOVE, x, middle * 3 / 2 - i * middle / 14));
                SystemClock.sleep(16);
            }
            shot(x == right ? "video-volume" : "video-brightness");
            instrumentation.sendPointerSync(touch(MotionEvent.ACTION_UP, x, middle));
            SystemClock.sleep(900);
        }
        assertTrue(main(() -> top().getWindow().getAttributes().screenBrightness) > 0);
    }

    private long touchAt;

    private MotionEvent touch(int action, float x, float y) {
        if (action == MotionEvent.ACTION_DOWN) {
            touchAt = SystemClock.uptimeMillis();
        }
        return MotionEvent.obtain(touchAt, SystemClock.uptimeMillis(), action, x, y, 0);
    }

    @Test
    public void b3_goesOnAfterTheNetworkDrops() throws Exception {
        openFolder("Videos");
        tap("Beach walk.mp4");
        Player player = video().getPlayer();
        plays(player, 1000);
        pc.offline = true;
        main(() -> {
            player.seekTo(90_000);
            return null;
        });
        SystemClock.sleep(8000);
        shot("video-waits");
        assertNull(main(player::getPlayerError));
        pc.offline = false;
        plays(player, 90_800);
    }

    @Test
    public void b4_tracksAndNeighbours() throws Exception {
        openFolder("Videos");
        tap("City at night.mkv");
        VideoActivity screen = video();
        Player player = screen.getPlayer();
        plays(player, 1500);
        tapControl(screen, "Subtitles", "German");
        sheet("German", "video-tracks");
        find(By.text("English")).click();
        SystemClock.sleep(1500);
        shot("video-captions");
        tapControl(screen, "Previous video", null);
        until("the video before", () -> screen.getItem().name.equals("Beach walk.mp4") && screen.getPlayer().isPlaying());
        showControls();
        main(() -> {
            screen.getPlayer().seekTo(screen.getPlayer().getDuration() - 700);
            return null;
        });
        find(By.text("Play next"));
        shot("video-over");
        tapText("Play next");
        until("the next video", () -> screen.getItem().name.equals("City at night.mkv"));
    }

    @Test
    public void b5_videoThePhoneCannotPlay() throws Exception {
        openFolder("Videos");
        tap("Old recording.wmv");
        video();
        find(By.text("Your phone can't play this kind of video"));
        shot("video-unsupported");
        tapText("Open on the PC");
        until("the PC", () -> pc.openedOnPc != null);
    }

    @Test
    public void b6_uprightVideoAndSmallWindow() throws Exception {
        openFolder("Videos");
        tap("Portrait clip.mp4");
        VideoActivity screen = video();
        Player player = screen.getPlayer();
        plays(player, 1000);
        assertFalse(isWide());
        showControls();
        shot("video-upright");
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && app.getPackageManager().hasSystemFeature("android.software.picture_in_picture")) {
            tapControl(screen, "Small window", null);
            until("the small window", screen::isInPictureInPictureMode);
            long before = position(player);
            SystemClock.sleep(1500);
            assertTrue(position(player) > before);
            device.pressHome();
            SystemClock.sleep(1200);
            shot("video-small");
        }
    }

    @Test
    public void c1_musicWithTheBar() throws Exception {
        openFolder("Music");
        tap("Morning light.mp3");
        until("a song", () -> Music.current() != null && Music.current().player().isPlaying());
        Player first = Music.current().player();
        plays(first, 500);
        tap("Back to the files");
        tap("Rain.mp3");
        until("the other song", () -> Music.current().item().name.equals("Rain.mp3") && Music.current().player().isPlaying());
        SystemClock.sleep(1500);
        tap("Back to the files");
        tap("Morning light.mp3");
        until("the first song again", () -> Music.current().item().name.equals("Morning light.mp3") && Music.current().player().isPlaying());
        Player player = Music.current().player();
        plays(player, 1000);
        until("the cover", () -> Music.current().cover() != null);
        shot("music");
        assertEquals("Morning light", main(() -> Music.current().title()));
        tap("Next song");
        until("the next song", () -> Music.current().item().name.equals("Quiet street.flac") && player.isPlaying());
        tap("Shuffle is off");
        until("shuffle", player::getShuffleModeEnabled);
        tap("Repeat is off");
        SystemClock.sleep(400);
        shot("music-modes");
        tap("Up next");
        sheet("Up next", "music-queue");
        device.pressBack();
        SystemClock.sleep(600);
        turn(true);
        SystemClock.sleep(1500);
        shot("music-wide");
        turn(false);
        SystemClock.sleep(1500);
        tap("Back to the files");
        described("Now playing. Tap");
        shot("music-bar");
        device.pressHome();
        long before = position(player);
        SystemClock.sleep(3000);
        assertTrue(position(player) > before + 1500);
        device.openNotification();
        device.wait(Until.hasObject(By.textContains("The Sample Band")), WAIT);
        SystemClock.sleep(1500);
        shot("music-notification");
        device.pressBack();
        main(() -> {
            Music.current().toggle();
            return null;
        });
        until("the pause", () -> !player.isPlaying());
    }

    @Test
    public void d1_pdf() throws Exception {
        openFolder("Documents");
        tap("Guide.pdf");
        PdfViewer viewer = viewer(PdfViewer.class);
        find(By.text("1 of 14"));
        SystemClock.sleep(1500);
        shot("pdf");
        View pages = main(viewer::getPages);
        Rect place = new Rect();
        main(() -> pages.getGlobalVisibleRect(place));
        int x = place.centerX();
        int y = place.centerY();
        doubleTap(x, y);
        until("a sharp page", viewer::isSharp);
        shot("pdf-zoomed");
        doubleTap(x, y);
        SystemClock.sleep(700);
        find(By.text(Pattern.compile("\\d+ of 14"))).click();
        sheet("Go", "pdf-go-to");
        UiObject2 field = find(By.clazz("android.widget.EditText"));
        field.setText("9");
        tapText("Go");
        until("page nine", () -> viewer.getPage() >= 7);
        SystemClock.sleep(1500);
        shot("pdf-page");
        device.pressBack();
        tap("Secret.pdf");
        find(By.text("This PDF has a password"));
        shot("pdf-password");
        for (int i = 0; i < 4; i++) {
            device.pressBack();
            Runtime.getRuntime().gc();
            SystemClock.sleep(300);
            Runtime.getRuntime().runFinalization();
            tap("Guide.pdf");
            find(By.text("1 of 14"));
            device.pressBack();
            tap("Secret.pdf");
            find(By.text("This PDF has a password"));
        }
    }

    private void doubleTap(int x, int y) {
        for (int i = 0; i < 2; i++) {
            instrumentation.sendPointerSync(touch(MotionEvent.ACTION_DOWN, x, y));
            instrumentation.sendPointerSync(touch(MotionEvent.ACTION_UP, x, y));
            SystemClock.sleep(70);
        }
    }

    @Test
    public void d2_text() throws Exception {
        openFolder("Documents");
        tap("Notes.txt");
        TextViewer viewer = viewer(TextViewer.class);
        until("the text", () -> viewer.getPartCount() > 0);
        shot("text");
        tap("Text size and lines");
        SystemClock.sleep(300);
        tap("Larger text");
        tap("Larger text");
        shot("text-larger");
        device.pressBack();
        tap("Server.log");
        TextViewer log = viewer(TextViewer.class);
        until("the log", () -> log.getPartCount() > 5);
        int parts = main(log::getPartCount);
        shot("text-log");
        tap("Text size and lines");
        tap("Fit lines to the screen, on");
        SystemClock.sleep(800);
        shot("text-long-lines");
        tap("Fit lines to the screen, off");
        tap("Find in this text");
        SystemClock.sleep(900);
        find(By.clazz("android.widget.EditText")).setText("needle");
        until("the match", () -> log.getFound().toString().equals("Match 1"));
        until("the found word", log::isFoundVisible);
        SystemClock.sleep(700);
        shot("text-found");
        assertTrue(main(log::getPartCount) > parts);
        tap("Next match");
        until("the second match", () -> log.getFound().toString().startsWith("Match 2"));
        until("the found word", log::isFoundVisible);
        tap("Next match");
        until("the third match", () -> log.getFound().toString().startsWith("Match 3"));
        until("the found word", log::isFoundVisible);
        SystemClock.sleep(500);
        shot("text-found-third");
        tap("Next match");
        until("the first match", () -> log.getFound().toString().equals("1 of 3"));
        until("the found word", log::isFoundVisible);
        SystemClock.sleep(500);
        shot("text-found-all");
        tap("Stop finding");
    }

    @Test
    public void d3_pictures() throws Exception {
        openFolder("Pictures");
        tap("Picture 02");
        PictureViewer viewer = viewer(PictureViewer.class);
        until("the picture", viewer::isReady);
        shot("picture");
        int middle = device.getDisplayHeight() / 2;
        int width = device.getDisplayWidth();
        touchAt = SystemClock.uptimeMillis();
        instrumentation.sendPointerSync(touch(MotionEvent.ACTION_DOWN, width * 0.8f, middle));
        for (int i = 1; i <= 12; i++) {
            instrumentation.sendPointerSync(touch(MotionEvent.ACTION_MOVE, width * 0.8f - i * width * 0.04f, middle));
            SystemClock.sleep(16);
        }
        shot("picture-swiping");
        instrumentation.sendPointerSync(touch(MotionEvent.ACTION_UP, width * 0.32f, middle));
        until("the next picture", () -> viewer.getIndex() == 2 && viewer.isReady());
        SystemClock.sleep(800);
        doubleTap(width / 2, middle);
        until("the zoom", () -> viewer.getZoom() > 2.5f);
        shot("picture-zoomed");
        doubleTap(width / 2, middle);
        until("the whole picture", () -> viewer.getZoom() < 1.05f);
        main(() -> viewer.step(-1));
        until("the picture before", () -> viewer.getIndex() == 1);
    }

    private static byte[] hash(InputStream in) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        byte[] buffer = new byte[64 << 10];
        int got;
        while ((got = in.read(buffer)) > 0) {
            digest.update(buffer, 0, got);
        }
        in.close();
        return digest.digest();
    }

    @Test
    public void e1_downloadIsTheSame() throws Exception {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            new PhoneStore(app).create("Try.txt", "").discard();
        }
        openFolder("Desktop");
        tap("Big archive.zip");
        find(By.text("Rename"));
        SystemClock.sleep(500);
        tapText("Download");
        Transfers transfers = Transfers.get(app);
        SystemClock.sleep(150);
        pc.offline = true;
        SystemClock.sleep(1500);
        shot("download");
        pc.offline = false;
        until("the download", 60_000, () -> !transfers.list().isEmpty() && transfers.list().get(0).state == Transfer.State.DONE);
        shot("download-done");
        Uri result = transfers.list().get(0).getResult();
        assertArrayEquals(hash(new FileInputStream(pc.file(FakePc.ROOT + "\\Mixed\\Big archive.zip"))), hash(app.getContentResolver().openInputStream(result)));
        tapText("Show");
        sheet("Clear finished", "transfers");
        main(() -> {
            transfers.forgetFinished();
            return null;
        });
    }

    @Test
    public void e2_aFileReplacedOnThePcStartsOver() throws Exception {
        String path = FakePc.ROOT + "\\Mixed\\Big archive.zip";
        byte[] fresh = new byte[(int) pc.file(path).length() + 1000];
        new Random(5).nextBytes(fresh);
        File newer = new File(app.getCacheDir(), "newer.zip");
        try (FileOutputStream out = new FileOutputStream(newer)) {
            out.write(fresh);
        }
        openFolder("Desktop");
        tap("Big archive.zip");
        find(By.text("Rename"));
        SystemClock.sleep(500);
        pc.slow = true;
        tapText("Download");
        Transfers transfers = Transfers.get(app);
        until("the first bytes", () -> !transfers.list().isEmpty() && transfers.list().get(0).getMoved() > 1 << 20);
        pc.replace(path, newer);
        SystemClock.sleep(1500);
        assertEquals(Transfer.State.RUNNING, transfers.list().get(0).state);
        pc.slow = false;
        until("the download", () -> transfers.list().get(0).state == Transfer.State.DONE);
        assertArrayEquals(hash(new FileInputStream(newer)), hash(app.getContentResolver().openInputStream(transfers.list().get(0).getResult())));
        main(() -> {
            transfers.forgetFinished();
            return null;
        });
    }

    @Test
    public void f1_recentAndPinned() throws Exception {
        openFolder("Documents");
        tap("Notes.txt");
        viewer(TextViewer.class);
        SystemClock.sleep(300);
        device.pressBack();
        tap("Guide.pdf");
        find(By.text("1 of 14"));
        device.pressBack();
        device.pressBack();
        tapText("Videos");
        tap("Beach walk.mp4");
        Player player = video().getPlayer();
        plays(player, 500);
        main(() -> {
            player.seekTo(70_000);
            return null;
        });
        plays(player, 70_500);
        device.pressBack();
        until("the files", () -> top() instanceof FilesActivity);
        described("Beach walk.mp4");
        press(By.desc("More"));
        tap("Pin to start");
        device.wait(Until.gone(By.text("Pin to start")), WAIT);
        SystemClock.sleep(1000);
        device.pressBack();
        find(By.text("Recent"));
        find(By.text("Pinned"));
        SystemClock.sleep(1500);
        shot("home-recent");
        List<FileItem> recent = PcMemory.of(app, PcLink.read(pc.intent(new Intent()))).recent();
        assertEquals("Beach walk.mp4", recent.get(0).name);
        tap("Beach walk.mp4");
        plays(video().getPlayer(), 69_000);
    }

    @Test
    public void g1_wideScreenPages() throws Exception {
        open();
        find(By.text("Videos"));
        turn(true);
        until("the wide page", () -> top().getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE);
        SystemClock.sleep(1200);
        shot("home-wide");
        tapText("Videos");
        described("Beach walk.mp4");
        SystemClock.sleep(1200);
        shot("videos-wide");
        turn(false);
    }

    @Test
    public void h1_filesOverTheStream() throws Exception {
        app.startActivity(pc.intent(new Intent(app, FilesOverStreamActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK)));
        enter("Videos");
        tap("Beach walk.mp4");
        VideoActivity screen = video();
        assertTrue(screen instanceof VideoOverStreamActivity);
        plays(screen.getPlayer(), 1000);
        showControls();
        assertNull(spot("Turn"));
        assertNull(spot("Small window"));
        shot("stream-video");
        device.pressBack();
        until("the files", () -> top() instanceof FilesOverStreamActivity);
        press(By.desc("Back"));
        enter("Music");
        tap("Rain.mp3");
        until("the song", () -> Music.current() != null && Music.current().player().isPlaying());
        shot("stream-music");
        tap("Back to the files");
        tap("Stop the music");
        until("silence", () -> Music.current() == null);
    }
}
