package com.limelight.files;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.TimeUnit;

import okhttp3.ConnectionPool;
import okhttp3.HttpUrl;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Protocol;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okio.BufferedSink;

public final class RemoteFiles {
    public static final int CHUNK = 4 << 20;

    public static final String NO_FILES = "no_files";
    public static final String NOT_PAIRED = "not_paired";
    public static final String NO_PERMISSION = "no_permission";
    public static final String CHANGED = "changed";

    private static final int CONNECT_SECONDS = 5;
    private static final int READ_SECONDS = 25;
    private static final int KEEP_ALIVE_MS = 4500;
    private static final int PIECE = 64 << 10;
    private static final MediaType BYTES = MediaType.parse("application/octet-stream");
    private static final MediaType JSON = MediaType.parse("application/json");

    public static final class Refused extends IOException {
        private static final long serialVersionUID = 1L;

        public final int status;
        public final String code;

        Refused(int status, String code) {
            super("The PC answered " + status + " " + code);
            this.status = status;
            this.code = code;
        }
    }

    public static final class Place {
        public final String kind;
        public final String path;

        Place(String kind, String path) {
            this.kind = kind;
            this.path = path;
        }
    }

    public static final class Drive {
        public final String path;
        public final String label;
        public final String type;
        public final long free;
        public final long total;

        Drive(String path, String label, String type, long free, long total) {
            this.path = path;
            this.label = label;
            this.type = type;
            this.free = free;
            this.total = total;
        }

        public String title() {
            String letter = RemotePath.name(path);
            String name = !label.isEmpty() ? label
                    : type.equals("removable") ? "USB drive"
                    : type.equals("network") ? "Network drive"
                    : type.equals("disc") ? "Disc"
                    : "Local disk";
            return name + " (" + letter + ")";
        }
    }

    public static final class Places {
        public final List<Place> places = new ArrayList<>();
        public final List<Drive> drives = new ArrayList<>();
        public boolean canWrite;
        public boolean canOpen;
    }

    public static final class Listing {
        public final List<FileItem> items = new ArrayList<>();
        public boolean more;
    }

    public static final class Job {
        public final String id;
        public final boolean done;
        public final String error;
        public final long at;
        public final long of;

        Job(JSONObject from) {
            id = from.optString("id");
            done = from.optBoolean("done");
            error = from.optString("error");
            at = from.optLong("at");
            of = from.optLong("of");
        }
    }

    public static final class Received {
        public final long have;
        public final String name;

        Received(JSONObject from) {
            have = from.optLong("have");
            name = from.has("name") ? from.optString("name") : null;
        }
    }

    public static final class Part implements Closeable {
        public final InputStream stream;
        public final long total;
        public final String tag;
        private final Response response;

        Part(Response response, InputStream stream, long total) {
            this.response = response;
            this.stream = stream;
            this.total = total;
            tag = response.header("ETag");
        }

        @Override
        public void close() {
            response.close();
        }
    }

    public interface Progress {
        void onMoved(int bytes) throws IOException;
    }

    private final OkHttpClient client;
    private final HttpUrl base;

    public RemoteFiles(OkHttpClient source, HttpUrl host) {
        base = host.newBuilder().addPathSegment("files").build();
        client = source.newBuilder()
                .connectionPool(new ConnectionPool(4, KEEP_ALIVE_MS, TimeUnit.MILLISECONDS))
                .protocols(Collections.singletonList(Protocol.HTTP_1_1))
                .followRedirects(false)
                .connectTimeout(CONNECT_SECONDS, TimeUnit.SECONDS)
                .readTimeout(READ_SECONDS, TimeUnit.SECONDS)
                .writeTimeout(READ_SECONDS, TimeUnit.SECONDS)
                .build();
    }

    private Request.Builder request(String route, String... query) {
        HttpUrl.Builder url = base.newBuilder().addPathSegment(route);
        for (int i = 0; i < query.length; i += 2) {
            url.addQueryParameter(query[i], query[i + 1]);
        }
        return new Request.Builder().url(url.build());
    }

    private static RequestBody nothing() {
        return RequestBody.create(new byte[0], BYTES);
    }

    private JSONObject ask(Request request) throws IOException {
        try (Response response = client.newCall(request).execute()) {
            String type = response.header("Content-Type", "");
            if (!response.isSuccessful() || !type.startsWith("application/json")) {
                throw refusal(response);
            }
            return new JSONObject(response.body().string());
        } catch (JSONException e) {
            throw new IOException("The PC sent something unreadable", e);
        }
    }

    private static Refused refusal(Response response) throws IOException {
        String type = response.header("Content-Type", "");
        String text = response.body().string();
        if (type.startsWith("application/json")) {
            try {
                return new Refused(response.code(), new JSONObject(text).optString("error", "failed"));
            } catch (JSONException e) {
                return new Refused(response.code(), "failed");
            }
        }
        if (text.contains("status_code=\"401\"")) {
            return new Refused(401, NOT_PAIRED);
        }
        return new Refused(response.code(), response.code() == 404 || response.isSuccessful() ? NO_FILES : "failed");
    }

