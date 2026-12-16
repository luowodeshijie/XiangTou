package com.shengqiong.glow;

final class CaptureGain {

    private static final double TARGET_RMS = 0.16;
    private static final double MIN_RMS = 0.002;
    private static final double MAX_GAIN = 6.0;
    private static final long LOG_INTERVAL_MS = 4000L;

    private double gain = 1.0;
    private long lastLogAt;

    void apply(short[] pcm, int samples) {
        if (pcm == null || samples <= 0) {
            return;
        }
        double sum = 0.0;
        for (int i = 0; i < samples; i++) {
            double v = pcm[i] / 32768.0;
            sum += v * v;
        }
        double rms = Math.sqrt(sum / samples);
        if (rms > MIN_RMS) {
            double desired = TARGET_RMS / rms;
            if (desired < 1.0) {
                desired = 1.0;
            } else if (desired > MAX_GAIN) {
                desired = MAX_GAIN;
            }
            if (desired < gain) {
                gain += (desired - gain) * 0.5;
            } else {
                gain += (desired - gain) * 0.08;
            }
        }
        if (gain <= 1.0001) {
            return;
        }
        for (int i = 0; i < samples; i++) {
            int v = (int) Math.round(pcm[i] * gain);
            if (v > 32767) {
                v = 32767;
            } else if (v < -32768) {
                v = -32768;
            }
            pcm[i] = (short) v;
        }
        long now = System.currentTimeMillis();
        if (now - lastLogAt >= LOG_INTERVAL_MS) {
            lastLogAt = now;
            Diag.log("capture", "系统混音采集增益 " + String.format("%.1f", gain)
                    + "x（输入电平 " + String.format("%.2f", rms) + "）");
        }
    }
}
