package com.shengqiong.glow;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioPlaybackCaptureConfiguration;
import android.media.AudioRecord;
import android.media.AudioTimestamp;
import android.media.MediaRecorder;
import android.media.projection.MediaProjection;

public final class AudioSource {

    public static final int SAMPLE_RATE = 44100;

    private final Context context;
    private final AudioPipeline bus;
    private final boolean internal;
    private final MediaProjection projection;
    private final boolean root;
    private final boolean shizuku;

    private AudioRecord record;
    private RootAudioSource rootSource;
    private ShizukuAudioSource shizukuSource;
    private Thread thread;
    private volatile boolean running;
    private long totalSamples;
    private volatile long captureLatencyMs;
    private long lastCaptureLatencySampleAt;
    private final AudioTimestamp captureTimestamp = new AudioTimestamp();

    public AudioSource(AudioPipeline bus, boolean internal, MediaProjection projection) {
        this(null, bus, internal, projection, false);
    }

    public AudioSource(Context context, AudioPipeline bus, boolean internal,
                       MediaProjection projection, boolean root) {
        this(context, bus, internal, projection, root, false);
    }

    public AudioSource(Context context, AudioPipeline bus, boolean internal,
                       MediaProjection projection, boolean root, boolean shizuku) {
        this.context = context == null ? null : context.getApplicationContext();
        this.bus = bus;
        this.internal = internal;
        this.projection = projection;
        this.root = root;
        this.shizuku = shizuku;
    }

    public void start() throws Exception {
        if (shizuku) {
            if (context == null) {
                throw new IllegalStateException("Shizuku 采集缺少 Context");
            }
            shizukuSource = new ShizukuAudioSource(context, bus);
            shizukuSource.start();
            running = true;
            Diag.log("capture", "Shizuku/ADB 系统混音采集启动");
            return;
        }
        if (root) {
            if (context == null) {
                throw new IllegalStateException("Root 采集缺少 Context");
            }
            rootSource = new RootAudioSource(context, bus);
            rootSource.start();
            running = true;
            Diag.log("capture", "Root 系统混音采集启动");
            return;
        }
        int minBuffer = AudioRecord.getMinBufferSize(
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_STEREO,
                AudioFormat.ENCODING_PCM_16BIT);
        if (minBuffer <= 0) {
            minBuffer = 44100;
        }
        int bufferSize = Math.max(minBuffer * 2, SAMPLE_RATE * 2 * 2 / 2);

        AudioFormat format = new AudioFormat.Builder()
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(SAMPLE_RATE)
                .setChannelMask(AudioFormat.CHANNEL_IN_STEREO)
                .build();

        AudioRecord r;
        if (internal) {
            if (projection == null) {
                throw new IllegalStateException("内部音频需要录屏授权");
            }
            AudioPlaybackCaptureConfiguration config =
                    new AudioPlaybackCaptureConfiguration.Builder(projection)
                            .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
                            .addMatchingUsage(AudioAttributes.USAGE_GAME)
                            .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
                            .addMatchingUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
                            .build();
            r = new AudioRecord.Builder()
                    .setAudioFormat(format)
                    .setBufferSizeInBytes(bufferSize)
                    .setAudioPlaybackCaptureConfig(config)
                    .build();
        } else {
            r = new AudioRecord(MediaRecorder.AudioSource.MIC,
                    SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_STEREO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufferSize);
        }

        if (r.getState() != AudioRecord.STATE_INITIALIZED) {
            r.release();
            throw new IllegalStateException("AudioRecord 初始化失败（设备可能不支持 44.1kHz 立体声采集）");
        }
        record = r;
        running = true;
        r.startRecording();
        Diag.log("capture", (internal ? "内部音频" : "麦克风") + " 采集启动，buffer=" + bufferSize);

        thread = new Thread(this::loop, "audio-capture");
        thread.start();
    }

    private void loop() {
        short[] buffer = new short[1024 * 2];
        while (running) {
            int n;
            try {
                n = record.read(buffer, 0, buffer.length);
            } catch (Exception e) {
                if (running) {
                    Diag.log("capture", "读取失败: " + e.getMessage());
                }
                break;
            }
            if (n > 0) {
                bus.write(buffer, n);
                totalSamples += n;
                sampleCaptureLatency();
            } else if (n < 0) {
                Diag.log("capture", "AudioRecord 错误码 " + n);
                break;
            }
        }
        Diag.log("capture", "采集线程结束，共 " + (totalSamples / 2) + " 帧");
    }

    private void sampleCaptureLatency() {
        long now = System.nanoTime();
        if (now - lastCaptureLatencySampleAt < 500_000_000L) {
            return;
        }
        lastCaptureLatencySampleAt = now;
        AudioRecord r = record;
        if (r == null) {
            return;
        }
        try {
            if (r.getTimestamp(captureTimestamp, AudioTimestamp.TIMEBASE_MONOTONIC)
                    == AudioRecord.SUCCESS) {
                long lagMs = (now - captureTimestamp.nanoTime) / 1_000_000L;

                long framesRead = totalSamples / 2L;
                long unreadFrames = Math.max(0L,
                        captureTimestamp.framePosition - framesRead);
                unreadFrames = Math.min(unreadFrames, 44_100L);
                lagMs += unreadFrames * 1000L / 44_100L;
                if (lagMs >= 0L && lagMs < 800L) {
                    long current = captureLatencyMs;
                    captureLatencyMs = current <= 0L
                            ? lagMs : (current * 3L + lagMs) / 4L;
                    if (current <= 0L) {
                        Diag.log("capture", "AudioRecord 采集侧时延约 "
                                + captureLatencyMs + "ms");
                    }
                }
            }
        } catch (Throwable ignored) {
        }
    }

    long captureLatencyMs() {
        return captureLatencyMs;
    }

    public void stop() {
        running = false;
        ShizukuAudioSource ss = shizukuSource;
        shizukuSource = null;
        if (ss != null) {
            ss.stop();
            thread = null;
            return;
        }
        RootAudioSource rs = rootSource;
        rootSource = null;
        if (rs != null) {
            rs.stop();
            thread = null;
            return;
        }
        if (record != null) {
            try {
                record.stop();
            } catch (Exception ignored) {
            }
            try {
                record.release();
            } catch (Exception ignored) {
            }
            record = null;
        }
        if (thread != null) {
            try {
                thread.join(500);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            thread = null;
        }
    }
}
