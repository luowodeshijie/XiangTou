package com.shengqiong.glow.direct;

import android.content.Context;
import android.content.pm.PackageInfo;

import com.shengqiong.glow.CastCoordinator;
import com.shengqiong.glow.Diag;
import com.shengqiong.glow.DeviceScanner;
import com.shengqiong.glow.options.FeatureCatalog;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

final class DirectAudioServer {

    private static final int MAX_JSON_BYTES = 4 * 1024 * 1024;
    private static final int MAX_LINE_BYTES = 8192;

    private static final class Request {
        String method = "";
        String path = "";
        String query = "";
        final Map<String, String> headers = new LinkedHashMap<>();

        String header(String name) {
            String value = headers.get(name.toLowerCase(Locale.US));
            return value == null ? "" : value;
        }
    }

    private final Context context;
    private final AtomicBoolean streamBusy = new AtomicBoolean();
    private volatile ServerSocket socket;
    private volatile Socket streamClient;
    private volatile Thread acceptThread;
    private volatile boolean running;

    DirectAudioServer(Context context) {
        this.context = context.getApplicationContext();
    }

    void start() throws IOException {
        if (running) {
            return;
        }
        ServerSocket next = new ServerSocket(DirectAudioApi.PORT, 12,
                InetAddress.getByName(DirectAudioApi.HOST));
        next.setReuseAddress(true);
        socket = next;
        running = true;
        acceptThread = new Thread(this::acceptLoop, "direct-audio-server");
        acceptThread.start();
    }

    void stop() {
        running = false;
        ServerSocket current = socket;
        socket = null;
        if (current != null) {
            try {
                current.close();
            } catch (IOException ignored) {
            }
        }
        Socket active = streamClient;
        streamClient = null;
        if (active != null) {
            try {
                active.close();
            } catch (IOException ignored) {
            }
        }
        Thread thread = acceptThread;
        acceptThread = null;
        if (thread != null) {
            thread.interrupt();
        }
        streamBusy.set(false);
    }

    private void acceptLoop() {
        while (running) {
            try {
                Socket client = socket.accept();
                Thread handler = new Thread(() -> handle(client),
                        "direct-audio-client");
                handler.start();
            } catch (IOException e) {
                if (running) {
                    Diag.log("direct", "接口 accept 失败: " + e.getMessage());
                }
            }
        }
    }

    private void handle(Socket client) {
        try {
            client.setSoTimeout(120000);
            InputStream input = client.getInputStream();
            OutputStream output = client.getOutputStream();
            Request request = readRequest(input);
            if (request == null) {
                return;
            }
            if ("OPTIONS".equals(request.method)) {
                sendEmpty(output, 204);
                return;
            }
            if ("GET".equals(request.method)) {
                handleGet(request, output);
                return;
            }
            if ("POST".equals(request.method)) {
                handlePost(client, request, input, output);
                return;
            }
            sendJson(output, 405, error("method_not_allowed"));
        } catch (Exception e) {
            Diag.log("direct", "接口连接异常: " + e.getMessage());
        } finally {
            try {
                client.close();
            } catch (IOException ignored) {
            }
        }
    }

    private void handleGet(Request request, OutputStream output) throws IOException {
        String path = request.path;
        if ("/".equals(path) || "/v1/hello".equals(path)
                || "/v1/capabilities".equals(path)) {
            sendJson(output, 200, hello());
            return;
        }
        if ("/v1/state".equals(path)) {
            sendJson(output, 200, state());
            return;
        }
        if ("/v1/options".equals(path)) {
            sendJson(output, 200, FeatureCatalog.toJson(context, true));
            return;
        }
        if ("/v1/events".equals(path)) {
            sendJson(output, 200, events(request.query));
            return;
        }
        sendJson(output, 404, error("not_found"));
    }

