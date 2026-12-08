package com.shengqiong.glow;

import android.graphics.Bitmap;
import android.graphics.Color;

final class ArtworkPalette {

    static final class Colors {
        final int base;
        final int accent;
        final int deep;
        final int secondary;
        final int highlight;

        Colors(int base, int accent, int deep) {
            this(base, accent, deep, 0, 0);
        }

        Colors(int base, int accent, int deep, int secondary, int highlight) {
            this.base = base;
            this.accent = accent;
            this.deep = deep;
            this.secondary = secondary;
            this.highlight = highlight;
        }
    }

    private static final int BINS = 12;

    private ArtworkPalette() {
    }

    static Colors from(Bitmap source) {
        if (source == null || source.getWidth() <= 0 || source.getHeight() <= 0) {
            return neutral();
        }
        Bitmap small = null;
        try {
            small = Bitmap.createScaledBitmap(source, 48, 48, true);
            int[] pixels = new int[48 * 48];
            small.getPixels(pixels, 0, 48, 0, 0, 48, 48);

            double[] weights = new double[BINS];
            double[] sumR = new double[BINS];
            double[] sumG = new double[BINS];
            double[] sumB = new double[BINS];

            for (int p : pixels) {
                int a = (p >>> 24) & 0xff;
                if (a < 32) {
                    continue;
                }
                int r = (p >> 16) & 0xff;
                int g = (p >> 8) & 0xff;
                int b = p & 0xff;
                int max = Math.max(r, Math.max(g, b));
                int min = Math.min(r, Math.min(g, b));
                int sat = max - min;
                int lum = (r * 299 + g * 587 + b * 114) / 1000;

                if ((lum < 10 && sat < 12) || (lum > 246 && sat < 10)) {
                    continue;
                }

                float[] hsv = new float[3];
                Color.RGBToHSV(r, g, b, hsv);
                int bin = ((int) (hsv[0] / (360f / BINS))) % BINS;
                if (bin < 0) {
                    bin += BINS;
                }

                double weight = 1.0 + hsv[1] * 3.2;
                if (lum < 35) {
                    weight *= 0.45;
                }
                weights[bin] += weight;
                sumR[bin] += r * weight;
                sumG[bin] += g * weight;
                sumB[bin] += b * weight;
            }

            int first = bestBin(weights, -1, -1, 0f, 1.0);
            if (first < 0) {
                return neutral();
            }
            double maxWeight = Math.max(1.0, weights[first]);

            int second = bestBin(weights, first, -1, 62f, maxWeight * 0.02);
            int third = second >= 0
                    ? bestBin(weights, first, second, 45f, maxWeight * 0.008)
                    : -1;

            int base = colorOf(first, weights, sumR, sumG, sumB, 0.20f);
            int accent;
            int secondary;
            if (second >= 0) {
                accent = colorOf(second, weights, sumR, sumG, sumB, 0.26f);
            } else {

                accent = mix(base, Color.WHITE, 0.55f);
            }
            if (third >= 0) {
                secondary = colorOf(third, weights, sumR, sumG, sumB, 0.26f);
            } else {
                secondary = rotateHue(accent, -38f, 0.04f);
            }

            int highlight = mix(accent, Color.WHITE, 0.58f);
            int deep = mix(base, Color.BLACK, 0.72f);
            return new Colors(base, accent, deep, secondary, highlight);
        } catch (Throwable ignored) {
            return neutral();
        } finally {
            if (small != null && small != source) {
                small.recycle();
            }
        }
    }

    private static int bestBin(double[] weights, int avoid1, int avoid2,
                               float minHueDistance, double minWeight) {
        int best = -1;
        for (int i = 0; i < BINS; i++) {
            if (i == avoid1 || i == avoid2 || weights[i] < minWeight) {
                continue;
            }
            if (avoid1 >= 0 && hueDistance(i, avoid1) < minHueDistance) {
                continue;
            }
            if (avoid2 >= 0 && hueDistance(i, avoid2) < minHueDistance) {
                continue;
            }
            if (best < 0 || weights[i] > weights[best]) {
                best = i;
            }
        }
        return best;
    }

    private static float hueDistance(int a, int b) {
        float distance = Math.abs(a - b) * (360f / BINS);
        return Math.min(distance, 360f - distance);
    }

    private static int colorOf(int bin, double[] weights, double[] sumR,
                               double[] sumG, double[] sumB, float minSat) {
        double w = weights[bin];
        int r = clamp((int) Math.round(sumR[bin] / w));
        int g = clamp((int) Math.round(sumG[bin] / w));
        int b = clamp((int) Math.round(sumB[bin] / w));
        float[] hsv = new float[3];
        Color.RGBToHSV(r, g, b, hsv);
        hsv[1] = Math.max(minSat, Math.min(0.94f, hsv[1] * 1.18f + 0.04f));
        hsv[2] = Math.max(0.50f, Math.min(0.82f, hsv[2] + 0.10f));
        return Color.HSVToColor(hsv);
    }

    private static int rotateHue(int color, float delta, float extraSat) {
        float[] hsv = new float[3];
        Color.colorToHSV(color, hsv);
        hsv[0] = (hsv[0] + delta + 360f) % 360f;
        hsv[1] = Math.min(0.94f, hsv[1] + extraSat);
        hsv[2] = Math.min(0.86f, hsv[2] + 0.10f);
        return Color.HSVToColor(hsv);
    }

    static Colors neutral() {
        return new Colors(0xFF3A3A3E, 0xFF7D7D86, 0xFF151517,
                0xFF4A4A52, 0xFFC9C9D2);
    }

    private static int clamp(int value) {
        return Math.max(0, Math.min(255, value));
    }

    private static int mix(int a, int b, float amount) {
        float t = Math.max(0f, Math.min(1f, amount));
        int r = (int) (Color.red(a) * (1f - t) + Color.red(b) * t);
        int g = (int) (Color.green(a) * (1f - t) + Color.green(b) * t);
        int bl = (int) (Color.blue(a) * (1f - t) + Color.blue(b) * t);
        return Color.rgb(r, g, bl);
    }
}
