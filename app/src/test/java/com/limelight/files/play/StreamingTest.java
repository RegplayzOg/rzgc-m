package com.limelight.files.play;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import com.limelight.files.FileItem;
import com.limelight.files.FileKind;
import com.limelight.files.RemoteFile;
import com.limelight.files.RemoteFiles;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.concurrent.atomic.AtomicInteger;

import mockwebserver3.Dispatcher;
import mockwebserver3.MockResponse;
import mockwebserver3.MockWebServer;
import mockwebserver3.RecordedRequest;
import mockwebserver3.SocketEffect;
import okhttp3.OkHttpClient;
import okio.Buffer;

public class StreamingTest {
    private static final String PATH = "D:\\Videos\\Holiday.mp4";

    private final MockWebServer server = new MockWebServer();
    private final byte[] data = new byte[1_500_000];
    private final AtomicInteger drops = new AtomicInteger();
    private final AtomicInteger asked = new AtomicInteger();
    private volatile String tag = "\"one\"";
    private OpenFiles files;

    @Before
    public void start() throws Exception {
        new Random(3).nextBytes(data);
        server.setDispatcher(new Dispatcher() {
            @Override
            public MockResponse dispatch(RecordedRequest request) {
                asked.incrementAndGet();
                String wanted = request.getHeaders().get("If-Range");
                if (wanted != null && !wanted.equals(tag)) {
                    return new MockResponse.Builder().code(200).setHeader("Accept-Ranges", "bytes").setHeader("ETag", tag).body(new Buffer().write(data)).build();
                }
                String range = request.getHeaders().get("Range").substring("bytes=".length());
                int from = Integer.parseInt(range.substring(0, range.indexOf('-')));
                String end = range.substring(range.indexOf('-') + 1);
                int to = Math.min(data.length - 1, end.isEmpty() ? data.length - 1 : Integer.parseInt(end));
                MockResponse.Builder out = new MockResponse.Builder().code(206).setHeader("Accept-Ranges", "bytes").setHeader("ETag", tag)
                        .setHeader("Content-Range", "bytes " + from + "-" + to + "/" + data.length)
                        .body(new Buffer().write(data, from, to - from + 1));
                if (from > 0 && drops.getAndUpdate(left -> Math.max(0, left - 1)) > 0) {
                    out.onResponseBody(new SocketEffect.CloseSocket());
                }
                return out.build();
            }
        });
        server.start();
        RemoteFiles remote = new RemoteFiles(new OkHttpClient(), server.url("/"));
        files = new OpenFiles(() -> remote, 10_000);
    }

    @After
    public void stop() {
        files.close();
        server.close();
    }

    private byte[] read(RemoteFile file, int from, int length) throws IOException {
        byte[] out = new byte[length];
        int done = 0;
        while (done < length) {
            int got = file.read(from + done, out, done, length - done);
            if (got < 0) {
                return Arrays.copyOf(out, done);
            }
            done += got;
        }
        return out;
    }

    @Test
    public void readsAndJumps() throws Exception {
        RemoteFile file = files.get(PATH);
        assertEquals(data.length, file.size);
        assertArrayEquals(Arrays.copyOfRange(data, 0, 400_000), read(file, 0, 400_000));
        assertArrayEquals(Arrays.copyOfRange(data, 1_200_000, 1_500_000), read(file, 1_200_000, 900_000));
        assertArrayEquals(Arrays.copyOfRange(data, 10, 100), read(file, 10, 90));
        assertEquals(-1, file.read(data.length, new byte[4], 0, 4));
        assertSame(file, files.get(PATH));
    }

    @Test
    public void goesOnAfterDroppedConnections() throws Exception {
        RemoteFile file = files.get(PATH);
        drops.set(5);
        assertArrayEquals(data, read(file, 0, data.length));
        assertEquals(0, drops.get());
    }

    @Test
    public void changedFileStopsAndOpensFresh() throws Exception {
        RemoteFile file = files.get(PATH);
        read(file, 0, 10);
        tag = "\"two\"";
        try {
            read(file, 1_400_000, 1000);
            fail();
        } catch (RemoteFiles.Refused e) {
            assertEquals(RemoteFiles.CHANGED, e.code);
            files.failed(PATH, e);
        }
        RemoteFile fresh = files.get(PATH);
        assertNotSame(file, fresh);
        assertArrayEquals(Arrays.copyOfRange(data, 1_400_000, 1_401_000), read(fresh, 1_400_000, 1000));
    }

    @Test
    public void subtitlesAreReadWhole() throws Exception {
        assertTrue(files.text(PATH).length > data.length / 2);
        assertEquals(1, asked.get());
    }

    private static FileItem item(String name) {
        return new FileItem("D:\\Music", name, false, 1, 1, false, false, false);
    }

    @Test
    public void queueKeepsTheFolderOrder() {
        List<FileItem> folder = new ArrayList<>(Arrays.asList(item("a.mp3"), item("cover.jpg"), item("b.flac"), item("c.mp3")));
        List<FileItem> songs = PlayOrder.of(folder, FileKind.SOUND, folder.get(2));
        assertEquals(3, songs.size());
        assertEquals(1, PlayOrder.indexOf(songs, item("B.FLAC")));
        assertEquals(1, PlayOrder.of(folder, FileKind.SOUND, item("gone.mp3")).size());
        assertEquals(1, PlayOrder.of(Collections.emptyList(), FileKind.SOUND, item("a.mp3")).size());
    }

    @Test
    public void shuffleStartsWithTheOpenedSong() {
        for (int first = 0; first < 6; first++) {
            int[] order = PlayOrder.shuffled(6, first, new Random(first));
            assertEquals(first, order[0]);
            int[] sorted = order.clone();
            Arrays.sort(sorted);
            assertArrayEquals(new int[]{0, 1, 2, 3, 4, 5}, sorted);
        }
        assertEquals(3, PlayOrder.shuffled(3, -1, new Random(1)).length);
    }
}