    private void handlePost(Socket client, Request request, InputStream input,
                            OutputStream output) throws IOException {
        String path = request.path;
        if ("/v1/metadata".equals(path)) {
            JSONObject body = readJson(input, request);
            if (body == null) {
                sendJson(output, 400, error("invalid_json"));
                return;
            }
            if (!applyMetadata(body)) {
                sendJson(output, 400, error("invalid_metadata"));
                return;
            }
            sendJson(output, 200, ok());
            return;
        }
        if ("/v1/state".equals(path)) {
            JSONObject body = readJson(input, request);
            if (body == null) {
                sendJson(output, 400, error("invalid_json"));
                return;
            }
            DirectAudioBridge.setClientState(
                    body.optBoolean("playing", true),
                    body.optLong("positionMs", 0L),
                    body.optLong("durationMs", 0L));
            sendJson(output, 200, ok());
            return;
        }
        if ("/v1/options".equals(path)) {
            JSONObject body = readJson(input, request);
            if (body == null) {
                sendJson(output, 400, error("invalid_json"));
                return;
            }
            String id = body.optString("id", "");
            Object value = body.opt("value");
            if (id.isEmpty() || value == null) {
                sendJson(output, 400, error("invalid_option"));
                return;
            }
            boolean applied = FeatureCatalog.apply(context, id, value);
            JSONObject result = new JSONObject();
            try {
                result.put("ok", applied);
                result.put("id", id);
                result.put("value", FeatureCatalog.value(context, id));
            } catch (Exception ignored) {
            }
            sendJson(output, applied ? 200 : 400, result);
            return;
        }
        if ("/v1/stop".equals(path)) {
            Socket active = streamClient;
            streamClient = null;
            if (active != null) {
                try {
                    active.close();
                } catch (IOException ignored) {
                }
            }
            DirectAudioBridge.endStream("客户端停止");
            sendJson(output, 200, ok());
            return;
        }
        if ("/v1/stream".equals(path)) {
            handleStream(client, request, input, output);
            return;
        }
        sendJson(output, 404, error("not_found"));
    }

    private void handleStream(Socket client, Request request, InputStream input,
                              OutputStream output) throws IOException {
        String contentType = request.header("content-type");
        if (!contentType.toLowerCase(Locale.US).startsWith("audio/l16")
                && !contentType.toLowerCase(Locale.US).startsWith("audio/pcm")
                && !contentType.toLowerCase(Locale.US).startsWith("application/octet-stream")) {
            sendJson(output, 415, error("unsupported_content_type"));
            return;
        }
        if (!streamBusy.compareAndSet(false, true)) {
            sendJson(output, 409, error("stream_busy"));
            return;
        }
        boolean accepted = DirectAudioBridge.beginStream(
                request.header("x-xiangtou-client"), contentType);
        if (!accepted) {
            streamBusy.set(false);
            sendJson(output, 409, error("stream_busy"));
            return;
        }
        streamClient = client;
        output.write("HTTP/1.1 100 Continue\r\n\r\n"
                .getBytes(StandardCharsets.US_ASCII));
        output.flush();
        try {
            readPcm(input, request);
            DirectAudioBridge.endStream("播放结束");
            sendJson(output, 200, ok());
        } catch (Exception e) {
            DirectAudioBridge.endStream("连接中断");
            Diag.log("direct", "音频流接收失败: " + e.getMessage());
            sendJson(output, 400, error("stream_failed"));
        } finally {
            streamClient = null;
            streamBusy.set(false);
        }
    }

    private JSONObject hello() {
        JSONObject root = new JSONObject();
        try {
            root.put("app", "XiangTou");
            root.put("version", versionName());
            root.put("api", DirectAudioApi.VERSION);
            JSONObject audio = new JSONObject();
            audio.put("format", DirectAudioApi.FORMAT);
            audio.put("sampleRate", DirectAudioApi.SAMPLE_RATE);
            audio.put("channels", DirectAudioApi.CHANNELS);
            audio.put("bytesPerFrame", DirectAudioApi.BYTES_PER_FRAME);
            audio.put("contentType", DirectAudioApi.CONTENT_TYPE);
            root.put("audio", audio);
            JSONArray endpoints = new JSONArray();
            endpoints.put("/v1/hello");
            endpoints.put("/v1/state");
            endpoints.put("/v1/options");
            endpoints.put("/v1/events");
            endpoints.put("/v1/metadata");
            endpoints.put("/v1/stream");
            endpoints.put("/v1/stop");
            root.put("endpoints", endpoints);
            JSONObject capabilities = new JSONObject();
            capabilities.put("airplay2", true);
            capabilities.put("dlna", true);
            capabilities.put("directAudio", true);
            capabilities.put("soundGlow", true);
            capabilities.put("siriControl", true);
            capabilities.put("multiDevice", true);
            capabilities.put("stereoPair", true);
            capabilities.put("panorama", true);
            capabilities.put("perDeviceVolume", true);
            capabilities.put("groupVolumeRule", "max");
            capabilities.put("syncStart", true);
            capabilities.put("requiresAllDevices", true);
            capabilities.put("autoSyncCompensationDefault", false);
            capabilities.put("volumeLinkModes", new JSONArray()
                    .put("native").put("sync").put("offset").put("ratio").put("independent"));
            capabilities.put("latencyModes", new JSONArray()
                    .put("native").put("performance").put("weak").put("ultra"));
            capabilities.put("widget", true);
            capabilities.put("controlCenterTile", true);
            root.put("capabilities", capabilities);
            root.put("direct", DirectAudioBridge.stateJson());
        } catch (Exception ignored) {
        }
        return root;
    }

