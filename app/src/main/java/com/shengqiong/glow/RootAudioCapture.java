package com.shengqiong.glow;

import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;

import java.io.File;

public final class RootAudioCapture {

    public static final byte[] MAGIC = new byte[]{'A', 'C', 'R', 'P', 1, 0, 0, 0};
    private static final int SAMPLE_RATE = 44100;
    private static volatile boolean running = true;
    private static volatile AudioRecord record;
    private static volatile int parentPid = -1;
    private static volatile long captureStartedAt = 0L;

    private RootAudioCapture() {
    }

    public static void main(String[] args) {
        if (args != null && args.length > 0) {
            try {
                parentPid = Integer.parseInt(args[0]);
            } catch (Throwable ignored) {
            }
        }
        AudioRecord r = null;
        int channels = 2;
        try {

            int[][] configs = new int[][]{
                    {AudioFormat.CHANNEL_IN_STEREO, 2},
                    {AudioFormat.CHANNEL_IN_MONO, 1}
            };
            Throwable lastError = null;
            boolean started = false;
            outer:
            for (int[] config : configs) {

                for (boolean fixedVolume : new boolean[]{true, false}) {
                    try {
                        r = createRecord(config[0], fixedVolume);
                        if (r == null) {
                            continue;
                        }
                        if (r.getState() != AudioRecord.STATE_INITIALIZED) {
                            throw new IllegalStateException("AudioRecord 初始化失败");
                        }
                        r.startRecording();
                        channels = config[1];
                        started = true;
                        break outer;
                    } catch (Throwable e) {
                        lastError = e;
                        releaseQuietly(r);
                        r = null;
                    }
                }
            }
            if (!started || r == null) {
                throw new IllegalStateException("REMOTE_SUBMIX AudioRecord 初始化失败",
                        lastError);
            }
            record = r;
            captureStartedAt = System.currentTimeMillis();
            installShutdownHook();
            startParentWatcher();
            System.err.println("AIRCASR_INFO:capture_started rate=" + SAMPLE_RATE
                    + " channels=" + channels
                    + " parent_pid=" + parentPid);
            System.err.flush();
            System.out.write(MAGIC);
            System.out.flush();

            startStdinWatcher();

            byte[] buffer = new byte[4096];
            byte[] stereo = new byte[buffer.length * 2];
            while (running) {
                int n = r.read(buffer, 0, buffer.length);
                if (n > 0) {
                    if (channels == 2) {
                        System.out.write(buffer, 0, n);
                    } else {
                        int samples = n / 2;
                        int out = 0;
                        for (int i = 0; i < samples; i++) {
                            byte lo = buffer[i * 2];
                            byte hi = buffer[i * 2 + 1];
                            stereo[out++] = lo;
                            stereo[out++] = hi;
                            stereo[out++] = lo;
                            stereo[out++] = hi;
                        }
                        if (out > 0) {
                            System.out.write(stereo, 0, out);
                        }
                    }
                    System.out.flush();
                } else if (n == 0) {

                    try {
                        Thread.sleep(2);
                    } catch (InterruptedException ignored) {
                        Thread.currentThread().interrupt();
                    }
                } else {
                    throw new IllegalStateException("AudioRecord.read 返回 " + n);
                }
            }
        } catch (Throwable t) {
            System.err.println("AIRCASR_ERROR:" + rootErrorMessage(t));
            System.err.flush();
            System.exit(2);
        } finally {
            AudioRecord rec = record;
            record = null;
            releaseQuietly(rec);
        }
    }

    private static AudioRecord createRecord(int channelConfig, boolean fixedVolumeOnly) {
        int min = AudioRecord.getMinBufferSize(
                SAMPLE_RATE,
                channelConfig,
                AudioFormat.ENCODING_PCM_16BIT);
        int bufferSize = min > 0
                ? Math.max(min * 8, 4096)
                : Math.max(SAMPLE_RATE * 4 / 10, 4096);

        AudioFormat format = new AudioFormat.Builder()
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(SAMPLE_RATE)
                .setChannelMask(channelConfig)
                .build();

        if (fixedVolumeOnly) {
            return createFixedVolumeRecord(format, bufferSize);
        }

        Throwable builderError = null;
        try {
            AudioRecord r = new AudioRecord.Builder()
                    .setAudioSource(MediaRecorder.AudioSource.REMOTE_SUBMIX)
                    .setAudioFormat(format)
                    .setBufferSizeInBytes(bufferSize)
                    .build();
            if (r.getState() == AudioRecord.STATE_INITIALIZED) {
                return r;
            }
            releaseQuietly(r);
        } catch (Throwable e) {
            builderError = e;
        }

        try {
            AudioRecord r = new AudioRecord(
                    MediaRecorder.AudioSource.REMOTE_SUBMIX,
                    SAMPLE_RATE,
                    channelConfig,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufferSize);
            if (r.getState() == AudioRecord.STATE_INITIALIZED) {
                return r;
            }
            releaseQuietly(r);
        } catch (Throwable e) {
            if (builderError != null) {
                e.addSuppressed(builderError);
            }
            throw e;
        }
        throw new IllegalStateException("REMOTE_SUBMIX AudioRecord 初始化失败");
    }

