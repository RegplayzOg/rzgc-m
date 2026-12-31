package com.limelight.files;

import android.content.Context;
import android.content.Intent;
import android.content.res.AssetManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.SystemClock;

import com.limelight.Game;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.net.InetAddress;
import java.security.cert.CertificateEncodingException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicInteger;

import mockwebserver3.Dispatcher;
import mockwebserver3.MockResponse;
import mockwebserver3.MockResponseBody;
import mockwebserver3.MockWebServer;
import mockwebserver3.RecordedRequest;
import mockwebserver3.SocketEffect;
import okhttp3.HttpUrl;
import okhttp3.tls.HandshakeCertificates;
import okhttp3.tls.HeldCertificate;
import okio.Buffer;
import okio.BufferedSink;

final class FakePc implements Closeable {
    static final String ROOT = "D:\\Media";
    private static final long BIRTH = 1_767_000_000_000L;

    final AtomicInteger requests = new AtomicInteger();
    final AtomicInteger dropped = new AtomicInteger();
    volatile boolean offline;
    volatile boolean noPermission;
    volatile String openedOnPc;
    volatile boolean slow;

    private final MockWebServer server = new MockWebServer();
    private final HeldCertificate certificate = new HeldCertificate.Builder().commonName("Gaming PC").build();
    private final Map<String, File> files = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
    private final AssetManager assets;

    FakePc(Context test, Context app) throws IOException {
        assets = test.getAssets();
        copy("media", new File(app.getCacheDir(), "pc"), ROOT);
        server.useHttps(new HandshakeCertificates.Builder().heldCertificate(certificate).build().sslSocketFactory());
        server.setDispatcher(new Dispatcher() {
            @Override
            public MockResponse dispatch(RecordedRequest request) {
                requests.incrementAndGet();
                try {
                    return offline ? new MockResponse.Builder().onResponseStart(new SocketEffect.CloseSocket()).build() : answer(request.getUrl(), request);
                } catch (IOException | JSONException e) {
                    throw new IllegalStateException(e);
                }
            }
        });
        server.start(InetAddress.getByName("127.0.0.1"), 0);
    }

    private void copy(String asset, File to, String path) throws IOException {
        String[] names = assets.list(asset);
        if (names != null && names.length > 0) {
            for (String name : names) {
                copy(asset + "/" + name, new File(to, name), path + "\\" + name);
            }
            return;
        }
        File parent = to.getParentFile();
        if (!parent.isDirectory() && !parent.mkdirs()) {
            throw new IOException("No room for " + to);
        }
        try (InputStream in = assets.open(asset); OutputStream out = new FileOutputStream(to)) {
            byte[] buffer = new byte[64 << 10];
            int got;
            while ((got = in.read(buffer)) > 0) {
                out.write(buffer, 0, got);
            }
        }
        files.put(path, to);
    }

    File file(String path) {
        return files.get(path);
    }

    void replace(String path, File newer) {
        files.put(path, newer);
    }

    Intent intent(Intent intent) {
        return intent.putExtra(Game.EXTRA_HOST, "127.0.0.1").putExtra(Game.EXTRA_PORT, server.getPort())
                .putExtra(Game.EXTRA_HTTPS_PORT, server.getPort()).putExtra(Game.EXTRA_PC_UUID, "test-pc")
                .putExtra(Game.EXTRA_PC_NAME, "Gaming PC").putExtra(Game.EXTRA_SERVER_CERT, encoded());
    }

    private byte[] encoded() {
        try {
            return certificate.certificate().getEncoded();
        } catch (CertificateEncodingException e) {
            throw new IllegalStateException(e);
        }
    }

    private static MockResponse json(int status, Object body) {
        return new MockResponse.Builder().code(status).setHeader("Content-Type", "application/json").body(body.toString()).build();
    }

    private static MockResponse refuse(int status, String code) throws JSONException {
        return json(status, new JSONObject().put("error", code));
    }

    private MockResponse answer(HttpUrl url, RecordedRequest request) throws IOException, JSONException {
        if (noPermission) {
            return refuse(403, "no_permission");
        }
        String path = url.queryParameter("path");
        switch (url.pathSegments().get(1)) {
            case "places":
                return json(200, places());
            case "list":
                return json(200, list(path, null));
            case "search":
                return json(200, list(path, url.queryParameter("q")));
            case "thumb":
                return thumb(path, Integer.parseInt(url.queryParameter("size")));
            case "open":
                openedOnPc = request.getUrl().queryParameter("path");
                return json(200, new JSONObject());
            case "get":
                return get(files.get(path), request);
            default:
                return refuse(404, "not_found");
        }
    }

    private static JSONObject place(String kind, String path) throws JSONException {
        return new JSONObject().put("kind", kind).put("path", path);
    }

