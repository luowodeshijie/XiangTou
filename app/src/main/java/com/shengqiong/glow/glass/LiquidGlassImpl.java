package com.shengqiong.glow.glass;

import android.content.res.Resources;
import android.graphics.Canvas;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.os.Build;
import android.view.View;

import com.shengqiong.glow.R;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;

public final class LiquidGlassImpl implements Impl {

    private final View host, target;
    private final RenderNode node;
    private RenderEffect cachedBlurEffect;
    private final int[] tp = new int[2];
    private final int[] hp = new int[2];
    private final RuntimeShader liquidShader;
    private float lastCornerRadius, lastEccentricFactor, lastRefractionHeight, lastRefractionAmount,
            lastContrast, lastWhitePoint, lastChromaMultiplier, lastSigma,
            lastChromaticAberration, lastDepthEffect, lastBlurLevel,
            lastTintRed, lastTintGreen, lastTintBlue, lastTintAlpha, lastDim,
            lastHighlightX, lastHighlightY, lastHighlightStrength;

    private boolean needsUpdate = true;
    private long lastBlurUpdateTime = 0;
    private final Config config;
    private final int padPx;

    private boolean recorded;
    private int lastHostX, lastHostY, lastHostW, lastHostH;
    private int lastTargetX, lastTargetY, lastTargetW, lastTargetH;

    public LiquidGlassImpl(View host, View target, Config config) {
        this.host = host;
        this.target = target;
        this.config = config;
        this.padPx = Math.round(72f * host.getResources().getDisplayMetrics().density);
        this.node = new RenderNode("AndroidLiquidGlassView");
        this.liquidShader = loadAgsl(target.getResources(), R.raw.liquidglass_effect);

        lastCornerRadius = Float.NaN;
        lastEccentricFactor = Float.NaN;
        lastRefractionHeight = Float.NaN;
        lastRefractionAmount = Float.NaN;
        lastContrast = Float.NaN;
        lastWhitePoint = Float.NaN;
        lastChromaMultiplier = Float.NaN;
        lastSigma = Float.NaN;
        lastBlurLevel = Float.NaN;
        lastChromaticAberration = Float.NaN;
        lastDepthEffect = Float.NaN;
        lastTintRed = Float.NaN;
        lastTintGreen = Float.NaN;
        lastTintBlue = Float.NaN;
        lastTintAlpha = Float.NaN;
        lastDim = Float.NaN;
        lastHighlightX = Float.NaN;
        lastHighlightY = Float.NaN;
        lastHighlightStrength = Float.NaN;

        host.post(this::applyRenderEffect);
    }

    @Override
    public void onSizeChanged(int w, int h) {
        node.setPosition(0, 0, w + padPx * 2, h + padPx * 2);
        record();
        applyRenderEffect();
    }

