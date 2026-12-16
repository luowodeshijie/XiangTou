package com.shengqiong.glow;

import android.app.NotificationManager;
import android.content.ComponentName;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;

import java.io.ByteArrayOutputStream;
import java.util.List;

final class GlowPublisher {

    interface Sink {
        void onMetadata(String title, String artist, String album, byte[] artworkJpeg,
                        long durationMs, long positionMs);

        default void onProgress(long positionMs, long durationMs) {
        }

        default void onPlaybackState(int state) {
        }
    }

    private final Context context;
    private final Sink sink;

    private volatile boolean running;
    private volatile Thread thread;
    private String lastSignature = "";
    private long lastSentMs;
    private long lastPositionMs;
    private boolean loggedNoAccess;

    private volatile MediaController activeController;
    private volatile int activePlaybackState = PlaybackState.STATE_NONE;
    private int lastReportedState = PlaybackState.STATE_NONE;

    GlowPublisher(Context context, Sink sink) {
        this.context = context.getApplicationContext();
        this.sink = sink;
    }

    void start() {
        if (running) {
            return;
        }
        running = true;
        thread = new Thread(this::loop, "shengqiong-now-playing");
        thread.start();
    }

    void stop() {
        running = false;
        Thread t = thread;
        if (t != null) {
            t.interrupt();
        }
        thread = null;
        activeController = null;
        activePlaybackState = PlaybackState.STATE_NONE;
        lastReportedState = PlaybackState.STATE_NONE;
    }

    boolean isPlaying() {
        return activePlaybackState == PlaybackState.STATE_PLAYING;
    }

    boolean hasController() {
        return activeController != null;
    }

    boolean skipToNext() {
        MediaController controller = activeController;
        if (controller == null) {
            return false;
        }
        try {
            controller.getTransportControls().skipToNext();
            Diag.log("nowplaying", "发送下一首");
            return true;
        } catch (Throwable e) {
            Diag.log("nowplaying", "下一首失败: " + e);
            return false;
        }
    }

    boolean skipToPrevious() {
        MediaController controller = activeController;
        if (controller == null) {
            return false;
        }
        try {
            controller.getTransportControls().skipToPrevious();
            Diag.log("nowplaying", "发送上一首");
            return true;
        } catch (Throwable e) {
            Diag.log("nowplaying", "上一首失败: " + e);
            return false;
        }
    }

    boolean togglePlayPause() {
        MediaController controller = activeController;
        if (controller == null) {
            return false;
        }
        try {
            boolean playing = activePlaybackState == PlaybackState.STATE_PLAYING
                    || activePlaybackState == PlaybackState.STATE_BUFFERING;
            if (playing) {
                controller.getTransportControls().pause();
                activePlaybackState = PlaybackState.STATE_PAUSED;
                Diag.log("nowplaying", "发送暂停");
            } else {
                controller.getTransportControls().play();
                activePlaybackState = PlaybackState.STATE_PLAYING;
                Diag.log("nowplaying", "发送播放");
            }
            return true;
        } catch (Throwable e) {
            Diag.log("nowplaying", "播放/暂停失败: " + e);
            return false;
        }
    }

    boolean play() {
        MediaController controller = activeController;
        if (controller == null) {
            return false;
        }
        try {
            controller.getTransportControls().play();
            activePlaybackState = PlaybackState.STATE_PLAYING;
            Diag.log("nowplaying", "发送播放");
            return true;
        } catch (Throwable e) {
            Diag.log("nowplaying", "播放失败: " + e);
            return false;
        }
    }

    boolean pause() {
        MediaController controller = activeController;
        if (controller == null) {
            return false;
        }
        try {
            controller.getTransportControls().pause();
            activePlaybackState = PlaybackState.STATE_PAUSED;
            Diag.log("nowplaying", "发送暂停");
            return true;
        } catch (Throwable e) {
            Diag.log("nowplaying", "暂停失败: " + e);
            return false;
        }
    }

    long currentPositionMs() {
        MediaController controller = activeController;
        if (controller == null) {
            return 0L;
        }
        try {
            MediaMetadata md = controller.getMetadata();
            long durationMs = md == null ? 0L
                    : Math.max(0L, md.getLong(MediaMetadata.METADATA_KEY_DURATION));
            return playbackPosition(controller.getPlaybackState(), durationMs);
        } catch (Throwable e) {
            return 0L;
        }
    }

    boolean seekTo(long positionMs) {
        MediaController controller = activeController;
        if (controller == null) {
            return false;
        }
        try {
            controller.getTransportControls().seekTo(Math.max(0L, positionMs));
            Diag.log("nowplaying", "跳转到 " + Math.max(0L, positionMs) + "ms");
            return true;
        } catch (Throwable e) {
            Diag.log("nowplaying", "跳转失败: " + e);
            return false;
        }
    }