    private static AudioRecord createFixedVolumeRecord(AudioFormat format, int bufferSize) {
        try {
            Class<?> attrsClass = Class.forName("android.media.AudioAttributes");
            Class<?> builderClass = Class.forName("android.media.AudioAttributes$Builder");
            Object builder = builderClass.getConstructor().newInstance();
            builderClass.getMethod("setInternalCapturePreset", int.class)
                    .invoke(builder, MediaRecorder.AudioSource.REMOTE_SUBMIX);
            builderClass.getMethod("addTag", String.class)
                    .invoke(builder, "fixedVolume");
            Object attrs = builderClass.getMethod("build").invoke(builder);
            java.lang.reflect.Constructor<AudioRecord> ctor =
                    AudioRecord.class.getConstructor(
                            attrsClass, AudioFormat.class, int.class, int.class);
            AudioRecord r = ctor.newInstance(attrs, format, bufferSize, 0);
            if (r != null && r.getState() == AudioRecord.STATE_INITIALIZED) {
                System.err.println("AIRCASR_INFO:fixed_volume_capture");
                System.err.flush();
                return r;
            }
            releaseQuietly(r);
        } catch (Throwable ignored) {

        }
        return null;
    }

    private static void installShutdownHook() {
        try {
            Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                running = false;
                AudioRecord r = record;
                record = null;
                if (r != null) {
                    try {
                        r.stop();
                    } catch (Throwable ignored) {
                    }
                    try {
                        r.release();
                    } catch (Throwable ignored) {
                    }
                    System.err.println("AIRCASR_INFO:capture_released_on_exit");
                    System.err.flush();
                }
            }, "root-capture-shutdown"));
        } catch (Throwable ignored) {

        }
    }

    private static void startParentWatcher() {
        final int pid = parentPid;
        if (pid <= 0) {
            return;
        }
        Thread watcher = new Thread(() -> {
            boolean seen = false;
            while (running) {
                if (new File("/proc/" + pid).exists()) {
                    seen = true;
                } else if (seen) {
                    System.err.println("AIRCASR_INFO:parent_gone");
                    System.err.flush();
                    running = false;
                    AudioRecord r = record;
                    record = null;
                    if (r != null) {
                        try {
                            r.stop();
                        } catch (Throwable ignored) {
                        }
                        try {
                            r.release();
                        } catch (Throwable ignored) {
                        }
                    }
                    System.exit(0);
                }
                try {
                    Thread.sleep(1000);
                } catch (InterruptedException ignored) {
                    Thread.currentThread().interrupt();
                    return;
                }
            }
        }, "root-capture-parent");
        watcher.setDaemon(true);
        watcher.start();
    }

    private static void startStdinWatcher() {
        Thread watcher = new Thread(() -> {
            try {
                int b = System.in.read();
                if (b < 0) {
                    long age = System.currentTimeMillis() - captureStartedAt;
                    if (age >= 1500L) {
                        System.err.println("AIRCASR_INFO:stdin_eof_stop");
                        System.err.flush();
                        running = false;
                        AudioRecord r = record;
                        record = null;
                        releaseQuietly(r);
                        System.exit(0);
                    }

                    System.err.println("AIRCASR_INFO:stdin_eof_keep_running age=" + age);
                    System.err.flush();
                    return;
                }

            } catch (Throwable ignored) {
            }
            running = false;
            AudioRecord r = record;
            if (r != null) {
                try {
                    r.stop();
                } catch (Throwable ignored) {
                }
            }
        }, "root-capture-stdin");
        watcher.setDaemon(true);
        watcher.start();
    }

    private static void releaseQuietly(AudioRecord r) {
        if (r == null) {
            return;
        }
        try {
            r.stop();
        } catch (Throwable ignored) {
        }
        try {
            r.release();
        } catch (Throwable ignored) {
        }
    }

    private static String rootErrorMessage(Throwable t) {
        String message = t.getMessage();
        if (message == null || message.isEmpty()) {
            message = t.getClass().getSimpleName();
        }
        return message;
    }
}
