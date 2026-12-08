package com.shengqiong.glow;

import com.shengqiong.glow.airplay.AirPlaySession;
import com.shengqiong.glow.airplay.AirPlayPairing;

import kotlin.Unit;
import kotlin.jvm.functions.Function0;

import java.util.Collections;
import java.util.List;

final class ReceiverSession {

    interface Listener {
        void onStreaming(ReceiverSession session);

        void onError(ReceiverSession session, String message);

        void onEnded(ReceiverSession session);

        default void onVolume(ReceiverSession session, int percent) {
        }

        default void onRemoteCommand(ReceiverSession session, int command, long valueMs) {
        }

        default void onLinkRtt(ReceiverSession session, long rttMs) {
        }
    }

    private static final int SAMPLE_RATE = 44100;

    final DeviceScanner.Device device;
    private final AudioBuffer ring;
    private final Listener listener;

    private volatile AirPlaySession audio;
    private volatile AirPlayPairing.Established established;
    private volatile boolean stopped;
    private volatile boolean prepared;
    private volatile boolean ended;
    private volatile long epochNtp;
    private volatile StartGate startGate;
    private volatile int initialVolumePercent = -1;
    private volatile int desiredVolumePercent = 100;
    private volatile boolean muted;
    private volatile String metaTitle;
    private volatile String metaArtist;
    private volatile String metaAlbum;
    private volatile byte[] metaArtwork;
    private volatile long metaDurationMs;
    private volatile long metaPositionMs;
    private volatile boolean metaSet;
    private volatile boolean multiSelectAirPlay = true;
    private volatile boolean groupContainsGroupLeader = false;
    private volatile boolean dmapMetadataEnabled = true;
    private volatile String groupUuid = "";
    private volatile List<String> peerAddresses = Collections.emptyList();
    private volatile long ssrc = -1L;
    private volatile boolean alacCompressionEnabled = true;
    private volatile boolean nativeMode = true;
    private volatile boolean weakNetworkMode;
    private volatile boolean performanceMode;
    private volatile long syncOffsetMs;
    private Thread thread;

    ReceiverSession(DeviceScanner.Device device, AudioBuffer ring, Listener listener) {
        this.device = device;
        this.ring = ring;
        this.listener = listener;
    }

    boolean isStreaming() {
        return audio != null && !stopped && !ended;
    }

    boolean isPrepared() {
        return prepared && !stopped && !ended;
    }

    boolean hasEnded() {
        return ended;
    }

    void prepare() {
        try {
            Diag.log("ap2", "开始 HAP 临时配对 " + device.name
                    + " (" + device.host + ":" + device.port + ")");
            AirPlayPairing.Established est = AirPlayPairing.INSTANCE.connect(
                    device.host, device.port, 12000);
            established = est;
            if (stopped) {
                closeQuietly();
                return;
            }
            prepared = true;
            Diag.log("ap2", "配对成功 " + device.name + "，等待统一开流时钟");
        } catch (Throwable e) {
            ended = true;
            if (e instanceof AirPlayPairing.PinRequired) {
                Diag.log("ap2", device.name + " 要求 PIN 配对: " + e.getMessage());
                listener.onError(this, "HomePod 要求 PIN 配对：请先在 iPhone「家庭」App 里"
                        + "把「扬声器访问」设为「同一网络」或「所有人」，再重试");
                return;
            }
            String msg = e.getMessage();
            if (msg == null || msg.isEmpty()) {
                msg = e.getClass().getSimpleName();
            }
            Diag.log("ap2", device.name + " 配对失败: " + msg);
            listener.onError(this, msg);
            closeQuietly();
        }
    }

    void setInitialVolumePercent(int percent) {
        initialVolumePercent = percent;
        desiredVolumePercent = Math.max(0, Math.min(100, percent));
    }

    boolean isMuted() {
        return muted;
    }

    void setMuted(boolean value) {
        muted = value;
        applyVolume(value ? 0 : desiredVolumePercent);
    }

    void setStartGate(StartGate gate) {
        startGate = gate;
    }

    void setSyncOffsetMs(long offsetMs) {
        syncOffsetMs = offsetMs;
        AirPlaySession s = audio;
        if (s != null) {
            s.setSyncOffsetMs(offsetMs);
        }
    }

    void setMultiSelectAirPlay(boolean enabled) {
        multiSelectAirPlay = enabled;
    }

    void setGroupContainsGroupLeader(boolean enabled) {
        groupContainsGroupLeader = enabled;
    }

    void setDmapMetadataEnabled(boolean enabled) {
        dmapMetadataEnabled = enabled;
    }

    void setGroupUuid(String uuid) {
        groupUuid = uuid == null ? "" : uuid;
    }

    void setPeerAddresses(List<String> addresses) {
        peerAddresses = addresses == null
                ? Collections.emptyList() : Collections.unmodifiableList(addresses);
    }

    void setSsrc(long value) {
        ssrc = value;
    }

    void setAlacCompressionEnabled(boolean enabled) {
        alacCompressionEnabled = enabled;
        AirPlaySession s = audio;
        if (s != null) {
            s.setAlacCompressionEnabled(enabled);
        }
    }

    void setNativeModeEnabled(boolean enabled) {
        nativeMode = enabled;
        AirPlaySession s = audio;
        if (s != null) {
            s.setNativeModeEnabled(enabled);
        }
    }

    void setWeakNetworkEnabled(boolean enabled) {
        weakNetworkMode = enabled;
        AirPlaySession s = audio;
        if (s != null) {
            s.setWeakNetworkEnabled(enabled);
        }
    }

    void setPerformanceModeEnabled(boolean enabled) {
        performanceMode = enabled;
        AirPlaySession s = audio;
        if (s != null) {
            s.setPerformanceModeEnabled(enabled);
        }
    }

