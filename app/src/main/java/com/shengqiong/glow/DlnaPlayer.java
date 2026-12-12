package com.shengqiong.glow;

import android.media.AudioFormat;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.os.SystemClock;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Collections;
import java.util.Map;

public final class DlnaPlayer {

    static final String STATE_STOPPED = "STOPPED";
    static final String STATE_PLAYING = "PLAYING";
    static final String STATE_PAUSED = "PAUSED_PLAYBACK";

    interface Listener {
        void onState(String state);

        void onError(String message);

        void onProgress(long positionMs, long durationMs);
    }

    private static final int TARGET_RATE = 44100;

    private final PcmSink bus;
    private final Listener listener;
    private final Object lock = new Object();

    private Thread worker;
    private boolean running;

    private String pendingUri;
    private Map<String, String> pendingHeaders = Collections.emptyMap();
    private long pendingDurationMs;

    private volatile boolean paused;
    private volatile long seekRequestMs = -1L;
    private volatile String state = STATE_STOPPED;
    private volatile long positionMs;
    private volatile long durationMs;
    private volatile boolean hasSource;
    private volatile boolean atEnd;
    private String lastUri;
    private Map<String, String> lastHeaders = Collections.emptyMap();
    private long lastFallbackDurationMs;

    DlnaPlayer(PcmSink bus, Listener listener) {
        this.bus = bus;
        this.listener = listener;
    }

    void start() {
        synchronized (lock) {
            if (running) {
                return;
            }
            running = true;
            worker = new Thread(this::loop, "dlna-decode");
            worker.start();
        }
    }

