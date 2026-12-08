package com.shengqiong.glow;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.view.View;

public final class HomePodGlowView extends View {

    private static final int SAMPLE_SIZE = 20;
    private static final int FIELD_SIZE = 128;
    private static final int FIELD_BLUR_RADIUS = 8;
    private static final int FIELD_BLUR_PASSES = 2;
    private static final float MAX_SPIN_RAD_PER_SEC = 0.62f;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bitmapPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path clip = new Path();

    private int baseColor = 0xFF3A3A3E;
    private int accentColor = 0xFF7D7D86;
    private int deepColor = 0xFF151517;
    private int secondaryColor;
    private int highlightColor;

    private int colorA = 0xFF3A3A3E;
    private int colorB = 0xFF7D7D86;
    private int colorC = 0xFF5A5A64;
    private int colorD = 0xFFBDBDC6;
    private int colorE = 0xFF686874;

    private int[] coverPixels;

    private Bitmap colorField;
    private int averageColor;

    private boolean active;
    private float level;
    private float bass;
    private float treble;
    private float angle;
    private float lastFrameMs;

    public HomePodGlowView(Context context) {
        super(context);
        init();
    }

    public HomePodGlowView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public HomePodGlowView(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        paint.setStyle(Paint.Style.FILL);
        bitmapPaint.setFilterBitmap(true);
        bitmapPaint.setDither(true);
        stroke.setStyle(Paint.Style.STROKE);
        setLayerType(View.LAYER_TYPE_HARDWARE, null);
        rebuildColors();
    }

    public void setPalette(int base, int accent, int deep) {
        setPalette(base, accent, deep, 0, 0);
    }

    public void setPalette(int base, int accent, int deep, int secondary, int highlight) {
        baseColor = base;
        accentColor = accent;
        deepColor = deep;
        secondaryColor = secondary;
        highlightColor = highlight;
        rebuildColors();
        rebuildField();
        invalidate();
    }

    public void setArtwork(Bitmap artwork) {
        if (artwork == null || artwork.isRecycled()) {
            coverPixels = null;
            recycleField();
            invalidate();
            return;
        }
        int size = SAMPLE_SIZE;
        Bitmap small = null;
        try {
            small = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(small);

            int side = Math.min(artwork.getWidth(), artwork.getHeight());
            int left = (artwork.getWidth() - side) / 2;
            int top = (artwork.getHeight() - side) / 2;
            Paint sample = new Paint(Paint.ANTI_ALIAS_FLAG);
            sample.setFilterBitmap(true);
            sample.setDither(true);
            c.drawBitmap(artwork,
                    new Rect(left, top, left + side, top + side),
                    new Rect(0, 0, size, size), sample);
            int[] pixels = new int[size * size];
            small.getPixels(pixels, 0, size, 0, 0, size, size);
            coverPixels = pixels;
            rebuildField();
        } catch (Throwable ignored) {
            coverPixels = null;
            recycleField();
        } finally {
            if (small != null && !small.isRecycled()) {
                small.recycle();
            }
        }
        invalidate();
    }

    public void setLedCount(int count) {

    }

    private void rebuildColors() {
        colorA = baseColor;
        colorB = accentColor;
        colorC = secondaryColor != 0 ? secondaryColor : mix(accentColor, baseColor, 0.50f);
        colorD = highlightColor != 0 ? highlightColor : mix(accentColor, Color.WHITE, 0.58f);
        colorE = mix(baseColor, accentColor, 0.48f);
    }