    String localIp() {
        AirPlayPairing.Established est = established;
        return est == null ? null : est.getLocalIp();
    }

    void setMetadata(String title, String artist, String album, byte[] artworkJpeg) {
        setMetadata(title, artist, album, artworkJpeg, 0L, 0L);
    }

    void setMetadata(String title, String artist, String album, byte[] artworkJpeg,
                     long durationMs, long positionMs) {
        metaTitle = title;
        metaArtist = artist;
        metaAlbum = album;
        metaArtwork = artworkJpeg;
        metaDurationMs = Math.max(0L, durationMs);
        metaPositionMs = Math.max(0L, positionMs);
        metaSet = true;
        AirPlaySession s = audio;
        if (s != null) {
            s.setMetadata(title, artist, album, artworkJpeg, metaDurationMs, metaPositionMs);
        }
    }

    void setProgress(long positionMs, long durationMs) {
        metaDurationMs = Math.max(0L, durationMs);
        metaPositionMs = Math.max(0L, positionMs);
        AirPlaySession s = audio;
        if (s != null) {
            s.setProgress(metaPositionMs, metaDurationMs);
        }
    }

    void startStreaming(long epochNtp) {
        if (!isPrepared()) {
            return;
        }
        this.epochNtp = epochNtp;
        thread = new Thread(this::stream, "ap2-" + device.name);
        thread.start();
    }

    private void stream() {
        try {
            Function0<Unit> onStreaming = () -> {

                Diag.log("ap2", "已经开始向 " + device.name + " 发送音频");
                listener.onStreaming(this);
                return Unit.INSTANCE;
            };
            AirPlaySession s = new AirPlaySession(
                    device.host,
                    established.getLocalIp(),
                    established.getChannel(),
                    established.getK64(),
                    new RingSource(ring),
                    SAMPLE_RATE,
                    onStreaming,
                    epochNtp,
                    startGate,
                    device.name,
                    groupUuid,
                    peerAddresses,
                    ssrc,
                    (command, valueMs) -> {
                        listener.onRemoteCommand(ReceiverSession.this, command, valueMs);
                    },
                    rttMs -> {
                        listener.onLinkRtt(ReceiverSession.this, rttMs);
                        return Unit.INSTANCE;
                    });
            s.setAlacCompressionEnabled(alacCompressionEnabled);
            s.setNativeModeEnabled(nativeMode);
            s.setWeakNetworkEnabled(weakNetworkMode);
            s.setPerformanceModeEnabled(performanceMode);
            s.setMultiSelectAirPlay(multiSelectAirPlay);
            s.setGroupContainsGroupLeader(groupContainsGroupLeader);
            s.setDmapMetadataEnabled(dmapMetadataEnabled);
            s.setSenderSupportsRelay(device.isHomePod());
            audio = s;
            s.setSyncOffsetMs(syncOffsetMs);
            s.setVolumeListener(db -> {
                int pct = Math.max(0, Math.min(100, Math.round((db + 30f) / 0.3f)));
                desiredVolumePercent = pct;
                if (!muted) {
                    listener.onVolume(this, pct);
                }
                return kotlin.Unit.INSTANCE;
            });
            if (metaSet) {
                s.setMetadata(metaTitle, metaArtist, metaAlbum, metaArtwork,
                        metaDurationMs, metaPositionMs);
            }
            int startVolume = muted ? 0 : initialVolumePercent;
            if (startVolume >= 0) {

                s.setVolumeDb(percentToDb(startVolume));
            }
            s.run();
            Diag.log("ap2", device.name + " 会话结束");
        } catch (Throwable e) {
            String msg = e.getMessage();
            if (msg == null || msg.isEmpty()) {
                msg = e.getClass().getSimpleName();
            }
            Diag.log("ap2", device.name + " 音频失败: " + msg);
            if (!stopped) {
                listener.onError(this, msg);
            }
        } finally {
            audio = null;
            ended = true;
            closeQuietly();
            listener.onEnded(this);
        }
    }

    private static float percentToDb(int percent) {
        return percent <= 0 ? -144f : (-30f + percent * 0.3f);
    }

    void setVolumePercent(int percent) {
        desiredVolumePercent = Math.max(0, Math.min(100, percent));
        if (!muted) {
            applyVolume(desiredVolumePercent);
        }
    }

    private void applyVolume(int percent) {
        AirPlaySession s = audio;
        if (s == null) {
            return;
        }
        float db = percentToDb(percent);
        try {
            s.setVolumeDb(db);
        } catch (Exception e) {
            Diag.log("ap2", "设置音量失败: " + e.getMessage());
        }
    }

    void stop() {
        stopped = true;
        AirPlaySession s = audio;
        if (s != null) {
            try {
                s.requestStop();
            } catch (Exception ignored) {
            }
        }
        closeQuietly();
        Thread t = thread;
        if (t != null) {
            t.interrupt();
        }
    }

    private void closeQuietly() {
        AirPlayPairing.Established est = established;
        established = null;
        if (est != null) {
            try {
                est.getSocket().close();
            } catch (Exception ignored) {
            }
        }
    }

    private static final class RingSource implements AirPlaySession.PcmSource {
        private final AudioBuffer ring;

        RingSource(AudioBuffer ring) {
            this.ring = ring;
        }

        @Override
        public short[] nextInterleaved() {
            if (ring.bufferedFrames() < 352) {
                return null;
            }
            short[] buf = new short[352 * 2];
            ring.read(buf, 352);
            return buf;
        }

        @Override
        public boolean getFinished() {
            return false;
        }

        @Override
        public void discardBuffered() {
            ring.clear();
        }
    }
}