    void stop() {
        Thread thread;
        synchronized (lock) {
            running = false;
            pendingUri = null;
            lock.notifyAll();
            thread = worker;
            worker = null;
        }
        if (thread != null) {
            thread.interrupt();
            try {
                thread.join(2000L);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        hasSource = false;
        durationMs = 0L;
        positionMs = 0L;
        setState(STATE_STOPPED);
    }

    void setSource(String uri, Map<String, String> headers, long fallbackDurationMs) {
        if (uri == null || uri.trim().isEmpty()) {
            return;
        }
        synchronized (lock) {
            pendingUri = uri;
            pendingHeaders = headers == null ? Collections.emptyMap() : headers;
            pendingDurationMs = Math.max(0L, fallbackDurationMs);
            lastUri = uri;
            lastHeaders = pendingHeaders;
            lastFallbackDurationMs = pendingDurationMs;
            atEnd = false;
            seekRequestMs = -1L;
            paused = false;
            positionMs = 0L;
            durationMs = Math.max(0L, fallbackDurationMs);
            hasSource = true;
            setState(STATE_PLAYING);
            lock.notifyAll();
            if (!running) {
                start();
            }
        }
    }

    void clearSource() {
        synchronized (lock) {
            pendingUri = null;
            hasSource = false;
            atEnd = false;
            lastUri = null;
            paused = false;
            seekRequestMs = -1L;
            positionMs = 0L;
            durationMs = 0L;
            setState(STATE_STOPPED);
            lock.notifyAll();
        }
    }

    void play() {
        synchronized (lock) {
            if (!hasSource || state.equals(STATE_PLAYING)) {
                return;
            }
            if (atEnd && lastUri != null) {
                atEnd = false;
                pendingUri = lastUri;
                pendingHeaders = lastHeaders;
                pendingDurationMs = lastFallbackDurationMs;
                positionMs = 0L;
                durationMs = Math.max(0L, lastFallbackDurationMs);
            }
            paused = false;
            setState(STATE_PLAYING);
            lock.notifyAll();
        }
    }

    void pause() {
        synchronized (lock) {
            if (!hasSource) {
                return;
            }
            paused = true;
            setState(STATE_PAUSED);
        }
    }

    long position() {
        return positionMs;
    }

    long duration() {
        return durationMs;
    }

    boolean playing() {
        return STATE_PLAYING.equals(state);
    }

    boolean sourceLoaded() {
        return hasSource;
    }

    void togglePause() {
        if (playing()) {
            pause();
        } else {
            play();
        }
    }

    void seekTo(long ms) {
        synchronized (lock) {
            if (!hasSource) {
                return;
            }
            if (atEnd && lastUri != null) {
                atEnd = false;
                pendingUri = lastUri;
                pendingHeaders = lastHeaders;
                pendingDurationMs = lastFallbackDurationMs;
            }
            seekRequestMs = Math.max(0L, ms);
            lock.notifyAll();
        }
    }

    boolean hasSource() {
        return hasSource;
    }

    String getState() {
        return state;
    }

    long getPositionMs() {
        return positionMs;
    }

    long getDurationMs() {
        return durationMs;
    }

    private void setState(String next) {
        if (next == null || next.equals(state)) {
            return;
        }
        state = next;
        Listener l = listener;
        if (l != null) {
            l.onState(next);
        }
    }

    private void loop() {
        while (true) {
            String uri;
            Map<String, String> headers;
            long fallback;
            synchronized (lock) {
                while (running && pendingUri == null) {
                    try {
                        lock.wait();
                    } catch (InterruptedException e) {
                        return;
                    }
                }
                if (!running) {
                    return;
                }
                uri = pendingUri;
                headers = pendingHeaders;
                fallback = pendingDurationMs;
                pendingUri = null;
            }
            try {
                decode(uri, headers, fallback);
            } catch (Throwable e) {
                String message = e.getMessage() == null ? e.toString() : e.getMessage();
                Diag.log("dlna", "解码失败: " + message);
                Listener l = listener;
                if (l != null) {
                    l.onError(message);
                }
            }
            Diag.log("dlna", "音频流结束，位置=" + positionMs + "ms，时长=" + durationMs + "ms");
            synchronized (lock) {
                if (pendingUri == null && running) {
                    paused = false;
                    atEnd = true;
                    setState(STATE_STOPPED);
                    positionMs = 0L;
                }
            }
        }
    }

    private void decode(String uri, Map<String, String> headers, long fallbackDurationMs)
            throws Exception {
        MediaExtractor extractor = new MediaExtractor();
        MediaCodec codec = null;
        try {
            extractor.setDataSource(uri, headers);
            int track = -1;
            MediaFormat format = null;
            for (int i = 0; i < extractor.getTrackCount(); i++) {
                MediaFormat candidate = extractor.getTrackFormat(i);
                String mime = candidate.getString(MediaFormat.KEY_MIME);
                if (mime != null && mime.startsWith("audio/")) {
                    track = i;
                    format = candidate;
                    break;
                }
            }
            if (track < 0 || format == null) {
                throw new IOException("音频流没有可解码的轨道");
            }
            extractor.selectTrack(track);
            String mime = format.getString(MediaFormat.KEY_MIME);
            long trackUs = 0L;
            if (format.containsKey(MediaFormat.KEY_DURATION)) {
                try {
                    trackUs = format.getLong(MediaFormat.KEY_DURATION);
                } catch (Throwable ignored) {
                }
            }
            durationMs = trackUs > 0L ? trackUs / 1000L : Math.max(fallbackDurationMs, 0L);
            Diag.log("dlna", "打开音频流 " + mime + "，时长=" + durationMs + "ms，轨道=" + track);

            try {
                format.setInteger(MediaFormat.KEY_PCM_ENCODING,
                        AudioFormat.ENCODING_PCM_16BIT);
            } catch (Throwable ignored) {
            }
            codec = MediaCodec.createDecoderByType(mime);
            codec.configure(format, null, null, 0);
            codec.start();

            int srcRate = 44100;
            int srcChannels = 2;
            if (format.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                srcRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE);
            }
            if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                srcChannels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
            }

            Resampler resampler = new Resampler(srcRate, Math.max(1, srcChannels));

            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            boolean inputDone = false;
            long basePtsMs = 0L;
            long baseWallMs = SystemClock.elapsedRealtime();
            long lastProgressWall = SystemClock.elapsedRealtime();
            byte[] pcmBytes = new byte[0];

            while (true) {
                synchronized (lock) {
                    if (!running || pendingUri != null) {
                        return;
                    }
                    if (seekRequestMs >= 0L) {
                        long target = seekRequestMs;
                        seekRequestMs = -1L;
                        extractor.seekTo(target * 1000L, MediaExtractor.SEEK_TO_CLOSEST_SYNC);
                        try {
                            codec.flush();
                        } catch (Throwable ignored) {
                            codec.stop();
                            codec.start();
                        }
                        inputDone = false;
                        resampler.reset();
                        positionMs = target;
                        basePtsMs = target;
                        baseWallMs = SystemClock.elapsedRealtime();
                        lastProgressWall = baseWallMs;
                        Diag.log("dlna", "跳转 " + target + "ms");
                    }
                    if (paused) {
                        try {
                            lock.wait(60L);
                        } catch (InterruptedException e) {
                            return;
                        }
                        continue;
                    }
                }

                if (!inputDone) {
                    int inIndex = codec.dequeueInputBuffer(6000L);
                    if (inIndex >= 0) {
                        ByteBuffer buffer = codec.getInputBuffer(inIndex);
                        if (buffer == null) {
                            codec.queueInputBuffer(inIndex, 0, 0, 0L, 0);
                        } else {
                            buffer.clear();
                            int size = extractor.readSampleData(buffer, 0);
                            if (size < 0) {
                                codec.queueInputBuffer(inIndex, 0, 0, 0L,
                                        MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                                inputDone = true;
                            } else {
                                long pts = extractor.getSampleTime();
                                codec.queueInputBuffer(inIndex, 0, size, pts, 0);
                                extractor.advance();
                            }
                        }
                    }
                }

                int outIndex = codec.dequeueOutputBuffer(info, 6000L);
                if (outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    MediaFormat outFormat = codec.getOutputFormat();
                    int rate = outFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE);
                    int channels = outFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
                    resampler = new Resampler(rate, Math.max(1, channels));
                    continue;
                }
                if (outIndex < 0) {
                    if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        return;
                    }
                    continue;
                }
                ByteBuffer out = codec.getOutputBuffer(outIndex);
                int size = info.size;
                if (out != null && size > 0) {
                    out.position(info.offset);
                    out.limit(info.offset + size);
                    if (pcmBytes.length < size) {
                        pcmBytes = new byte[size];
                    }
                    out.get(pcmBytes, 0, size);
                    short[] pcm = new short[size / 2];
                    int n = 0;
                    for (int i = 0; i + 1 < size; i += 2) {
                        int lo = pcmBytes[i] & 0xFF;
                        int hi = pcmBytes[i + 1] & 0xFF;
                        pcm[n++] = (short) ((hi << 8) | lo);
                    }
                    long ptsMs = info.presentationTimeUs / 1000L;
                    if (ptsMs < 0L) {
                        ptsMs = positionMs;
                    }
                    long ahead = (ptsMs - basePtsMs)
                            - (SystemClock.elapsedRealtime() - baseWallMs);
                    if (ahead > 120L) {
                        try {
                            Thread.sleep(Math.min(ahead - 120L, 300L));
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                            return;
                        }
                    } else if (ahead < -3000L) {
                        basePtsMs = ptsMs;
                        baseWallMs = SystemClock.elapsedRealtime();
                    }
                    resampler.feed(pcm, n, bus);
                    positionMs = Math.max(0L, ptsMs - 60L);
                    long now = SystemClock.elapsedRealtime();
                    if (now - lastProgressWall >= 500L) {
                        lastProgressWall = now;
                        Listener l = listener;
                        if (l != null) {
                            l.onProgress(positionMs, durationMs);
                        }
                    }
                }
                boolean end = (info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
                codec.releaseOutputBuffer(outIndex, false);
                if (end) {
                    return;
                }
            }
        } finally {
            if (codec != null) {
                try {
                    codec.stop();
                } catch (Throwable ignored) {
                }
                try {
                    codec.release();
                } catch (Throwable ignored) {
                }
            }
            try {
                extractor.release();
            } catch (Throwable ignored) {
            }
        }
    }

