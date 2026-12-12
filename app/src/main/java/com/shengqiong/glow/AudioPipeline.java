package com.shengqiong.glow;

import android.os.SystemClock;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

public final class AudioPipeline implements PcmSink {

    public static final int MODE_STEREO = 0;
    public static final int MODE_LEFT = 1;
    public static final int MODE_RIGHT = 2;
    public static final int MODE_FRONT_LEFT = 3;
    public static final int MODE_FRONT_RIGHT = 4;
    public static final int MODE_REAR_LEFT = 5;
    public static final int MODE_REAR_RIGHT = 6;

    private static final double ABS_SILENCE_RMS = 0.0004;
    private static final double REL_SILENCE_RATIO = 0.02;
    private static final long ONE_SIDED_HOLD_MS = 400;
    private static final long BOTH_ACTIVE_RECOVER_MS = 800;

    private static final class Sink {
        final AudioBuffer ring;
        final int mode;
        short[] scratch = new short[0];

        Sink(AudioBuffer ring, int mode) {
            this.ring = ring;
            this.mode = mode;
        }
    }

    public interface Tap {
        void onPcm(short[] data, int samples);
    }

    private final List<Sink> sinks = new CopyOnWriteArrayList<>();
    private volatile Tap tap;

    private long leftQuietSince;
    private long rightQuietSince;
    private long bothActiveSince;
    private long lastChannelLogMs;
    private int fallbackChannel;
    private volatile boolean channelGuardEnabled = true;
    private volatile int channelDelayFrames;
    private short[] channelDelayBuf = new short[0];
    private int channelDelayPos;
    private short[] processed = new short[0];

    private volatile float audioLevel;
    private volatile float audioBass;
    private volatile float audioTreble;
    private float bassState;

    public void setTap(Tap tap) {
        this.tap = tap;
    }

    public void clearTap(Tap tap) {
        if (this.tap == tap) {
            this.tap = null;
        }
    }

    public AudioBuffer addSink(int capacitySamples, int mode) {
        AudioBuffer ring = new AudioBuffer(capacitySamples);
        sinks.add(new Sink(ring, mode));
        return ring;
    }

    public synchronized void clear() {
        sinks.clear();
        leftQuietSince = 0;
        rightQuietSince = 0;
        bothActiveSince = 0;
        fallbackChannel = 0;
        channelDelayBuf = new short[0];
        channelDelayPos = 0;
        processed = new short[0];
        audioLevel = 0f;
        audioBass = 0f;
        audioTreble = 0f;
        bassState = 0f;
    }

    public float level() {
        return audioLevel;
    }

    public float bass() {
        return audioBass;
    }

    public float treble() {
        return audioTreble;
    }

    public void setChannelDelayMs(int delayMs) {
        int frames = Math.min(44100 * 2,
                Math.abs(delayMs) * 44100 / 1000);
        int signedFrames = delayMs < 0 ? -frames : frames;
        synchronized (this) {
            if (channelDelayFrames == signedFrames
                    && channelDelayBuf.length == Math.abs(signedFrames)) {
                return;
            }
            channelDelayFrames = signedFrames;
            channelDelayBuf = new short[0];
            channelDelayPos = 0;
            processed = new short[0];
        }
        if (delayMs != 0) {
            Diag.log("audio", "左右声道时延: " + delayMs + "ms（"
                    + (delayMs > 0 ? "右声道延迟" : "左声道延迟") + "）");
        }
    }

    public void setChannelGuardEnabled(boolean enabled) {
        channelGuardEnabled = enabled;
        if (!enabled) {
            fallbackChannel = 0;
        }
    }

    public void write(short[] src, int samples) {
        if (samples <= 0) {
            return;
        }
        updateLevels(src, samples);
        Tap t = tap;
        if (t != null) {
            try {
                t.onPcm(src, samples);
            } catch (Throwable ignored) {
            }
        }

        if (channelGuardEnabled) {
            updateChannelGuard(src, samples);
        }

        short[] data = applyChannelDelay(src, samples);

        for (Sink sink : sinks) {
            if (sink.mode == MODE_STEREO) {
                sink.ring.write(data, samples);
                continue;
            }
            if (sink.scratch.length < samples) {
                sink.scratch = new short[samples];
            }
            short[] out = sink.scratch;
            for (int i = 0; i + 1 < samples; i += 2) {
                short v;
                if (sink.mode == MODE_LEFT || sink.mode == MODE_RIGHT) {
                    int channel = sink.mode == MODE_LEFT ? 0 : 1;
                    if (fallbackChannel == 1) {
                        channel = 0;
                    } else if (fallbackChannel == 2) {
                        channel = 1;
                    }
                    v = data[i + channel];
                } else {
                    int l = data[i];
                    int r = data[i + 1];
                    switch (sink.mode) {
                        case MODE_FRONT_LEFT:
                            v = clamp16(l + (r * 12 / 100));
                            break;
                        case MODE_FRONT_RIGHT:
                            v = clamp16(r + (l * 12 / 100));
                            break;
                        case MODE_REAR_LEFT:

                            v = clamp16((l * 25 + (l - r) * 55) / 100);
                            break;
                        case MODE_REAR_RIGHT:
                            v = clamp16((r * 25 + (r - l) * 55) / 100);
                            break;
                        default:
                            v = data[i];
                            break;
                    }
                }
                out[i] = v;
                out[i + 1] = v;
            }
            sink.ring.write(out, samples);
        }
    }

