package com.shengqiong.glow.glass;

import android.content.Context;
import android.graphics.Color;
import android.os.Build;
import android.util.AttributeSet;

import com.shengqiong.glow.R;
import com.shengqiong.glow.ThemeMode;

public class GlassCard extends LiquidGlass {
    private static final float DEFAULT_RADIUS_DP = 24f;

    public GlassCard(Context context) {
        this(context, null);
    }

    public GlassCard(Context context, AttributeSet attrs) {
        super(context, glassConfig(context, attrs), attrs);
        initCard();
    }

    public GlassCard(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, glassConfig(context, attrs), attrs, defStyleAttr);
        initCard();
    }

    private void initCard() {
        setBackgroundResource(R.drawable.bg_light_glass_fallback);
        setClipToOutline(true);
        if (Build.VERSION.SDK_INT < 33) {

            setLayerType(LAYER_TYPE_SOFTWARE, null);
        }
    }

    public void setGlassRadiusDp(float radiusDp) {
        float d = getResources().getDisplayMetrics().density;
        config.CORNER_RADIUS_PX = radiusDp * d;
        updateParameters();
    }

    public void setGlassBlurDp(float blurDp) {
        float d = getResources().getDisplayMetrics().density;
        config.BLUR_RADIUS = Math.max(0.01f, blurDp * d);
        updateParameters();
    }

    public void setGlassTint(int color, float alpha) {
        config.TINT_COLOR_RED = Color.red(color) / 255f;
        config.TINT_COLOR_GREEN = Color.green(color) / 255f;
        config.TINT_COLOR_BLUE = Color.blue(color) / 255f;
        config.TINT_ALPHA = Math.max(0f, Math.min(1f, alpha));
        updateParameters();
    }

    public void setGlassDispersion(float dispersion) {
        config.DISPERSION = Math.max(0f, Math.min(1f, dispersion));
        updateParameters();
    }

    public void setGlassDim(float dim) {
        config.DIM = Math.max(0f, Math.min(0.25f, dim));
        updateParameters();
    }

    public void setGlassRefractionDp(float heightDp, float offsetDp) {
        float d = getResources().getDisplayMetrics().density;
        config.REFRACTION_HEIGHT = Math.max(1f, heightDp * d);
        config.REFRACTION_OFFSET = offsetDp * d;
        updateParameters();
    }

    static boolean isNight(Context context) {
        // 跟随应用内外观选择，而不是只看系统 uiMode；强制深色时玻璃参数也要变深。
        return ThemeMode.isDark(context);
    }

    private static Config glassConfig(Context context, AttributeSet attrs) {
        float d = context.getResources().getDisplayMetrics().density;
        boolean dark = isNight(context);
        Config config = new Config();
        config.configure(new Config.Overrides()
                .contrast(dark ? 0.060f : 0.035f)
                .whitePoint(dark ? 0.018f : 0.006f)
                .chromaMultiplier(dark ? 1.015f : 1.055f)
                .cornerRadius(DEFAULT_RADIUS_DP * d)
                .refractionHeight((dark ? 22f : 24f) * d)
                .refractionOffset((dark ? -64f : -72f) * d)
                .blurRadius((dark ? 7.0f : 6.0f) * d)
                .dispersion(dark ? 0.14f : 0.17f)
                .tintAlpha(dark ? 0.080f : 0.040f)
                .tintColorRed(1f)
                .tintColorGreen(1f)
                .tintColorBlue(1f)
                .dim(dark ? 0.000f : 0.010f)
                .size(0, 0));
        config.DEPTH_EFFECT = dark ? 0.18f : 0.22f;
        return config;
    }
}