    private void rebuildField() {
        recycleField();
        if (coverPixels == null || coverPixels.length != SAMPLE_SIZE * SAMPLE_SIZE) {
            return;
        }
        int[] palette = {colorA, colorB, colorC, colorD, colorE};
        long r = 0L;
        long g = 0L;
        long b = 0L;
        for (int c : coverPixels) {
            r += Color.red(c);
            g += Color.green(c);
            b += Color.blue(c);
        }
        int n = coverPixels.length;
        averageColor = Color.rgb((int) (r / n), (int) (g / n), (int) (b / n));

        int[] quantized = new int[n];
        for (int i = 0; i < n; i++) {
            int c = coverPixels[i];
            int nearest = nearestPalette(c, palette);

            int washed = mix(c, nearest, 0.30f);
            washed = mix(washed, averageColor, 0.07f);
            quantized[i] = 0xFF000000 | (washed & 0x00FFFFFF);
        }

        Bitmap samples = null;
        try {
            samples = Bitmap.createBitmap(SAMPLE_SIZE, SAMPLE_SIZE, Bitmap.Config.ARGB_8888);
            samples.setPixels(quantized, 0, SAMPLE_SIZE, 0, 0, SAMPLE_SIZE, SAMPLE_SIZE);

            Bitmap field = Bitmap.createBitmap(FIELD_SIZE, FIELD_SIZE, Bitmap.Config.ARGB_8888);
            Canvas fc = new Canvas(field);
            Paint up = new Paint(Paint.ANTI_ALIAS_FLAG);
            up.setFilterBitmap(true);
            up.setDither(true);
            fc.drawBitmap(samples, null,
                    new Rect(0, 0, FIELD_SIZE, FIELD_SIZE), up);

            int[] fieldPixels = new int[FIELD_SIZE * FIELD_SIZE];
            field.getPixels(fieldPixels, 0, FIELD_SIZE, 0, 0, FIELD_SIZE, FIELD_SIZE);
            blurPixels(fieldPixels, FIELD_SIZE, FIELD_SIZE,
                    FIELD_BLUR_RADIUS, FIELD_BLUR_PASSES);
            field.setPixels(fieldPixels, 0, FIELD_SIZE, 0, 0, FIELD_SIZE, FIELD_SIZE);
            colorField = field;
        } catch (Throwable ignored) {

            colorField = null;
        } finally {
            if (samples != null && !samples.isRecycled()) {
                samples.recycle();
            }
        }
    }

    private static void blurPixels(int[] pixels, int w, int h, int radius, int passes) {
        int[] temp = new int[pixels.length];
        for (int pass = 0; pass < passes; pass++) {
            blurHorizontal(pixels, temp, w, h, radius);
            blurVertical(temp, pixels, w, h, radius);
        }
    }

    private static void blurHorizontal(int[] src, int[] dst, int w, int h, int radius) {
        int div = radius * 2 + 1;
        for (int y = 0; y < h; y++) {
            int row = y * w;
            int sa = 0, sr = 0, sg = 0, sb = 0;
            for (int k = -radius; k <= radius; k++) {
                int c = src[row + clamp(k, 0, w - 1)];
                sa += Color.alpha(c);
                sr += Color.red(c);
                sg += Color.green(c);
                sb += Color.blue(c);
            }
            for (int x = 0; x < w; x++) {
                dst[row + x] = Color.argb(sa / div, sr / div, sg / div, sb / div);
                int out = src[row + clamp(x - radius, 0, w - 1)];
                int in = src[row + clamp(x + radius + 1, 0, w - 1)];
                sa += Color.alpha(in) - Color.alpha(out);
                sr += Color.red(in) - Color.red(out);
                sg += Color.green(in) - Color.green(out);
                sb += Color.blue(in) - Color.blue(out);
            }
        }
    }