    public Places places() throws IOException {
        JSONObject from = ask(request("places").build());
        Places out = new Places();
        JSONArray places = from.optJSONArray("places");
        for (int i = 0; places != null && i < places.length(); i++) {
            JSONObject place = places.optJSONObject(i);
            out.places.add(new Place(place.optString("kind"), place.optString("path")));
        }
        JSONArray drives = from.optJSONArray("drives");
        for (int i = 0; drives != null && i < drives.length(); i++) {
            JSONObject drive = drives.optJSONObject(i);
            out.drives.add(new Drive(drive.optString("path"), drive.optString("label"), drive.optString("type"),
                    drive.optLong("free"), drive.optLong("total")));
        }
        out.canWrite = from.optBoolean("write");
        out.canOpen = from.optBoolean("open");
        return out;
    }

    private static Listing listing(JSONObject from, String folder) {
        Listing out = new Listing();
        JSONArray items = from.optJSONArray("items");
        for (int i = 0; items != null && i < items.length(); i++) {
            JSONObject item = items.optJSONObject(i);
            out.items.add(new FileItem(item.optString("p", folder), item.optString("n"), item.optInt("d") == 1,
                    item.optLong("s"), item.optLong("m"), item.optInt("h") == 1, item.optInt("l") == 1,
                    item.optInt("c") == 1));
        }
        out.more = from.optBoolean("more");
        return out;
    }

    public Listing list(String path) throws IOException {
        return listing(ask(request("list", "path", path).build()), path);
    }

    public Listing search(String path, String words) throws IOException {
        return listing(ask(request("search", "path", path, "q", words).build()), path);
    }

    public byte[] thumb(String path, int size) throws IOException {
        Request request = request("thumb", "path", path, "size", Integer.toString(size)).build();
        try (Response response = client.newCall(request).execute()) {
            String type = response.header("Content-Type", "");
            if (!response.isSuccessful() || !type.startsWith("image/")) {
                throw refusal(response);
            }
            return response.body().bytes();
        }
    }

    public Part open(String path, long from, long to, String tag) throws IOException {
        Request.Builder request = request("get", "path", path)
                .header("Accept-Encoding", "identity")
                .header("Range", "bytes=" + from + "-" + (to < 0 ? "" : to));
        if (tag != null) {
            request.header("If-Range", tag);
        }
        Response response = client.newCall(request.build()).execute();
        boolean keep = false;
        try {
            String range = response.header("Content-Range", "");
            long total = number(range.substring(range.lastIndexOf('/') + 1));
            if (response.code() == 416 && total >= 0) {
                keep = true;
                return new Part(response, new ByteArrayInputStream(new byte[0]), total);
            }
            if (!response.isSuccessful() || !"bytes".equals(response.header("Accept-Ranges"))) {
                throw refusal(response);
            }
            if (response.code() == 200) {
                if (from > 0) {
                    throw new Refused(409, CHANGED);
                }
                total = number(response.header("Content-Length"));
            }
            keep = true;
            return new Part(response, response.body().byteStream(), total);
        } finally {
            if (!keep) {
                response.close();
            }
        }
    }

    private static long number(String text) {
        try {
            return Long.parseLong(text);
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    public Received uploaded(String folder, String name, String id, long total) throws IOException {
        return new Received(ask(request("upload", "dir", folder, "name", name, "id", id, "offset", "-1",
                "total", Long.toString(total)).post(nothing()).build()));
    }

    public Received upload(String folder, String name, String id, long offset, long total, long modified,
                           byte[] data, int length, Progress progress) throws IOException {
        RequestBody body = new RequestBody() {
            @Override
            public MediaType contentType() {
                return BYTES;
            }

            @Override
            public long contentLength() {
                return length;
            }

            @Override
            public boolean isOneShot() {
                return true;
            }

            @Override
            public void writeTo(BufferedSink sink) throws IOException {
                for (int at = 0; at < length; at += PIECE) {
                    int size = Math.min(PIECE, length - at);
                    progress.onMoved(size);
                    sink.write(data, at, size);
                    sink.emitCompleteSegments();
                }
            }
        };
        return new Received(ask(request("upload", "dir", folder, "name", name, "id", id,
                "offset", Long.toString(offset), "total", Long.toString(total), "mtime", Long.toString(modified))
                .post(body).build()));
    }

    public void dropUpload(String folder, String id) throws IOException {
        ask(request("upload-cancel", "dir", folder, "id", id).post(nothing()).build());
    }

    public String makeFolder(String path, String name) throws IOException {
        return ask(request("folder", "path", path, "name", name).post(nothing()).build()).optString("path");
    }

    public String rename(String path, String name) throws IOException {
        return ask(request("rename", "path", path, "name", name).post(nothing()).build()).optString("path");
    }

    public void openOnPc(String path) throws IOException {
        ask(request("open", "path", path).post(nothing()).build());
    }

    public Job startJob(String work, List<String> paths, String target) throws IOException {
        try {
            JSONObject wanted = new JSONObject().put("op", work).put("paths", new JSONArray(paths));
            if (target != null) {
                wanted.put("dest", target);
            }
            return new Job(ask(request("job").post(RequestBody.create(wanted.toString(), JSON)).build()));
        } catch (JSONException e) {
            throw new IOException(e);
        }
    }

    public Job job(String id) throws IOException {
        return new Job(ask(request("job", "id", id).build()));
    }

    public void cancelJob(String id) throws IOException {
        ask(request("job-cancel", "id", id).post(nothing()).build());
    }
}