    private JSONObject state() {
        JSONObject root = new JSONObject();
        try {
            root.put("direct", DirectAudioBridge.stateJson());
            CastCoordinator coordinator = CastCoordinator.get();
            JSONObject cast = new JSONObject();
            cast.put("active", coordinator.isActive());
            cast.put("starting", coordinator.isStarting());
            cast.put("target", coordinator.targetName());
            cast.put("volume", coordinator.volumePercent());
            cast.put("title", coordinator.metaTitle());
            cast.put("artist", coordinator.metaArtist());
            cast.put("album", coordinator.metaAlbum());
            cast.put("durationMs", coordinator.metaDurationMs());
            cast.put("positionMs", coordinator.metaPositionMs());
            List<DeviceScanner.Device> devices = coordinator.activeDevices();
            JSONArray array = new JSONArray();
            for (DeviceScanner.Device device : devices) {
                JSONObject item = new JSONObject();
                item.put("name", device.name);
                item.put("host", device.host);
                item.put("port", device.port);
                array.put(item);
            }
            cast.put("devices", array);
            root.put("cast", cast);
            root.put("options", FeatureCatalog.values(context));
        } catch (Exception ignored) {
        }
        return root;
    }

    private JSONObject events(String query) {
        JSONObject root = new JSONObject();
        long since = 0L;
        if (query != null) {
            for (String part : query.split("&")) {
                String[] pair = part.split("=", 2);
                if (pair.length == 2 && "since".equals(pair[0])) {
                    try {
                        since = Long.parseLong(pair[1]);
                    } catch (Exception ignored) {
                    }
                }
            }
        }
        try {
            root.put("events", DirectAudioBridge.eventsSince(since));
            root.put("next", DirectAudioBridge.nextEventId());
        } catch (Exception ignored) {
        }
        return root;
    }

    private boolean applyMetadata(JSONObject body) {
        String title = body.optString("title", "");
        String artist = body.optString("artist", "");
        String album = body.optString("album", "");
        long duration = body.optLong("durationMs", 0L);
        long position = body.optLong("positionMs", 0L);
        byte[] artwork = null;
        String encoded = body.optString("artworkBase64", "");
        if (!encoded.isEmpty()) {
            try {
                artwork = Base64.getDecoder().decode(encoded);
            } catch (Exception e) {
                return false;
            }
            if (artwork.length > 2 * 1024 * 1024) {
                return false;
            }
        }
        DirectAudioBridge.setMetadata(title, artist, album, duration, position, artwork);
        return true;
    }