    private void updateLevels(short[] src, int samples) {
        int frames = samples / 2;
        if (frames <= 0) {
            return;
        }
        double sum = 0;
        double bassSum = 0;
        double trebleSum = 0;
        float bs = bassState;
        for (int i = 0; i + 1 < samples; i += 2) {
            float mono = (src[i] + src[i + 1]) * 0.5f / 32768f;
            sum += mono * mono;
            bs += 0.018f * (mono - bs);
            bassSum += bs * bs;

            float high = mono - bs;
            trebleSum += high * high;
        }
        bassState = bs;
        float rms = (float) Math.sqrt(sum / frames);
        float bassRms = (float) Math.sqrt(bassSum / frames);
        float trebleRms = (float) Math.sqrt(trebleSum / frames);
        float target = Math.min(1f, rms * 5.5f);
        float targetBass = Math.min(1f, bassRms * 9.0f);
        float targetTreble = Math.min(1f, trebleRms * 7.5f);
        if (target < 0.012f) {
            target = 0f;
        }
        if (targetBass < 0.010f) {
            targetBass = 0f;
        }
        if (targetTreble < 0.010f) {
            targetTreble = 0f;
        }
        float prev = audioLevel;
        audioLevel = target > prev ? target : prev * 0.84f + target * 0.16f;
        float prevBass = audioBass;
        audioBass = targetBass > prevBass
                ? targetBass : prevBass * 0.80f + targetBass * 0.20f;
        float prevTreble = audioTreble;
        audioTreble = targetTreble > prevTreble
                ? targetTreble : prevTreble * 0.72f + targetTreble * 0.28f;
    }

    private synchronized short[] applyChannelDelay(short[] src, int samples) {
        int frames = Math.abs(channelDelayFrames);
        if (frames == 0) {
            return src;
        }
        if (channelDelayBuf.length != frames) {
            channelDelayBuf = new short[frames];
            channelDelayPos = 0;
        }
        if (processed.length < samples) {
            processed = new short[samples];
        }
        boolean delayRight = channelDelayFrames > 0;
        int pos = channelDelayPos;
        for (int i = 0; i + 1 < samples; i += 2) {
            short delayed = channelDelayBuf[pos];
            short left = src[i];
            short right = src[i + 1];
            if (delayRight) {
                processed[i] = left;
                processed[i + 1] = delayed;
                channelDelayBuf[pos] = right;
            } else {
                processed[i] = delayed;
                processed[i + 1] = right;
                channelDelayBuf[pos] = left;
            }
            pos++;
            if (pos >= frames) {
                pos = 0;
            }
        }
        channelDelayPos = pos;
        return processed;
    }

    private static short clamp16(int value) {
        if (value > 32767) {
            return 32767;
        }
        if (value < -32768) {
            return -32768;
        }
        return (short) value;
    }

    private void updateChannelGuard(short[] src, int samples) {
        if (!channelGuardEnabled) {
            fallbackChannel = 0;
            return;
        }
        int frames = samples / 2;
        if (frames <= 0) {
            return;
        }
        double leftSum = 0;
        double rightSum = 0;
        for (int i = 0; i + 1 < samples; i += 2) {
            double l = src[i] / 32768.0;
            double r = src[i + 1] / 32768.0;
            leftSum += l * l;
            rightSum += r * r;
        }
        double leftRms = Math.sqrt(leftSum / frames);
        double rightRms = Math.sqrt(rightSum / frames);
        double peak = Math.max(leftRms, rightRms);
        boolean leftActive = leftRms > ABS_SILENCE_RMS
                && leftRms > peak * REL_SILENCE_RATIO;
        boolean rightActive = rightRms > ABS_SILENCE_RMS
                && rightRms > peak * REL_SILENCE_RATIO;

        long now = SystemClock.uptimeMillis();
        if (!leftActive && rightActive) {
            if (leftQuietSince == 0) {
                leftQuietSince = now;
            }
            rightQuietSince = 0;
            bothActiveSince = 0;
        } else if (leftActive && !rightActive) {
            if (rightQuietSince == 0) {
                rightQuietSince = now;
            }
            leftQuietSince = 0;
            bothActiveSince = 0;
        } else if (leftActive && rightActive) {
            leftQuietSince = 0;
            rightQuietSince = 0;
            if (fallbackChannel != 0) {
                if (bothActiveSince == 0) {
                    bothActiveSince = now;
                } else if (now - bothActiveSince >= BOTH_ACTIVE_RECOVER_MS) {
                    fallbackChannel = 0;
                }
            }
        } else {

            leftQuietSince = 0;
            rightQuietSince = 0;
            bothActiveSince = 0;
        }

        int previous = fallbackChannel;
        if (leftQuietSince != 0 && now - leftQuietSince >= ONE_SIDED_HOLD_MS) {
            fallbackChannel = 2;
        } else if (rightQuietSince != 0 && now - rightQuietSince >= ONE_SIDED_HOLD_MS) {
            fallbackChannel = 1;
        }
        if (fallbackChannel != previous) {
            if (fallbackChannel == 2) {
                Diag.log("audio", "左声道持续静音，临时用右声道复制给两台");
            } else if (fallbackChannel == 1) {
                Diag.log("audio", "右声道持续静音，临时用左声道复制给两台");
            } else {
                Diag.log("audio", "左右声道都恢复，恢复左右分路");
            }
        }
        if (now - lastChannelLogMs >= 2000) {
            lastChannelLogMs = now;
            Diag.log("audio", String.format(java.util.Locale.US,
                    "声道电平 L=%.4f R=%.4f%s",
                    leftRms, rightRms,
                    fallbackChannel == 2 ? " · 用右声道"
                            : fallbackChannel == 1 ? " · 用左声道" : ""));
        }
    }
}
