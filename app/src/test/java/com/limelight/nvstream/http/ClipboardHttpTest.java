package com.limelight.nvstream.http;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import com.limelight.nvstream.clipboard.ClipboardSync;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.PrivateKey;
import java.security.cert.X509Certificate;

import mockwebserver3.MockResponse;
import mockwebserver3.MockWebServer;
import mockwebserver3.RecordedRequest;
import okhttp3.tls.HandshakeCertificates;
import okhttp3.tls.HeldCertificate;

public class ClipboardHttpTest {
    private final HeldCertificate serverCertificate = new HeldCertificate.Builder().commonName("host").build();
    private final HeldCertificate clientCertificate = new HeldCertificate.Builder().commonName("phone").build();
    private final MockWebServer server = new MockWebServer();
    private NvHTTP http;
    private ClipboardHttp clipboard;

    @Before
    public void start() throws Exception {
        HandshakeCertificates tls = new HandshakeCertificates.Builder()
                .heldCertificate(serverCertificate)
                .addTrustedCertificate(clientCertificate.certificate())
                .build();
        server.useHttps(tls.sslSocketFactory());
        server.requireClientAuth();
        server.start();
        http = connect(serverCertificate.certificate());
        clipboard = http.createClipboardClient();
    }

    @After
    public void stop() throws Exception {
        clipboard.close();
        server.close();
    }

    private NvHTTP connect(X509Certificate pinned) throws IOException {
        return new NvHTTP(new ComputerDetails.AddressTuple("127.0.0.1", 1), server.getPort(), "", pinned,
                new LimelightCryptoProvider() {
                    @Override
                    public X509Certificate getClientCertificate() {
                        return clientCertificate.certificate();
                    }

                    @Override
                    public PrivateKey getClientPrivateKey() {
                        return clientCertificate.keyPair().getPrivate();
                    }

                    @Override
                    public byte[] getPemEncodedClientCertificate() {
                        return new byte[0];
                    }

                    @Override
                    public String encodeBase64String(byte[] data) {
                        return "";
                    }
                });
    }

    private static MockResponse reply(int status, String body, String... headers) {
        MockResponse.Builder builder = new MockResponse.Builder().code(status).body(body);
        for (int i = 0; i < headers.length; i += 2) {
            builder.addHeader(headers[i], headers[i + 1]);
        }
        return builder.build();
    }

    @Test
    public void sendsTheContractHeaders() throws Exception {
        server.enqueue(reply(200, "h\u00e9", "X-Clipboard-Version", "1", "X-Clipboard-Token", "a-1"));
        server.enqueue(reply(200, "", "X-Clipboard-Version", "1", "X-Clipboard-State", "stored"));
        server.enqueue(reply(200, ""));
        ClipboardSync.Reply got = clipboard.get(null);
        assertEquals("h\u00e9", new String(got.body, StandardCharsets.UTF_8));
        assertTrue(got.versioned);
        assertEquals("a-1", got.token);
        byte[] body = "one\ntwo \uD83D\uDE00".getBytes(StandardCharsets.UTF_8);
        assertEquals("stored", clipboard.post(body).state);
        assertFalse(clipboard.get("a-1").versioned);

        RecordedRequest get = server.takeRequest();
        assertEquals("/actions/clipboard?type=text", get.getTarget());
        assertEquals("1", get.getHeaders().get("X-Clipboard-Version"));
        assertEquals("262144", get.getHeaders().get("X-Clipboard-Max"));
        assertNull(get.getHeaders().get("X-Clipboard-Since"));
        RecordedRequest post = server.takeRequest();
        assertEquals("POST", post.getMethod());
        assertArrayEquals(body, post.getBody().toByteArray());
        assertEquals("text/plain; charset=utf-8", post.getHeaders().get("Content-Type"));
        assertEquals(Integer.toString(body.length), post.getHeaders().get("Content-Length"));
        assertNull(post.getHeaders().get("Expect"));
        RecordedRequest second = server.takeRequest();
        assertEquals("a-1", second.getHeaders().get("X-Clipboard-Since"));
        assertEquals(get.getConnectionIndex(), second.getConnectionIndex());
        assertEquals(2, second.getExchangeIndex());
    }

    @Test
    public void anErrorReplyDropsTheConnectionAndTheNextOneIsAFullHandshake() throws Exception {
        server.enqueue(reply(500, ""));
        server.enqueue(reply(200, ""));
        assertEquals(500, clipboard.post(new byte[] {'x'}).status);
        assertEquals(200, clipboard.get(null).status);
        RecordedRequest first = server.takeRequest();
        RecordedRequest second = server.takeRequest();
        assertEquals(0, second.getExchangeIndex());
        assertTrue(first.getConnectionIndex() != second.getConnectionIndex());
    }

    @Test
    public void oversizeBodiesAreNotReturned() throws Exception {
        StringBuilder body = new StringBuilder();
        for (int i = 0; i < 524289; i++) {
            body.append('x');
        }
        server.enqueue(reply(200, body.toString()));
        server.enqueue(reply(200, body.substring(1)));
        ClipboardSync.Reply reply = clipboard.get(null);
        assertTrue(reply.overflow);
        assertEquals(0, reply.body.length);
        reply = clipboard.get(null);
        assertFalse(reply.overflow);
        assertEquals(524288, reply.body.length);
    }

    @Test
    public void aDifferentServerCertificateIsRefused() throws Exception {
        ClipboardHttp wrong = connect(clientCertificate.certificate()).createClipboardClient();
        server.enqueue(reply(200, "text"));
        try {
            wrong.get(null);
            fail();
        } catch (IOException expected) {
            assertEquals(0, server.getRequestCount());
        } finally {
            wrong.close();
        }
    }

    @Test
    public void nothingIsSentAfterClose() {
        clipboard.close();
        try {
            clipboard.get(null);
            fail();
        } catch (IOException expected) {
            assertEquals(0, server.getRequestCount());
        }
    }

    private static String serverInfo(String pairStatus, String permission) {
        return "<?xml version=\"1.0\" encoding=\"utf-8\"?><root status_code=\"200\"><PairStatus>" + pairStatus
                + "</PairStatus>" + permission + "</root>";
    }

    @Test
    public void permissionsAreTrustedOnlyWhenPaired() throws Exception {
        assertEquals(0x071F1F00L, http.getPermissions(serverInfo("1", "<Permission>119480064</Permission>")));
        assertEquals(0, http.getPermissions(serverInfo("1", "<Permission>0</Permission>")));
        assertEquals(-1, http.getPermissions(serverInfo("0", "<Permission>119480064</Permission>")));
        assertEquals(-1, http.getPermissions(serverInfo("1", "")));
        assertEquals(-1, http.getPermissions(serverInfo("1", "<Permission>x</Permission>")));
    }
}