    private void readPcm(InputStream input, Request request) throws IOException {
        String transfer = request.header("transfer-encoding").toLowerCase(Locale.US);
        long length = parseLong(request.header("content-length"), -1L);
        byte[] carry = new byte[4];
        int carryLength = 0;
        if (transfer.contains("chunked")) {
            byte[] buffer = new byte[8192];
            while (DirectAudioBridge.streaming()) {
                String line = readLine(input);
                if (line == null) {
                    throw new IOException("missing chunk size");
                }
                int semicolon = line.indexOf(';');
                if (semicolon >= 0) {
                    line = line.substring(0, semicolon);
                }
                long size = parseLong(line.trim(), -1L);
                if (size < 0L) {
                    throw new IOException("invalid chunk size");
                }
                if (size == 0L) {
                    while (true) {
                        String trailer = readLine(input);
                        if (trailer == null || trailer.isEmpty()) {
                            break;
                        }
                    }
                    break;
                }
                long remaining = size;
                while (remaining > 0L && DirectAudioBridge.streaming()) {
                    int read = input.read(buffer, 0,
                            (int) Math.min(buffer.length, remaining));
                    if (read < 0) {
                        throw new IOException("unexpected eof");
                    }
                    carryLength = feedPcm(buffer, read, carry, carryLength);
                    remaining -= read;
                }
                readLine(input);
            }
        } else if (length >= 0L) {
            byte[] buffer = new byte[8192];
            long remaining = length;
            while (remaining > 0L && DirectAudioBridge.streaming()) {
                int read = input.read(buffer, 0,
                        (int) Math.min(buffer.length, remaining));
                if (read < 0) {
                    throw new IOException("unexpected eof");
                }
                carryLength = feedPcm(buffer, read, carry, carryLength);
                remaining -= read;
            }
        } else {
            byte[] buffer = new byte[8192];
            int read;
            while (DirectAudioBridge.streaming()
                    && (read = input.read(buffer)) >= 0) {
                if (read == 0) {
                    continue;
                }
                carryLength = feedPcm(buffer, read, carry, carryLength);
            }
        }
    }

    private int feedPcm(byte[] data, int length, byte[] carry, int carryLength) {
        int total = carryLength + length;
        int usable = total - (total % DirectAudioApi.BYTES_PER_FRAME);
        byte[] merged = new byte[total];
        System.arraycopy(carry, 0, merged, 0, carryLength);
        System.arraycopy(data, 0, merged, carryLength, length);
        if (usable > 0) {
            short[] pcm = new short[usable / 2];
            for (int i = 0; i < usable; i += 2) {
                int lo = merged[i] & 0xFF;
                int hi = merged[i + 1] & 0xFF;
                pcm[i / 2] = (short) ((hi << 8) | lo);
            }
            DirectAudioBridge.write(pcm, pcm.length);
        }
        int remain = total - usable;
        if (remain > 0) {
            System.arraycopy(merged, usable, carry, 0, remain);
        }
        return remain;
    }

    private JSONObject readJson(InputStream input, Request request) throws IOException {
        byte[] data = readBody(input, request, MAX_JSON_BYTES);
        if (data == null) {
            return null;
        }
        try {
            return new JSONObject(new String(data, StandardCharsets.UTF_8));
        } catch (Exception e) {
            return null;
        }
    }

    private byte[] readBody(InputStream input, Request request, int max)
            throws IOException {
        String transfer = request.header("transfer-encoding").toLowerCase(Locale.US);
        long length = parseLong(request.header("content-length"), -1L);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        if (transfer.contains("chunked")) {
            byte[] buffer = new byte[8192];
            while (true) {
                String line = readLine(input);
                if (line == null) {
                    throw new IOException("missing chunk size");
                }
                int semicolon = line.indexOf(';');
                if (semicolon >= 0) {
                    line = line.substring(0, semicolon);
                }
                long size = parseLong(line.trim(), -1L);
                if (size < 0L) {
                    throw new IOException("invalid chunk size");
                }
                if (size == 0L) {
                    while (true) {
                        String trailer = readLine(input);
                        if (trailer == null || trailer.isEmpty()) {
                            break;
                        }
                    }
                    break;
                }
                if (out.size() + size > max) {
                    return null;
                }
                long remaining = size;
                while (remaining > 0L) {
                    int read = input.read(buffer, 0,
                            (int) Math.min(buffer.length, remaining));
                    if (read < 0) {
                        throw new IOException("unexpected eof");
                    }
                    out.write(buffer, 0, read);
                    remaining -= read;
                }
                readLine(input);
            }
        } else if (length >= 0L) {
            if (length > max) {
                return null;
            }
            byte[] buffer = new byte[8192];
            long remaining = length;
            while (remaining > 0L) {
                int read = input.read(buffer, 0,
                        (int) Math.min(buffer.length, remaining));
                if (read < 0) {
                    throw new IOException("unexpected eof");
                }
                out.write(buffer, 0, read);
                remaining -= read;
            }
        } else {
            byte[] buffer = new byte[8192];
            int read;
            while ((read = input.read(buffer)) >= 0) {
                if (read == 0) {
                    continue;
                }
                if (out.size() + read > max) {
                    return null;
                }
                out.write(buffer, 0, read);
            }
        }
        return out.toByteArray();
    }