    boolean skipBy(long deltaMs) {
        MediaController controller = activeController;
        if (controller == null) {
            return false;
        }
        try {
            MediaMetadata md = controller.getMetadata();
            long durationMs = md == null ? 0L
                    : Math.max(0L, md.getLong(MediaMetadata.METADATA_KEY_DURATION));
            long target = playbackPosition(controller.getPlaybackState(), durationMs) + deltaMs;
            if (target < 0L) {
                target = 0L;
            }
            if (durationMs > 0L && target > durationMs) {
                target = durationMs;
            }
            controller.getTransportControls().seekTo(target);
            Diag.log("nowplaying", "快进/快退 " + deltaMs + "ms -> " + target + "ms");
            return true;
        } catch (Throwable e) {
            Diag.log("nowplaying", "快进/快退失败: " + e);
            return false;
        }
    }

    private void loop() {
        while (running) {
            try {
                pollNowPlaying();
            } catch (Throwable ignored) {

            }
            try {
                Thread.sleep(1000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
    }

    private boolean pollNowPlaying() {
        NotificationManager nm =
                (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        ComponentName cn = new ComponentName(context, NowPlayingListener.class);
        if (nm == null || !nm.isNotificationListenerAccessGranted(cn)) {
            if (!loggedNoAccess) {
                loggedNoAccess = true;
                Diag.log("nowplaying", "未授予通知使用权，无法读取系统播放器封面");
            }
            return false;
        }
        MediaSessionManager manager =
                (MediaSessionManager) context.getSystemService(Context.MEDIA_SESSION_SERVICE);
        if (manager == null) {
            return false;
        }
        List<MediaController> controllers;
        try {
            controllers = manager.getActiveSessions(cn);
        } catch (Exception e) {
            return false;
        }
        MediaController playingWithArt = null;
        MediaController playingWithoutArt = null;
        MediaController pausedWithArt = null;
        MediaController pausedWithoutArt = null;
        MediaController previous = activeController;
        boolean previousStillActive = false;
        String ownPackage = context.getPackageName();
        for (MediaController c : controllers) {

            if (ownPackage.equals(c.getPackageName())) {
                continue;
            }
            if (sameController(c, previous)) {
                previousStillActive = true;
            }
            PlaybackState ps = c.getPlaybackState();
            boolean playing = ps != null
                    && ps.getState() == PlaybackState.STATE_PLAYING;
            boolean hasArt = false;
            MediaMetadata candidate = c.getMetadata();
            if (candidate != null) {
                hasArt = candidate.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART) != null
                        || candidate.getBitmap(MediaMetadata.METADATA_KEY_ART) != null;
            }
            if (playing) {
                if (playingWithoutArt == null) {
                    playingWithoutArt = c;
                }
                if (hasArt && playingWithArt == null) {
                    playingWithArt = c;
                }
            } else {
                if (pausedWithoutArt == null) {
                    pausedWithoutArt = c;
                }
                if (hasArt && pausedWithArt == null) {
                    pausedWithArt = c;
                }
            }
        }

        MediaController playing = playingWithArt;
        if (playing == null) {
            playing = playingWithoutArt;
        }
        if (playing == null) {
            if (previousStillActive) {
                playing = previous;
            } else {
                playing = pausedWithArt != null ? pausedWithArt : pausedWithoutArt;
            }
        }
        if (playing == null) {
            if (lastReportedState != PlaybackState.STATE_NONE) {
                lastReportedState = PlaybackState.STATE_NONE;
                sink.onPlaybackState(PlaybackState.STATE_NONE);
            }
            activeController = null;
            activePlaybackState = PlaybackState.STATE_NONE;
            return false;
        }
        activeController = playing;
        PlaybackState currentState = playing.getPlaybackState();
        activePlaybackState = currentState != null
                ? currentState.getState() : PlaybackState.STATE_NONE;
        if (activePlaybackState != lastReportedState) {
            lastReportedState = activePlaybackState;
            sink.onPlaybackState(activePlaybackState);
        }
        MediaMetadata md = playing.getMetadata();
        if (md == null) {
            return false;
        }
        long durationMs = Math.max(0L,
                md.getLong(MediaMetadata.METADATA_KEY_DURATION));
        long positionMs = playbackPosition(playing.getPlaybackState(), durationMs);
        String title = md.getString(MediaMetadata.METADATA_KEY_TITLE);
        String artist = md.getString(MediaMetadata.METADATA_KEY_ARTIST);
        String album = md.getString(MediaMetadata.METADATA_KEY_ALBUM);
        Bitmap art = md.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
        if (art == null) {
            art = md.getBitmap(MediaMetadata.METADATA_KEY_ART);
        }
        if (art == null) {
            art = loadArtworkUri(md.getString(MediaMetadata.METADATA_KEY_ALBUM_ART_URI));
        }
        if (art == null) {
            art = loadArtworkUri(md.getString(MediaMetadata.METADATA_KEY_ART_URI));
        }
        boolean hasArt = art != null && art.getWidth() > 0 && art.getHeight() > 0;
        if (!hasArt && title == null && artist == null && album == null) {
            return false;
        }

        String signature = String.valueOf(title) + '\u0001' + artist + '\u0001' + album
                + '\u0001' + durationMs + '\u0001'
                + (hasArt ? art.getWidth() + "x" + art.getHeight()
                + "#" + sampleHash(art) : "no-art");
        long now = System.currentTimeMillis();
        boolean sameTrack = signature.equals(lastSignature) && now - lastSentMs < 8000;
        if (sameTrack) {
            if (Math.abs(positionMs - lastPositionMs) >= 500L) {
                lastPositionMs = positionMs;
                sink.onProgress(positionMs, durationMs);
            }
            return true;
        }
        byte[] jpeg = hasArt ? compress(art) : null;
        sink.onMetadata(title != null ? title : "正在播放",
                artist != null ? artist : "", album != null ? album : "", jpeg,
                durationMs, positionMs);
        lastPositionMs = positionMs;
        if (hasArt) {
            Diag.log("nowplaying", "系统播放器封面 " + (jpeg == null ? 0 : jpeg.length)
                    + "B · " + (title == null ? "?" : title)
                    + " / " + (artist == null ? "?" : artist));
        } else {
            Diag.log("nowplaying", "系统播放器当前歌曲没有封面 · "
                    + (title == null ? "?" : title));
        }
        lastSignature = signature;
        lastSentMs = now;
        return true;
    }

    private static boolean sameController(MediaController a, MediaController b) {
        if (a == null || b == null) {
            return false;
        }
        try {
            return a.getSessionToken().equals(b.getSessionToken());
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static long playbackPosition(PlaybackState state, long durationMs) {
        if (state == null) {
            return 0L;
        }
        long position = state.getPosition();
        if (position < 0L) {
            position = 0L;
        }
        if (state.getState() == PlaybackState.STATE_PLAYING) {
            long updated = state.getLastPositionUpdateTime();
            float speed = state.getPlaybackSpeed();
            if (speed <= 0f) {
                speed = 1f;
            }
            long now = android.os.SystemClock.elapsedRealtime();
            long delta = now - updated;
            if (updated > 0L && delta > 0L && delta < 6L * 60L * 60L * 1000L) {
                position += (long) (delta * speed);
            }
        }
        if (durationMs > 0L && position > durationMs) {
            position = durationMs;
        }
        return Math.max(0L, position);
    }

    private Bitmap loadArtworkUri(String value) {
        if (value == null || value.trim().isEmpty()) {
            return null;
        }
        try (java.io.InputStream in =
                     context.getContentResolver().openInputStream(Uri.parse(value))) {
            return in == null ? null : BitmapFactory.decodeStream(in);
        } catch (Throwable e) {
            return null;
        }
    }

    private static int sampleHash(Bitmap bitmap) {
        int hash = 1;
        int w = bitmap.getWidth();
        int h = bitmap.getHeight();
        for (int i = 0; i < 4; i++) {
            for (int j = 0; j < 4; j++) {
                int x = Math.min(w - 1, Math.max(0, (w - 1) * i / 3));
                int y = Math.min(h - 1, Math.max(0, (h - 1) * j / 3));
                hash = 31 * hash + bitmap.getPixel(x, y);
            }
        }
        return hash;
    }

    private static byte[] compress(Bitmap src) {
        try {
            int max = 1024;
            int w = src.getWidth();
            int h = src.getHeight();
            float scale = Math.min(1f, (float) max / Math.max(w, h));
            Bitmap out = src;
            if (scale < 1f) {
                out = Bitmap.createScaledBitmap(src,
                        Math.max(1, Math.round(w * scale)),
                        Math.max(1, Math.round(h * scale)), true);
            }
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            boolean ok = out.compress(Bitmap.CompressFormat.PNG, 100, bos);
            if (!ok || bos.size() == 0) {
                bos.reset();
                out.compress(Bitmap.CompressFormat.JPEG, 100, bos);
            }
            if (out != src) {
                out.recycle();
            }
            return bos.toByteArray();
        } catch (Throwable e) {
            return null;
        }
    }
}
