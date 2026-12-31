package com.limelight.files;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import mockwebserver3.Dispatcher;
import mockwebserver3.MockResponse;
import mockwebserver3.MockWebServer;
import mockwebserver3.RecordedRequest;
import mockwebserver3.SocketEffect;
import okhttp3.OkHttpClient;
import okio.Buffer;

public class DownloadTest {
    private final ExecutorService pool = Executors.newCachedThreadPool();
    private final MockWebServer server = new MockWebServer();
    private final AtomicInteger requests = new AtomicInteger();
    private volatile byte[] file;
    private volatile String tag = "\"one\"";
    private volatile int cutEvery;
    private volatile int slowFrom = -1;
    private volatile Runnable onRequest;
    private RemoteFiles files;

    private static class Look implements Download.Watch {
        final AtomicLong moved = new AtomicLong();
        volatile boolean on = true;
        volatile long stopAt = Long.MAX_VALUE;
        volatile String tag;
        volatile Ranges done;

        @Override
        public boolean running() {
            return on;
        }

        @Override
        public void size(long total) {
            assertTrue(total >= 0);
        }

        @Override
        public void moved(int bytes) {
            if (moved.addAndGet(bytes) > stopAt) {
                on = false;
            }
        }

        @Override
        public void hold(int bytes) {
            assertTrue(bytes > 0);
        }

        @Override
        public void rest(long ms) {
            Thread.yield();
        }

        @Override
        public boolean limited() {
            return false;
        }

        @Override
        public void kept(String newTag, long total, Ranges ranges) {
            tag = newTag;
            done = ranges;
        }
    }

    @Before
    public void start() throws Exception {
        server.setDispatcher(new Dispatcher() {
            @Override
            public MockResponse dispatch(RecordedRequest request) {
                Runnable first = onRequest;
                if (first != null) {
                    first.run();
                }
                String[] range = request.getHeaders().get("Range").substring(6).split("-");
                String wanted = request.getHeaders().get("If-Range");
                MockResponse.Builder out = new MockResponse.Builder().setHeader("Accept-Ranges", "bytes").setHeader("ETag", tag);
                if (wanted != null && !wanted.equals(tag)) {
                    return out.code(200).body(new Buffer().write(file)).build();
                }
                int from = Integer.parseInt(range[0]);
                if (from >= file.length) {
                    return out.code(416).setHeader("Content-Range", "bytes */" + file.length).build();
                }
                int to = Math.min(file.length, Integer.parseInt(range[1]) + 1);
                out.code(206).setHeader("Content-Range", "bytes " + from + "-" + (to - 1) + "/" + file.length)
                        .body(new Buffer().write(file, from, to - from));
                if (cutEvery > 0 && requests.incrementAndGet() % cutEvery == 0) {
                    out.onResponseBody(new SocketEffect.CloseSocket());
                }
                if (from == slowFrom) {
                    out.throttleBody(256 << 10, 20, TimeUnit.MILLISECONDS);
                }
                return out.build();
            }
        });
        server.start();
        files = new RemoteFiles(new OkHttpClient(), server.url("/"));
    }

    @After
    public void stop() {
        server.close();
        pool.shutdownNow();
    }

    private static byte[] pattern(int size) {
        byte[] out = new byte[size];
        new Random(size).nextBytes(out);
        return out;
    }

    private byte[] fetch(byte[] into, Look look, Ranges done, String known) throws IOException {
        new Download(files, "C:\\a", (data, at) -> data.get(into, (int) at, data.remaining()), look, pool, done, known).run();
        return into;
    }

    @Test
    public void everySizeArrivesWhole() throws Exception {
        for (int size : new int[]{0, 1, 5000, Download.BUFFER, Download.BUFFER + 1, 3 << 20, (int) Download.LARGE + 77, 70 << 20}) {
            file = pattern(size);
            Look look = new Look();
            assertArrayEquals(file, fetch(new byte[size], look, new Ranges(), null));
            assertEquals(size, look.moved.get());
        }
    }

    @Test
    public void cutConnectionsAreMended() throws Exception {
        cutEvery = 2;
        for (int size : new int[]{40000, 5 << 20, 50 << 20}) {
            file = pattern(size);
            assertArrayEquals(file, fetch(new byte[size], new Look(), new Ranges(), null));
        }
    }

    @Test
    public void aStoppedDownloadGoesOnWhereItWas() throws Exception {
        file = pattern(60 << 20);
        byte[] into = new byte[file.length];
        Look half = new Look();
        half.stopAt = 25 << 20;
        fetch(into, half, new Ranges(), null);
        assertFalse(Arrays.equals(file, into));
        Ranges kept = Ranges.read(half.done.write());
        long have = kept.total();
        assertTrue(have > 15 << 20);
        Look rest = new Look();
        assertArrayEquals(file, fetch(into, rest, kept, half.tag));
        assertEquals(file.length - have, rest.moved.get());
    }