    @Override
    public void onPreDraw() {
        record();

        float cornerRadius = config.CORNER_RADIUS_PX;
        float eccentricFactor = config.ECCENTRIC_FACTOR;
        float refractionHeight = config.REFRACTION_HEIGHT;
        float refractionAmount = config.REFRACTION_OFFSET;
        float contrast = config.CONTRAST;
        float whitePoint = config.WHITE_POINT;
        float chromaMultiplier = config.CHROMA_MULTIPLIER;
        float blurLevel = config.BLUR_RADIUS;
        float chromaticAberration = config.DISPERSION;
        float depthEffect = config.DEPTH_EFFECT;
        float tintRed = config.TINT_COLOR_RED;
        float tintGreen = config.TINT_COLOR_GREEN;
        float tintBlue = config.TINT_COLOR_BLUE;
        float tintAlpha = config.TINT_ALPHA;
        float dim = config.DIM;
        float highlightX = Float.isNaN(lastHighlightX) ? 0f : lastHighlightX;
        float highlightY = Float.isNaN(lastHighlightY) ? 0f : lastHighlightY;
        float highlightStrength = Float.isNaN(lastHighlightStrength) ? 0f : lastHighlightStrength;

        boolean paramsChanged =
                lastCornerRadius != cornerRadius ||
                        lastEccentricFactor != eccentricFactor ||
                        lastRefractionHeight != refractionHeight ||
                        lastRefractionAmount != refractionAmount ||
                        lastContrast != contrast ||
                        lastWhitePoint != whitePoint ||
                        lastChromaMultiplier != chromaMultiplier ||
                        lastBlurLevel != blurLevel ||
                        lastChromaticAberration != chromaticAberration ||
                        lastDepthEffect != depthEffect ||
                        lastTintRed != tintRed ||
                        lastTintGreen != tintGreen ||
                        lastTintBlue != tintBlue ||
                        lastTintAlpha != tintAlpha ||
                        lastDim != dim ||
                        lastHighlightX != highlightX ||
                        lastHighlightY != highlightY ||
                        lastHighlightStrength != highlightStrength ||
                        needsUpdate;

        if (paramsChanged) {
            lastCornerRadius = cornerRadius;
            lastEccentricFactor = eccentricFactor;
            lastRefractionHeight = refractionHeight;
            lastRefractionAmount = refractionAmount;
            lastContrast = contrast;
            lastWhitePoint = whitePoint;
            lastChromaMultiplier = chromaMultiplier;
            lastBlurLevel = blurLevel;
            lastChromaticAberration = chromaticAberration;
            lastDepthEffect = depthEffect;
            lastTintRed = tintRed;
            lastTintGreen = tintGreen;
            lastTintBlue = tintBlue;
            lastTintAlpha = tintAlpha;
            lastDim = dim;
            lastHighlightX = highlightX;
            lastHighlightY = highlightY;
            lastHighlightStrength = highlightStrength;
            needsUpdate = false;
            applyRenderEffect();
        }
    }

    private void record() {
        int w = host.getWidth(), h = host.getHeight();
        if (w == 0 || h == 0) return;

        target.getLocationInWindow(tp);
        host.getLocationInWindow(hp);
        if (recorded
                && hp[0] == lastHostX && hp[1] == lastHostY
                && w == lastHostW && h == lastHostH
                && tp[0] == lastTargetX && tp[1] == lastTargetY
                && target.getWidth() == lastTargetW && target.getHeight() == lastTargetH) {
            return;
        }

        int nodeW = w + padPx * 2;
        int nodeH = h + padPx * 2;
        node.setPosition(0, 0, nodeW, nodeH);
        Canvas rec = node.beginRecording(nodeW, nodeH);
        rec.translate(-(hp[0] - tp[0] - padPx), -(hp[1] - tp[1] - padPx));
        target.draw(rec);
        node.endRecording();

        recorded = true;
        lastHostX = hp[0];
        lastHostY = hp[1];
        lastHostW = w;
        lastHostH = h;
        lastTargetX = tp[0];
        lastTargetY = tp[1];
        lastTargetW = target.getWidth();
        lastTargetH = target.getHeight();
    }

    @Override
    public void draw(Canvas canvas) {
        if (!canvas.isHardwareAccelerated()) return;
        canvas.save();
        canvas.translate(-padPx, -padPx);
        canvas.drawRenderNode(node);
        canvas.restore();
    }

    @Override
    public void forceRecord() {
        recorded = false;
        needsUpdate = true;
    }

    @Override
    public void setHighlight(float x, float y, float strength) {
        lastHighlightX = x;
        lastHighlightY = y;
        lastHighlightStrength = Math.max(0f, Math.min(1f, strength));
        needsUpdate = true;
    }