    private JSONObject places() throws JSONException {
        JSONArray places = new JSONArray().put(place("desktop", ROOT + "\\Mixed")).put(place("documents", ROOT + "\\Documents"))
                .put(place("pictures", ROOT + "\\Pictures")).put(place("music", ROOT + "\\Music")).put(place("videos", ROOT + "\\Videos"));
        JSONArray drives = new JSONArray()
                .put(new JSONObject().put("path", "C:\\").put("label", "Windows").put("type", "fixed").put("free", 180L << 30).put("total", 476L << 30))
                .put(new JSONObject().put("path", "D:\\").put("label", "Games").put("type", "fixed").put("free", 60L << 30).put("total", 931L << 30));
        return new JSONObject().put("places", places).put("drives", drives).put("write", true).put("open", true);
    }

    private JSONObject list(String folder, String words) throws JSONException {
        JSONArray items = new JSONArray();
        List<String> folders = new ArrayList<>();
        String start = folder.endsWith("\\") ? folder : folder + "\\";
        for (Map.Entry<String, File> entry : files.entrySet()) {
            if (!entry.getKey().startsWith(start)) {
                continue;
            }
            String rest = entry.getKey().substring(start.length());
            int cut = rest.indexOf('\\');
            String name = rest.substring(rest.lastIndexOf('\\') + 1);
            if (words != null && name.toLowerCase(Locale.ROOT).contains(words.toLowerCase(Locale.ROOT)) || words == null && cut < 0) {
                items.put(new JSONObject().put("n", name).put("p", RemotePath.parent(entry.getKey())).put("s", entry.getValue().length())
                        .put("m", BIRTH + items.length() * 3_600_000L));
            } else if (words == null && !folders.contains(rest.substring(0, cut))) {
                folders.add(rest.substring(0, cut));
            }
        }
        for (String name : folders) {
            items.put(new JSONObject().put("n", name).put("d", 1).put("m", BIRTH));
        }
        return new JSONObject().put("items", items);
    }

    private MockResponse thumb(String path, int size) throws IOException, JSONException {
        Bitmap bitmap = null;
        try (InputStream in = assets.open("thumbs/" + RemotePath.name(path) + ".jpg")) {
            bitmap = BitmapFactory.decodeStream(in);
        } catch (IOException e) {
            if (FileKind.of(path) == FileKind.PICTURE) {
                bitmap = BitmapFactory.decodeFile(files.get(path).getPath());
            }
        }
        if (bitmap == null) {
            return refuse(404, "no_thumb");
        }
        float scale = Math.min(1f, (float) size / Math.max(bitmap.getWidth(), bitmap.getHeight()));
        Bitmap small = Bitmap.createScaledBitmap(bitmap, Math.max(1, Math.round(bitmap.getWidth() * scale)),
                Math.max(1, Math.round(bitmap.getHeight() * scale)), true);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        small.compress(Bitmap.CompressFormat.JPEG, 88, out);
        return new MockResponse.Builder().setHeader("Content-Type", "image/jpeg").body(new Buffer().write(out.toByteArray())).build();
    }

    private MockResponse get(File file, RecordedRequest request) throws JSONException {
        if (file == null) {
            return refuse(404, "not_found");
        }
        long size = file.length();
        String tag = "\"" + size + "\"";
        MockResponse.Builder out = new MockResponse.Builder().setHeader("Accept-Ranges", "bytes").setHeader("ETag", tag)
                .setHeader("Content-Type", "application/octet-stream");
        String range = request.getHeaders().get("Range");
        String ends = range == null ? "0-" : range.substring("bytes=".length());
        long from = Long.parseLong(ends.substring(0, ends.indexOf('-')));
        String end = ends.substring(ends.indexOf('-') + 1);
        long to = end.isEmpty() ? size - 1 : Math.min(size - 1, Long.parseLong(end));
        if (from >= size) {
            return out.code(416).setHeader("Content-Range", "bytes */" + size).build();
        }
        long length = to - from + 1;
        out.code(206).setHeader("Content-Range", "bytes " + from + "-" + to + "/" + size);
        return out.body(new MockResponseBody() {
            @Override
            public long getContentLength() {
                return length;
            }

            @Override
            public void writeTo(BufferedSink sink) throws IOException {
                try (RandomAccessFile in = new RandomAccessFile(file, "r")) {
                    in.seek(from);
                    byte[] buffer = new byte[64 << 10];
                    long left = length;
                    while (left > 0) {
                        if (offline) {
                            dropped.incrementAndGet();
                            throw new IOException("Offline");
                        }
                        if (slow) {
                            SystemClock.sleep(20);
                        }
                        int got = in.read(buffer, 0, (int) Math.min(buffer.length, left));
                        sink.write(buffer, 0, got);
                        left -= got;
                    }
                }
            }
        }).build();
    }

    @Override
    public void close() {
        server.close();
    }
}