    static final class Resampler {

        private final int srcRate;
        private final int channels;
        private final double step;
        private double cursor;
        private short carryLeft;
        private short carryRight;
        private long consumedFrames;

        Resampler(int srcRate, int channels) {
            this.srcRate = srcRate <= 0 ? TARGET_RATE : srcRate;
            this.channels = Math.max(1, channels);
            this.step = this.srcRate / (double) TARGET_RATE;
        }

        void reset() {
            cursor = 0d;
            consumedFrames = 0L;
            carryLeft = 0;
            carryRight = 0;
        }

        void feed(short[] pcm, int samples, PcmSink bus) {
            int frames = samples / channels;
            if (frames <= 0) {
                return;
            }
            int capacity = (int) (frames / step) + 8;
            short[] out = new short[capacity * 2];
            int outSamples = 0;
            while (outSamples + 2 <= out.length) {
                long index = (long) Math.floor(cursor);
                double frac = cursor - index;
                if (index + 1 >= consumedFrames + frames) {
                    break;
                }
                short l0;
                short r0;
                if (index < consumedFrames) {
                    l0 = carryLeft;
                    r0 = carryRight;
                } else {
                    int i = (int) (index - consumedFrames);
                    l0 = pcm[i * channels];
                    r0 = channels > 1 ? pcm[i * channels + 1] : l0;
                }
                int i1 = (int) (index + 1 - consumedFrames);
                short l1;
                short r1;
                if (i1 >= 0 && i1 < frames) {
                    l1 = pcm[i1 * channels];
                    r1 = channels > 1 ? pcm[i1 * channels + 1] : l1;
                } else {
                    l1 = l0;
                    r1 = r0;
                }
                float w = (float) frac;
                out[outSamples++] = (short) (l0 + (l1 - l0) * w);
                out[outSamples++] = (short) (r0 + (r1 - r0) * w);
                cursor += step;
            }
            carryLeft = pcm[(frames - 1) * channels];
            carryRight = channels > 1 ? pcm[(frames - 1) * channels + 1] : carryLeft;
            consumedFrames += frames;
            if (outSamples > 0) {
                PcmSink sink = bus;
                if (sink != null) {
                    sink.write(out, outSamples);
                }
            }
        }
    }
}