    private void applyRenderEffect() {
        int width = target.getWidth();
        int height = target.getHeight();
        if (width == 0 || height == 0) return;

        float cornerRadiusPx = config.CORNER_RADIUS_PX;
        float refractionHeight = config.REFRACTION_HEIGHT;
        float refractionAmount = config.REFRACTION_OFFSET;
        float contrast = config.CONTRAST;
        float whitePoint = config.WHITE_POINT;
        float chromaMultiplier = config.CHROMA_MULTIPLIER;
        float blurLevel = Math.max(0f, config.BLUR_RADIUS);
        float chromaticAberration = config.DISPERSION;
        float depthEffect = config.DEPTH_EFFECT;
        float tintRed = config.TINT_COLOR_RED;
        float tintGreen = config.TINT_COLOR_GREEN;
        float tintBlue = config.TINT_COLOR_BLUE;
        float tintAlpha = config.TINT_ALPHA;
        float dim = config.DIM;
        float highlightX = Float.isNaN(lastHighlightX) ? 0f : lastHighlightX;
        float highlightY = Float.isNaN(lastHighlightY) ? 0f : lastHighlightY;
        float highlightStrength = Float.isNaN(lastHighlightStrength) ? 0f : lastHighlightStrength;
        float[] size = new float[]{config.WIDTH, config.HEIGHT};

        float[] offset = new float[]{-padPx, -padPx};
        float[] cornerRadii = new float[]{
                cornerRadiusPx, cornerRadiusPx, cornerRadiusPx, cornerRadiusPx
        };

        RenderEffect contentEffect = null;
        if (blurLevel > 0.01f) {
            long now = System.currentTimeMillis();
            if (cachedBlurEffect == null || Math.abs(blurLevel - lastSigma) > 0.3f || now - lastBlurUpdateTime > 120) {
                try {
                    contentEffect = RenderEffect.createBlurEffect(blurLevel, blurLevel, Shader.TileMode.CLAMP);
                    cachedBlurEffect = contentEffect;
                    lastSigma = blurLevel;
                    lastBlurUpdateTime = now;
                } catch (Exception e) {
                    contentEffect = cachedBlurEffect;
                }
            } else {
                contentEffect = cachedBlurEffect;
            }
        }

        liquidShader.setFloatUniform("size", size);
        liquidShader.setFloatUniform("offset", offset);
        liquidShader.setFloatUniform("cornerRadii", cornerRadii);
        liquidShader.setFloatUniform("refractionHeight", refractionHeight);
        liquidShader.setFloatUniform("refractionAmount", refractionAmount);
        liquidShader.setFloatUniform("depthEffect", depthEffect);
        liquidShader.setFloatUniform("chromaticAberration", chromaticAberration);
        liquidShader.setFloatUniform("contrast", contrast);
        liquidShader.setFloatUniform("whitePoint", whitePoint);
        liquidShader.setFloatUniform("chromaMultiplier", chromaMultiplier);
        liquidShader.setFloatUniform("tintColor", new float[]{tintRed, tintGreen, tintBlue});
        liquidShader.setFloatUniform("tintAlpha", tintAlpha);
        liquidShader.setFloatUniform("dim", dim);
        liquidShader.setFloatUniform("highlightPos", new float[]{highlightX, highlightY});
        liquidShader.setFloatUniform("highlightStrength", highlightStrength);

        RenderEffect shaderEffect = RenderEffect.createRuntimeShaderEffect(liquidShader, "content");
        RenderEffect finalEffect = (contentEffect != null)
                ? RenderEffect.createChainEffect(shaderEffect, contentEffect)
                : shaderEffect;

        node.setRenderEffect(finalEffect);
    }

    private RuntimeShader loadAgsl(Resources resources, int resourceId) {
                String shaderCode = loadRaw(resources, resourceId);
        return new RuntimeShader(shaderCode);
    }

    private String loadRaw(Resources resources, int resourceId) {
        try (InputStream inputStream = resources.openRawResource(resourceId);
             BufferedReader reader = new BufferedReader(new InputStreamReader(inputStream))) {
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) {
                sb.append(line).append('\n');
            }
            return sb.toString();
        } catch (IOException e) {
            throw new RuntimeException("Error loading shader: " + resourceId, e);
        }
    }
}
