package com.shengqiong.glow.direct;

import android.content.Context;
import android.os.SystemClock;

import com.shengqiong.glow.Diag;
import com.shengqiong.glow.PcmSink;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicLong;

public final class DirectAudioBridge {

    public static final class Event {
        public final long id;
        public final String type;
        public final long value;

        Event(long id, String type, long value) {
            this.id = id;
            this.type = type;
            this.value = value;
        }
    }

    private static final Object LOCK = new Object();
    private static final AtomicLong EVENT_ID = new AtomicLong();
    private static final CopyOnWriteArrayList<Event> EVENTS = new CopyOnWriteArrayList<>();

    private static volatile DirectAudioServer server;
    private static volatile PcmSink sink;
    private static volatile boolean streaming;
    private static volatile boolean playing;
    private static volatile String client = "";
    private static volatile String contentType = "";
    private static volatile long bytesWritten;
    private static volatile long lastWriteMs;
    private static volatile long positionMs;
    private static volatile long durationMs;
    private static volatile String title = "";
    private static volatile String artist = "";
    private static volatile String album = "";
    private static volatile byte[] artwork;

    private DirectAudioBridge() {
    }

    public static void start(Context context) {
        if (context == null || server != null) {
            return;
        }
        synchronized (LOCK) {
            if (server != null) {
                return;
            }
            DirectAudioServer next = new DirectAudioServer(
                    context.getApplicationContext());
            try {
                next.start();
                server = next;
                Diag.log("direct", "第三方直通接口已监听 "
                        + DirectAudioApi.HOST + ":" + DirectAudioApi.PORT);
            } catch (IOException e) {
                next.stop();
                Diag.log("direct", "第三方直通接口启动失败: " + e.getMessage());
            }
        }
    }

    public static void stop() {
        DirectAudioServer current;
        synchronized (LOCK) {
            current = server;
            server = null;
        }
        if (current != null) {
            current.stop();
        }
        detach();
        endStream("服务停止");
        EVENTS.clear();
    }

    public static void attach(PcmSink target) {
        sink = target;
        Diag.log("direct", "直通音频已接入投送管线");
    }

    public static void detach() {
        sink = null;
    }

    public static boolean serverRunning() {
        return server != null;
    }

    public static boolean attached() {
        return sink != null;
    }

    public static boolean streaming() {
        return streaming;
    }

    public static boolean playing() {
        return streaming && playing;
    }

    public static long positionMs() {
        return positionMs;
    }

    public static long durationMs() {
        return durationMs;
    }

    public static String client() {
        return client;
    }

    public static boolean beginStream(String remote, String type) {
        synchronized (LOCK) {
            if (streaming) {
                return false;
            }
            streaming = true;
            playing = false;
            client = remote == null ? "" : remote;
            contentType = type == null ? "" : type;
            bytesWritten = 0L;
            lastWriteMs = 0L;
            positionMs = 0L;
            durationMs = 0L;
            EVENTS.clear();
            Diag.log("direct", "直通音频连接: " + client + " · " + contentType);
            return true;
        }
    }

    public static void write(short[] pcm, int samples) {
        if (pcm == null || samples <= 0 || !streaming) {
            return;
        }
        PcmSink target = sink;
        if (target == null) {
            return;
        }
        target.write(pcm, samples);
        playing = true;
        bytesWritten += samples * 2L;
        lastWriteMs = SystemClock.elapsedRealtime();
        positionMs += samples * 1000L / DirectAudioApi.SAMPLE_RATE;
    }

    public static void endStream(String reason) {
        synchronized (LOCK) {
            if (!streaming) {
                return;
            }
            streaming = false;
            playing = false;
            Diag.log("direct", "直通音频断开: " + reason + " · " + client
                    + " · " + bytesWritten + "B");
            client = "";
            contentType = "";
        }
    }

    public static void setMetadata(String trackTitle, String trackArtist,
                                   String trackAlbum, long trackDurationMs,
                                   long trackPositionMs, byte[] cover) {
        title = trackTitle == null ? "" : trackTitle;
        artist = trackArtist == null ? "" : trackArtist;
        album = trackAlbum == null ? "" : trackAlbum;
        durationMs = Math.max(0L, trackDurationMs);
        positionMs = Math.max(0L, trackPositionMs);
        artwork = cover == null ? null : cover.clone();
        com.shengqiong.glow.CastCoordinator.get().applyDirectMetadata(
                title, artist, album, artwork, durationMs, positionMs);
    }

    public static void setClientState(boolean isPlaying, long currentPositionMs,
                                      long totalDurationMs) {
        playing = isPlaying;
        positionMs = Math.max(0L, currentPositionMs);
        if (totalDurationMs > 0L) {
            durationMs = totalDurationMs;
        }
    }

    public static void postEvent(String type, long value) {
        long id = EVENT_ID.incrementAndGet();
        EVENTS.add(new Event(id, type, value));
        while (EVENTS.size() > 64) {
            EVENTS.remove(0);
        }
        Diag.log("direct", "遥控事件入队: " + type + " · " + value);
    }

    public static JSONArray eventsSince(long since) {
        JSONArray array = new JSONArray();
        for (Event event : EVENTS) {
            if (event.id <= since) {
                continue;
            }
            JSONObject object = new JSONObject();
            try {
                object.put("id", event.id);
                object.put("type", event.type);
                object.put("value", event.value);
            } catch (Exception ignored) {
            }
            array.put(object);
        }
        return array;
    }

    public static long nextEventId() {
        return EVENT_ID.get() + 1L;
    }

    public static JSONObject stateJson() {
        JSONObject object = new JSONObject();
        try {
            object.put("host", DirectAudioApi.HOST);
            object.put("port", DirectAudioApi.PORT);
            object.put("url", DirectAudioApi.baseUrl());
            object.put("serverRunning", serverRunning());
            object.put("attached", attached());
            object.put("streaming", streaming);
            object.put("playing", playing);
            object.put("client", client);
            object.put("contentType", contentType);
            object.put("bytesWritten", bytesWritten);
            object.put("silenceMs", lastWriteMs <= 0L ? 0L
                    : SystemClock.elapsedRealtime() - lastWriteMs);
            object.put("title", title);
            object.put("artist", artist);
            object.put("album", album);
            object.put("durationMs", durationMs);
            object.put("positionMs", positionMs);
            object.put("eventCursor", EVENT_ID.get());
        } catch (Exception ignored) {
        }
        return object;
    }

    public static List<Event> eventSnapshot() {
        return new ArrayList<>(EVENTS);
    }
}