    private static void blurVertical(int[] src, int[] dst, int w, int h, int radius) {
        int div = radius * 2 + 1;
        for (int x = 0; x < w; x++) {
            int sa = 0, sr = 0, sg = 0, sb = 0;
            for (int k = -radius; k <= radius; k++) {
                int c = src[clamp(k, 0, h - 1) * w + x];
                sa += Color.alpha(c);
                sr += Color.red(c);
                sg += Color.green(c);
                sb += Color.blue(c);
            }
            for (int y = 0; y < h; y++) {
                dst[y * w + x] = Color.argb(sa / div, sr / div, sg / div, sb / div);
                int out = src[clamp(y - radius, 0, h - 1) * w + x];
                int in = src[clamp(y + radius + 1, 0, h - 1) * w + x];
                sa += Color.alpha(in) - Color.alpha(out);
                sr += Color.red(in) - Color.red(out);
                sg += Color.green(in) - Color.green(out);
                sb += Color.blue(in) - Color.blue(out);
            }
        }
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private static int nearestPalette(int color, int[] palette) {
        int best = palette[0];
        int bestDistance = Integer.MAX_VALUE;
        int cr = Color.red(color);
        int cg = Color.green(color);
        int cb = Color.blue(color);
        for (int candidate : palette) {
            int dr = cr - Color.red(candidate);
            int dg = cg - Color.green(candidate);
            int db = cb - Color.blue(candidate);
            int distance = dr * dr + dg * dg + db * db;
            if (distance < bestDistance) {
                bestDistance = distance;
                best = candidate;
            }
        }
        return best;
    }

    private void recycleField() {
        if (colorField != null && !colorField.isRecycled()) {
            colorField.recycle();
        }
        colorField = null;
    }

    public void setActive(boolean value) {
        if (active == value) {
            return;
        }
        active = value;
        if (active) {
            lastFrameMs = 0;
            postInvalidateOnAnimation();
        } else {
            invalidate();
        }
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        invalidate();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (coverPixels != null && (colorField == null || colorField.isRecycled())) {
            rebuildField();
        }
        lastFrameMs = 0;
        if (active) {
            postInvalidateOnAnimation();
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        recycleField();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) {
            return;
        }

        long now = SystemClock.uptimeMillis();
        float dt = lastFrameMs == 0 ? 16f : Math.min(80f, now - lastFrameMs);
        lastFrameMs = now;

        CastCoordinator c = CastCoordinator.get();
        boolean live = active && c.isActive();
        float targetLevel = live ? c.audioLevel() : 0f;
        float targetBass = live ? c.audioBass() : 0f;
        float targetTreble = live ? c.audioTreble() : 0f;
        level += (targetLevel - level) * (targetLevel > level ? 0.30f : 0.10f);
        bass += (targetBass - bass) * (targetBass > bass ? 0.38f : 0.11f);
        treble += (targetTreble - treble) * (targetTreble > treble ? 0.42f : 0.14f);

        float energy = clamp(level * 0.60f + bass * 0.66f + treble * 0.22f);

        float timbre = clamp(0.50f + treble * 1.10f - bass * 0.55f);
        float spin = 0.045f + 0.36f * energy + 0.20f * timbre;
        spin = Math.min(MAX_SPIN_RAD_PER_SEC, Math.max(0.03f, spin));
        angle += dt * 0.001f * spin;
        if (angle > (float) (Math.PI * 2)) {
            angle -= (float) (Math.PI * 2);
        }

        float radius = Math.min(w, h) / 2f - dp(0.8f);
        if (radius <= 0f) {
            return;
        }
        float cx = w / 2f;
        float cy = h / 2f;

        clip.reset();
        clip.addCircle(cx, cy, radius, Path.Direction.CW);
        int save = canvas.save();
        canvas.clipPath(clip);

        drawScreen(canvas, cx, cy, radius, energy);
        if (colorField != null && !colorField.isRecycled()) {
            drawColorField(canvas, cx, cy, radius, energy);
        }
        drawPaletteVeil(canvas, cx, cy, radius, energy);
        drawSheen(canvas, cx, cy, radius, energy);
        drawVignette(canvas, cx, cy, radius, energy);

        canvas.restoreToCount(save);
        paint.setShader(null);
        bitmapPaint.setAlpha(255);
        stroke.setShader(null);

        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeWidth(dp(1.1f));
        stroke.setColor(withAlpha(Color.WHITE, 30));
        canvas.drawCircle(cx, cy, radius - dp(0.7f), stroke);
        stroke.setStrokeWidth(dp(2.2f));
        stroke.setColor(withAlpha(Color.BLACK, 118));
        canvas.drawCircle(cx, cy, radius, stroke);

        boolean moving = active || level > 0.008f || bass > 0.008f
                || treble > 0.008f || (colorField != null && spin > 0.046f);
        if (moving) {
            postInvalidateOnAnimation();
        }
    }

    private void drawScreen(Canvas canvas, float cx, float cy, float radius, float energy) {
        int screenDeep = mix(deepColor, Color.BLACK, 0.56f - 0.04f * energy);
        int screenMid = mix(deepColor, accentColor, 0.08f + 0.06f * energy);
        paint.setShader(new RadialGradient(
                cx - radius * 0.20f, cy - radius * 0.28f, radius * 1.38f,
                new int[]{
                        mix(screenDeep, Color.WHITE, 0.10f),
                        screenMid,
                        mix(screenDeep, Color.BLACK, 0.45f)
                },
                new float[]{0f, 0.56f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawCircle(cx, cy, radius, paint);

        if (colorField == null || colorField.isRecycled()) {

            float light = radius * (0.75f + 0.08f * energy);
            paint.setShader(new RadialGradient(
                    cx - radius * 0.20f, cy - radius * 0.26f,
                    Math.max(1f, light),
                    new int[]{
                            withAlpha(mix(colorD, Color.WHITE, 0.22f),
                                    18 + (int) (28 * energy)),
                            withAlpha(colorB, 10 + (int) (18 * energy)),
                            withAlpha(deepColor, 0)
                    },
                    new float[]{0f, 0.52f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawCircle(cx, cy, radius, paint);
        }
    }

    private void drawColorField(Canvas canvas, float cx, float cy, float radius, float energy) {

        float pulse = 1.035f + 0.035f * level + 0.020f * bass;
        float half = radius * pulse;
        int alpha = Math.min(255, 238 + (int) (17 * energy));
        bitmapPaint.setFilterBitmap(true);
        bitmapPaint.setDither(true);
        bitmapPaint.setAlpha(alpha);
        canvas.save();
        canvas.translate(cx, cy);
        canvas.rotate((float) Math.toDegrees(angle));
        canvas.drawBitmap(colorField, null,
                new RectF(-half, -half, half, half), bitmapPaint);
        canvas.restore();
    }

    private void drawPaletteVeil(Canvas canvas, float cx, float cy, float radius, float energy) {
        int alpha = 10 + (int) (18 * energy);
        paint.setShader(new LinearGradient(
                cx - radius, cy - radius * 0.65f,
                cx + radius, cy + radius * 0.80f,
                new int[]{
                        withAlpha(colorB, alpha),
                        withAlpha(colorD, alpha * 70 / 100),
                        withAlpha(colorA, 0)
                },
                new float[]{0f, 0.46f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawCircle(cx, cy, radius, paint);
    }

    private void drawSheen(Canvas canvas, float cx, float cy, float radius, float energy) {
        int a = 6 + (int) (10 * energy);
        paint.setShader(new LinearGradient(
                cx - radius * 0.75f, cy - radius,
                cx + radius * 0.55f, cy + radius * 0.72f,
                new int[]{
                        withAlpha(Color.WHITE, a),
                        withAlpha(Color.WHITE, 0),
                        withAlpha(colorD, a * 60 / 100)
                },
                new float[]{0f, 0.52f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawCircle(cx, cy, radius, paint);
    }

    private void drawVignette(Canvas canvas, float cx, float cy, float radius, float energy) {
        int edge = 30 + (int) (22 * energy);
        paint.setShader(new RadialGradient(
                cx, cy, radius,
                new int[]{
                        withAlpha(Color.BLACK, 0),
                        withAlpha(Color.BLACK, 0),
                        withAlpha(Color.BLACK, edge),
                        withAlpha(Color.BLACK, edge * 2)
                },
                new float[]{0f, 0.62f, 0.88f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawCircle(cx, cy, radius, paint);
    }

    private float dp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }

    private static float clamp(float value) {
        return Math.max(0f, Math.min(1f, value));
    }

    private static int mix(int a, int b, float amount) {
        float t = Math.max(0f, Math.min(1f, amount));
        int r = (int) (Color.red(a) * (1f - t) + Color.red(b) * t);
        int g = (int) (Color.green(a) * (1f - t) + Color.green(b) * t);
        int bl = (int) (Color.blue(a) * (1f - t) + Color.blue(b) * t);
        return Color.rgb(r, g, bl);
    }

    private static int withAlpha(int color, int alpha) {
        return (color & 0x00FFFFFF) | (Math.max(0, Math.min(255, alpha)) << 24);
    }
}