    @Test
    public void aChangedFileIsNotMixed() throws Exception {
        file = pattern(20 << 20);
        for (long have : new long[]{0, 1 << 20}) {
            Ranges done = new Ranges();
            done.add(0, have);
            try {
                fetch(new byte[file.length], new Look(), done, "\"older\"");
                fail();
            } catch (RemoteFiles.Refused e) {
                assertEquals(RemoteFiles.CHANGED, e.code);
            }
        }
    }

    private byte[] replaced(int size, int afterRequests) {
        byte[] newer = pattern(size + 1);
        AtomicInteger asked = new AtomicInteger();
        onRequest = () -> {
            if (asked.incrementAndGet() == afterRequests) {
                file = newer;
                tag = "\"two\"";
            }
        };
        return newer;
    }

    @Test(timeout = 60000)
    public void aFileReplacedUnderASlowConnectionStartsOver() throws Exception {
        file = pattern(80 << 20);
        slowFrom = 0;
        byte[] newer = replaced(file.length, 3);
        Look look = new Look();
        try {
            fetch(new byte[newer.length], look, new Ranges(), null);
            fail();
        } catch (IOException e) {
            assertTrue(Download.isChanged(e));
        }
        assertTrue(look.moved.get() > 0);
        assertArrayEquals(newer, fetch(new byte[newer.length], new Look(), new Ranges(), null));
    }

    @Test(timeout = 60000)
    public void aChangeIsSeenWhenTheLastConnectionIsCut() throws Exception {
        for (int cut = 1; cut <= 4; cut++) {
            tag = "\"one\"";
            file = pattern(80 << 20);
            requests.set(0);
            cutEvery = cut;
            byte[] newer = replaced(file.length, 4);
            try {
                fetch(new byte[newer.length], new Look(), new Ranges(), null);
                fail();
            } catch (IOException e) {
                assertTrue(Download.isChanged(e));
            }
        }
    }

    @Test(timeout = 60000)
    public void aChangeDuringTheOnlyAnswerIsSeen() throws Exception {
        file = pattern(6 << 20);
        slowFrom = 0;
        Look look = new Look() {
            @Override
            public void moved(int bytes) {
                super.moved(bytes);
                DownloadTest.this.tag = "\"two\"";
            }
        };
        try {
            fetch(new byte[file.length], look, new Ranges(), null);
            fail();
        } catch (IOException e) {
            assertTrue(Download.isChanged(e));
        }
        assertEquals(file.length, look.moved.get());
    }

    @Test
    public void aFullPhoneIsTold() throws Exception {
        file = pattern(30 << 20);
        try {
            new Download(files, "C:\\a", (data, at) -> {
                if (at > 5 << 20) {
                    throw new IOException("No space left on device");
                }
                data.position(data.limit());
            }, new Look(), pool, new Ranges(), null).run();
            fail();
        } catch (Problems.PhoneProblem e) {
            assertEquals(Problems.PHONE_WRITE, e.code);
        }
    }

    @Test
    public void rangesJoinAndShowTheGaps() {
        Ranges ranges = new Ranges();
        ranges.add(10, 20);
        ranges.add(30, 40);
        ranges.add(20, 30);
        ranges.add(50, 60);
        ranges.add(5, 5);
        assertEquals("10-40,50-60", ranges.write());
        assertEquals(40, ranges.total());
        assertEquals(60, ranges.end());
        ranges = Ranges.read(ranges.write());
        List<String> gaps = new ArrayList<>();
        for (long[] gap : ranges.missing(75, 8)) {
            gaps.add(gap[0] + "-" + gap[1]);
        }
        assertEquals(Arrays.asList("0-8", "8-10", "40-48", "48-50", "60-68", "68-75"), gaps);
        ranges.add(0, 100);
        assertEquals("0-100", ranges.write());
        assertEquals("", new Ranges().write());
        assertEquals(0, Ranges.read("").total());
    }

    @Test
    public void lanesStayOnlyWhenTheyHelp() {
        for (int useful = 2; useful <= 4; useful++) {
            LaneTuner tuner = new LaneTuner(2, 4);
            long moved = 0;
            for (long now = 0; now < 12000; now += 100) {
                moved += Math.min(useful, tuner.lanes()) * 500000L;
                tuner.next(now, moved);
            }
            assertEquals(useful, tuner.lanes());
        }
    }