    private Request readRequest(InputStream input) throws IOException {
        Request request = new Request();
        String line = readLine(input);
        if (line == null || line.isEmpty()) {
            return null;
        }
        String[] parts = line.split(" ", 3);
        if (parts.length < 2) {
            return null;
        }
        request.method = parts[0];
        String target = parts[1];
        int question = target.indexOf('?');
        if (question >= 0) {
            request.path = target.substring(0, question);
            request.query = target.substring(question + 1);
        } else {
            request.path = target;
        }
        while (true) {
            String header = readLine(input);
            if (header == null || header.isEmpty()) {
                break;
            }
            int colon = header.indexOf(':');
            if (colon > 0) {
                request.headers.put(header.substring(0, colon)
                        .trim().toLowerCase(Locale.US),
                        header.substring(colon + 1).trim());
            }
        }
        return request;
    }

    private String readLine(InputStream input) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int value;
        while ((value = input.read()) >= 0) {
            if (value == '\n') {
                break;
            }
            if (value != '\r') {
                out.write(value);
            }
            if (out.size() > MAX_LINE_BYTES) {
                throw new IOException("line too long");
            }
        }
        if (value < 0 && out.size() == 0) {
            return null;
        }
        return new String(out.toByteArray(), StandardCharsets.UTF_8);
    }

    private void sendJson(OutputStream output, int code, JSONObject body)
            throws IOException {
        byte[] data = body.toString().getBytes(StandardCharsets.UTF_8);
        String head = "HTTP/1.1 " + code + " " + reason(code) + "\r\n"
                + "Content-Type: application/json; charset=utf-8\r\n"
                + "Content-Length: " + data.length + "\r\n"
                + "Access-Control-Allow-Origin: *\r\n"
                + "Access-Control-Allow-Headers: Content-Type, X-XiangTou-Client\r\n"
                + "Access-Control-Allow-Methods: GET, POST, OPTIONS\r\n"
                + "Connection: close\r\n\r\n";
        output.write(head.getBytes(StandardCharsets.US_ASCII));
        output.write(data);
        output.flush();
    }

    private void sendEmpty(OutputStream output, int code) throws IOException {
        String head = "HTTP/1.1 " + code + " " + reason(code) + "\r\n"
                + "Access-Control-Allow-Origin: *\r\n"
                + "Access-Control-Allow-Headers: Content-Type, X-XiangTou-Client\r\n"
                + "Access-Control-Allow-Methods: GET, POST, OPTIONS\r\n"
                + "Content-Length: 0\r\n"
                + "Connection: close\r\n\r\n";
        output.write(head.getBytes(StandardCharsets.US_ASCII));
        output.flush();
    }

    private static String reason(int code) {
        if (code == 200) {
            return "OK";
        }
        if (code == 204) {
            return "No Content";
        }
        if (code == 400) {
            return "Bad Request";
        }
        if (code == 405) {
            return "Method Not Allowed";
        }
        if (code == 409) {
            return "Conflict";
        }
        if (code == 415) {
            return "Unsupported Media Type";
        }
        if (code == 404) {
            return "Not Found";
        }
        return "Error";
    }

    private static JSONObject error(String code) {
        JSONObject object = new JSONObject();
        try {
            object.put("ok", false);
            object.put("error", code);
        } catch (Exception ignored) {
        }
        return object;
    }

    private static JSONObject ok() {
        JSONObject object = new JSONObject();
        try {
            object.put("ok", true);
        } catch (Exception ignored) {
        }
        return object;
    }

    private static long parseLong(String text, long fallback) {
        try {
            return Long.parseLong(text.trim());
        } catch (Exception e) {
            return fallback;
        }
    }

    private String versionName() {
        try {
            PackageInfo info = context.getPackageManager()
                    .getPackageInfo(context.getPackageName(), 0);
            return info.versionName;
        } catch (Exception e) {
            return "";
        }
    }
}
