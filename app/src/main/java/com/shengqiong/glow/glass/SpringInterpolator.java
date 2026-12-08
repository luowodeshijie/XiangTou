package com.shengqiong.glow.glass;

import android.animation.TimeInterpolator;

public final class SpringInterpolator implements TimeInterpolator {
    private final float damping;
    private final float frequency;

    public SpringInterpolator() {
        this(0.52f, 2.1f);
    }

    public SpringInterpolator(float damping, float frequency) {
        this.damping = Math.max(0.12f, Math.min(0.95f, damping));
        this.frequency = Math.max(0.4f, frequency);
    }

    @Override
    public float getInterpolation(float t) {
        if (t <= 0f) return 0f;
        if (t >= 1f) return 1f;
        double omega = frequency * Math.PI * 2.0;
        double z = damping;
        double omegaD = omega * Math.sqrt(1.0 - z * z);
        double envelope = Math.exp(-z * omega * t);
        double value = 1.0 - envelope
                * (Math.cos(omegaD * t) + (z * omega / omegaD) * Math.sin(omegaD * t));
        return (float) value;
    }
}