    @Test
    public void theGameComesFirst() {
        SpeedLimit limit = new SpeedLimit();
        long now = 100000;
        assertEquals(SpeedLimit.START, limit.get(now, 0));
        for (int i = 0; i < 100; i++) {
            now += 100;
            limit.get(now, SpeedLimit.START);
        }
        long grown = limit.get(now, SpeedLimit.START);
        assertTrue(grown > SpeedLimit.START);
        limit.trouble(now, grown);
        limit.trouble(now + 10, grown);
        assertEquals(grown / 2, limit.get(now + 20, grown));
        assertEquals(grown / 2, limit.get(now + 4000, grown));
        limit.setPoor(true);
        for (int i = 0; i < 100; i++) {
            now += 500;
            limit.get(now, SpeedLimit.START);
        }
        assertEquals(SpeedLimit.LEAST, limit.get(now, SpeedLimit.START));
        limit.setPoor(false);
        now += 60000;
        assertEquals(SpeedLimit.START, limit.get(now, 0));
        limit.delay(now + 3000, 0, 5);
        limit.get(now + 3000, 0);
        limit.delay(now + 3100, SpeedLimit.START, 12);
        assertEquals(SpeedLimit.START, limit.get(now + 3200, 0));
        limit.delay(now + 3300, SpeedLimit.START, 60);
        assertEquals(SpeedLimit.START / 2, limit.get(now + 3400, 0));
    }

    private static Notes notes(Map<String, String> kept) {
        return new Notes() {
            @Override
            public String read(String key) {
                return kept.get(key);
            }

            @Override
            public void write(String key, String value) {
                if (value == null) {
                    kept.remove(key);
                } else {
                    kept.put(key, value);
                }
            }

            @Override
            public List<String> keys() {
                return new ArrayList<>(kept.keySet());
            }
        };
    }

    @Test
    public void unfinishedDownloadsAreRemembered() {
        List<String> dropped = new ArrayList<>();
        Unfinished unfinished = new Unfinished(notes(new HashMap<>()));
        Ranges done = new Ranges();
        done.add(0, 500);
        String key = Unfinished.key("pc", "C:\\a|b.zip", "");
        unfinished.save(key, new Unfinished.Part("content:1", "\"t\"", done), 1000, 50);
        Unfinished.Part part = unfinished.take(key, 60, dropped::add);
        assertEquals("content:1", part.mark);
        assertEquals("\"t\"", part.tag);
        assertEquals(500, part.done.total());
        assertNull(unfinished.take(key, 60, dropped::add));
        unfinished.save(key, part, 1000, 50);
        assertNull(unfinished.take(key, 90_000_000, dropped::add));
        assertEquals(1, dropped.size());
        unfinished.save(key, part, 1000, 50);
        unfinished.clean(2000, dropped::add);
        assertEquals(1, dropped.size());
        unfinished.clean(2000 + Unfinished.KEEP_MS, dropped::add);
        assertEquals(2, dropped.size());
        assertNull(unfinished.take(key, 60, dropped::add));
    }

    private Upload upload(byte[] data, AtomicLong at) {
        return new Upload(files, "C:\\", "x.bin", "abcdefgh", data.length, 5, new ByteArrayInputStream(data), new Upload.Watch() {
            @Override
            public boolean running() {
                return true;
            }

            @Override
            public void moved(int bytes) {
                assertTrue(bytes > 0);
            }

            @Override
            public void movedTo(long now) {
                at.set(now);
            }

            @Override
            public void hold(int bytes) {
                assertTrue(bytes > 0);
            }

            @Override
            public void rest(long ms) {
                Thread.yield();
            }
        }, pool, 8 << 20);
    }

    @Test
    public void uploadsSurviveLostAnswers() throws Exception {
        byte[] data = pattern((25 << 20) + 13);
        Buffer have = new Buffer();
        AtomicInteger asked = new AtomicInteger();
        server.setDispatcher(new Dispatcher() {
            @Override
            public MockResponse dispatch(RecordedRequest request) {
                long offset = Long.parseLong(request.getUrl().queryParameter("offset"));
                MockResponse.Builder out = new MockResponse.Builder().setHeader("Content-Type", "application/json");
                if (offset >= 0) {
                    assertEquals(have.size(), offset);
                    assertTrue(request.getBodySize() <= Upload.SERVER_MOST);
                    if (request.getBody() != null) {
                        have.write(request.getBody());
                    }
                    if (asked.incrementAndGet() % 2 == 0) {
                        return out.onResponseStart(new SocketEffect.CloseSocket()).build();
                    }
                }
                return out.body("{\"have\":" + have.size() + (have.size() == data.length ? ",\"name\":\"x.bin\"" : "") + "}").build();
            }
        });
        AtomicLong at = new AtomicLong();
        Upload upload = upload(data, at);
        upload.run();
        assertTrue(upload.isFinished());
        assertEquals(data.length, at.get());
        assertArrayEquals(data, have.readByteArray());
    }

    @Test
    public void uploadPiecesFollowTheSpeed() {
        assertEquals(8 << 20, Upload.nextSize(4 << 20, 100, 8 << 20));
        assertEquals(8 << 20, Upload.nextSize(8 << 20, 1500, 8 << 20));
        assertEquals(1 << 20, Upload.nextSize(4 << 20, 60000, 8 << 20));
        assertEquals(2 << 20, Upload.nextSize(2 << 20, 1500, 8 << 20));
    }
}
