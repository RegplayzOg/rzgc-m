package com.limelight.files;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.io.IOException;
import java.util.Collections;

import mockwebserver3.MockResponse;
import mockwebserver3.MockWebServer;
import mockwebserver3.RecordedRequest;
import okhttp3.OkHttpClient;

public class RemoteFilesTest {
    private final MockWebServer server = new MockWebServer();
    private RemoteFiles files;

    @Before
    public void start() throws Exception {
        server.start();
        files = new RemoteFiles(new OkHttpClient(), server.url("/"));
    }

    @After
    public void stop() {
        server.close();
    }

    private void json(int status, String body) {
        server.enqueue(new MockResponse.Builder().code(status).setHeader("Content-Type", "application/json").body(body).build());
    }

    private String refusal() {
        try {
            files.list("C:\\");
        } catch (RemoteFiles.Refused e) {
            return e.code;
        } catch (IOException e) {
            return e.getClass().getSimpleName();
        }
        fail();
        return null;
    }

    @Test
    public void listsAndEscapesPaths() throws Exception {
        json(200, "{\"items\":[{\"n\":\"a&b #1.txt\",\"s\":5,\"m\":7},{\"n\":\"sub\",\"d\":1,\"h\":1,\"l\":1}],\"more\":true}");
        RemoteFiles.Listing listing = files.list("C:\\100% & 文件 #1+2");
        RecordedRequest request = server.takeRequest();
        assertEquals("C:\\100% & 文件 #1+2", request.getUrl().queryParameter("path"));
        assertEquals("/files/list", request.getUrl().encodedPath());
        assertTrue(listing.more);
        assertEquals("C:\\100% & 文件 #1+2\\a&b #1.txt", listing.items.get(0).path());
        assertEquals(5, listing.items.get(0).size);
        assertTrue(listing.items.get(1).isFolder && listing.items.get(1).hidden && listing.items.get(1).link);
        assertFalse(listing.items.get(0).link);
    }

    @Test
    public void searchKeepsEachFolder() throws Exception {
        json(200, "{\"items\":[{\"n\":\"x.txt\",\"p\":\"D:\\\\deep\\\\er\",\"s\":5,\"m\":7}]}");
        assertEquals("D:\\deep\\er\\x.txt", files.search("D:\\", "x").items.get(0).path());
    }

    @Test
    public void refusalsAreTold() {
        json(401, "{\"error\":\"no_permission\"}");
        assertEquals("no_permission", refusal());
        server.enqueue(new MockResponse.Builder().code(404).body("<root status_code=\"404\"/>").build());
        assertEquals(RemoteFiles.NO_FILES, refusal());
        server.enqueue(new MockResponse.Builder().code(200).body("<root status_code=\"401\" status_message=\"x\"/>").build());
        assertEquals(RemoteFiles.NOT_PAIRED, refusal());
        json(200, "not json");
        assertEquals("IOException", refusal());
    }

    @Test
    public void rangesAreRead() throws Exception {
        server.enqueue(new MockResponse.Builder().code(206).setHeader("Accept-Ranges", "bytes").setHeader("ETag", "\"t\"")
                .setHeader("Content-Range", "bytes 2-4/9").body("234").build());
        try (RemoteFiles.Part part = files.open("C:\\a", 2, 4, null)) {
            assertEquals(9, part.total);
            assertEquals("\"t\"", part.tag);
            assertEquals('2', part.stream.read());
        }
        assertEquals("bytes=2-4", server.takeRequest().getHeaders().get("Range"));
        server.enqueue(new MockResponse.Builder().code(416).setHeader("Content-Range", "bytes */0").build());
        try (RemoteFiles.Part part = files.open("C:\\empty", 0, 99, null)) {
            assertEquals(0, part.total);
            assertEquals(-1, part.stream.read());
        }
        server.enqueue(new MockResponse.Builder().code(200).setHeader("Accept-Ranges", "bytes").body("whole").build());
        try {
            files.open("C:\\a", 2, -1, "\"t\"");
            fail();
        } catch (RemoteFiles.Refused e) {
            assertEquals(RemoteFiles.CHANGED, e.code);
        }
    }

    @Test
    public void jobsAndUploads() throws Exception {
        json(200, "{\"id\":\"1-2\",\"done\":false,\"at\":3,\"of\":10}");
        RemoteFiles.Job job = files.startJob("copy", Collections.singletonList("C:\\a\"b"), "D:\\");
        assertFalse(job.done);
        assertEquals(3, job.at);
        assertEquals("{\"op\":\"copy\",\"paths\":[\"C:\\\\a\\\"b\"],\"dest\":\"D:\\\\\"}", server.takeRequest().getBody().utf8());
        json(200, "{\"have\":4}");
        int[] moved = {0};
        RemoteFiles.Received got = files.upload("C:\\", "x.bin", "abcdefgh", 0, 9, 5, new byte[]{1, 2, 3, 4, 5}, 4, bytes -> moved[0] += bytes);
        assertEquals(4, got.have);
        assertNull(got.name);
        assertEquals(4, moved[0]);
        assertEquals(4, server.takeRequest().getBody().size());
    }
}
