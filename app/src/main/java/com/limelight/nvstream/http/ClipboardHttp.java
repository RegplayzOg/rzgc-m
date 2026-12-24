package com.limelight.nvstream.http;

import com.limelight.nvstream.clipboard.ClipText;
import com.limelight.nvstream.clipboard.ClipboardSync;

import java.io.IOException;
import java.util.Collections;
import java.util.concurrent.TimeUnit;

import okhttp3.Call;
import okhttp3.ConnectionPool;
import okhttp3.HttpUrl;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Protocol;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okio.BufferedSource;

public final class ClipboardHttp implements ClipboardSync.Transport {
    private static final int MAX_BODY_BYTES = 524288;
    private static final int MAX_POST_REPLY_BYTES = 4096;
    private static final int CONNECT_TIMEOUT_MS = 3000;
    private static final int GET_TIMEOUT_MS = 4000;
    private static final int POST_TIMEOUT_MS = 8000;
    private static final int KEEP_ALIVE_MS = 4500;
    private static final MediaType TEXT = MediaType.parse("text/plain; charset=utf-8");

    private final HttpUrl url;
    private final ConnectionPool pool = new ConnectionPool(1, KEEP_ALIVE_MS, TimeUnit.MILLISECONDS);
    private final OkHttpClient getClient;
    private final OkHttpClient postClient;
    private volatile Call current;
    private volatile boolean closed;

    public ClipboardHttp(OkHttpClient base, HttpUrl host) {
        url = host.newBuilder().addPathSegments("actions/clipboard").addQueryParameter("type", "text").build();
        getClient = base.newBuilder()
                .connectionPool(pool)
                .protocols(Collections.singletonList(Protocol.HTTP_1_1))
                .followRedirects(false)
                .connectTimeout(CONNECT_TIMEOUT_MS, TimeUnit.MILLISECONDS)
                .readTimeout(GET_TIMEOUT_MS, TimeUnit.MILLISECONDS)
                .writeTimeout(GET_TIMEOUT_MS, TimeUnit.MILLISECONDS)
                .callTimeout(GET_TIMEOUT_MS, TimeUnit.MILLISECONDS)
                .build();
        postClient = getClient.newBuilder()
                .readTimeout(POST_TIMEOUT_MS, TimeUnit.MILLISECONDS)
                .writeTimeout(POST_TIMEOUT_MS, TimeUnit.MILLISECONDS)
                .callTimeout(POST_TIMEOUT_MS, TimeUnit.MILLISECONDS)
                .build();
    }

    @Override
    public ClipboardSync.Reply get(String since) throws IOException {
        Request.Builder request = request()
                .header("X-Clipboard-Max", Integer.toString(ClipText.MAX_BYTES))
                .get();
        if (since != null) {
            request.header("X-Clipboard-Since", since);
        }
        return execute(getClient, request.build(), MAX_BODY_BYTES);
    }

    @Override
    public ClipboardSync.Reply post(byte[] body) throws IOException {
        return execute(postClient, request().post(RequestBody.create(body, TEXT)).build(), MAX_POST_REPLY_BYTES);
    }

    @Override
    public void close() {
        closed = true;
        Call call = current;
        if (call != null) {
            call.cancel();
        }
        pool.evictAll();
    }

    private Request.Builder request() {
        return new Request.Builder().url(url).header("X-Clipboard-Version", "1");
    }

    private ClipboardSync.Reply execute(OkHttpClient client, Request request, int limit) throws IOException {
        Call call = client.newCall(request);
        current = call;
        if (closed) {
            throw new IOException("Closed");
        }
        boolean keep = false;
        try (Response response = call.execute()) {
            byte[] body = null;
            boolean overflow = false;
            if (response.isSuccessful()) {
                BufferedSource source = response.body().source();
                overflow = source.request(limit + 1L);
                if (!overflow) {
                    body = source.readByteArray();
                    keep = true;
                }
            }
            return new ClipboardSync.Reply(response.code(),
                    "1".equals(response.header("X-Clipboard-Version")),
                    response.header("X-Clipboard-State"),
                    response.header("X-Clipboard-Token"),
                    body, overflow);
        } finally {
            current = null;
            if (!keep) {
                call.cancel();
                pool.evictAll();
            }
        }
    }
}
