package com.shengqiong.glow.glass;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.BlurMaskFilter;
import android.graphics.Color;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewParent;
import android.view.animation.DecelerateInterpolator;
import android.widget.SeekBar;

import com.shengqiong.glow.ThemeMode;

public final class LiquidGlassSeekBar extends SeekBar {

    private static final float TRACK_HEIGHT_DP = 4.5f;
    private static final float THUMB_REST_W_DP = 26f;
    private static final float THUMB_REST_H_DP = 17f;
    private static final float THUMB_PRESS_W_DP = 36f;
    private static final float THUMB_PRESS_H_DP = 24f;

    private final float density;
    private boolean dark;

    private int accentColor;
    private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint thumbPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint thumbStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint thumbHighlight = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF trackRect = new RectF();
    private final RectF fillRect = new RectF();
    private final RectF thumbRect = new RectF();
    private final RectF shadowRect = new RectF();

    private OnSeekBarChangeListener userListener;
    private int stepSize;
    private int lastHapticProgress = Integer.MIN_VALUE;
    private boolean userTouching;
    private boolean thumbless;
    private boolean hapticsEnabled = true;
    private float press;
    private ValueAnimator pressAnimator;

    public LiquidGlassSeekBar(Context context) {
        this(context, null);
    }

    public LiquidGlassSeekBar(Context context, AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public LiquidGlassSeekBar(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        density = getResources().getDisplayMetrics().density;
        dark = ThemeMode.isDark(context);
        accentColor = dark ? 0xFF0A84FF : 0xFF007AFF;

        setWillNotDraw(false);
        setSplitTrack(false);
        setThumbOffset(0);
        // SeekBar 的默认背景/前景可能带系统主题的蓝色 ripple，按下时会在自绘轨道上
        // 出现一块半透明方块；这里彻底清掉，只保留自绘的玻璃轨道和滑块。
        setBackground(null);
        setForeground(null);
        setDefaultFocusHighlightEnabled(false);

        if (getTickMark() != null) {
            setTickMark(null);
        }
        setPadding(0, getPaddingTop(), 0, getPaddingBottom());

        if (getThumb() != null) {
            setThumbTintList(ColorStateList.valueOf(Color.TRANSPARENT));
        }
        if (getProgressDrawable() != null) {
            setProgressTintList(ColorStateList.valueOf(Color.TRANSPARENT));
            setProgressBackgroundTintList(ColorStateList.valueOf(Color.TRANSPARENT));
        }

        setLayerType(View.LAYER_TYPE_SOFTWARE, null);

        trackPaint.setStyle(Paint.Style.FILL);
        fillPaint.setStyle(Paint.Style.FILL);
        thumbPaint.setStyle(Paint.Style.FILL);
        thumbStroke.setStyle(Paint.Style.STROKE);
        thumbStroke.setStrokeWidth(dp(0.9f));
        thumbHighlight.setStyle(Paint.Style.STROKE);
        thumbHighlight.setStrokeWidth(dp(1.15f));
        thumbHighlight.setStrokeCap(Paint.Cap.ROUND);
        shadowPaint.setStyle(Paint.Style.FILL);
        applyThemeToPaints();
    }

    /**
     * 主题切换后 View 不一定重建（系统深浅色、分屏等场景），必须让自绘颜色跟着当前主题走，
     * 否则深色白色滑块留在浅色背景上会变成“透明看不见”。
     */
    private void applyThemeToPaints() {
        shadowPaint.setColor(dark ? 0x66000000 : 0x26000000);
        shadowPaint.setMaskFilter(new BlurMaskFilter(
                dp(dark ? 4.5f : 3.4f), BlurMaskFilter.Blur.NORMAL));
    }

    private boolean syncTheme() {
        boolean nowDark = ThemeMode.isDark(getContext());
        int nowAccent = nowDark ? 0xFF0A84FF : 0xFF007AFF;
        if (nowDark == dark && nowAccent == accentColor) {
            return false;
        }
        dark = nowDark;
        accentColor = nowAccent;
        applyThemeToPaints();
        return true;
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (syncTheme()) {
            invalidate();
        }
    }

    @Override
    protected void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        if (syncTheme()) {
            invalidate();
        }
    }

    public void setStepSize(int step) {
        stepSize = Math.max(0, step);
        int snapped = snap(getProgress());
        if (snapped != getProgress()) {
            super.setProgress(snapped);
        }
        invalidate();
    }

    public int getStepSize() {
        return stepSize;
    }

    public void setThumbless(boolean value) {
        thumbless = value;
        invalidate();
    }

    public boolean isThumbless() {
        return thumbless;
    }

    public void setHapticsEnabled(boolean enabled) {
        hapticsEnabled = enabled;
    }

    @Override
    public void setOnSeekBarChangeListener(OnSeekBarChangeListener listener) {

        userListener = listener;
    }

    @Override
    public synchronized void setProgress(int progress) {
        int value = snap(progress);
        super.setProgress(value);
        lastHapticProgress = value;
        invalidate();
    }

    private int snap(int value) {
        int max = getMax();
        int clamped = Math.max(0, Math.min(max, value));
        if (stepSize <= 1) {
            return clamped;
        }
        int snapped = Math.round(clamped / (float) stepSize) * stepSize;
        return Math.max(0, Math.min(max, snapped));
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (!isEnabled() || thumbless) {
            return false;
        }
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                userTouching = true;
                lastHapticProgress = getProgress();
                setPressed(true);
                animatePress(1f);
                ViewParent parent = getParent();
                if (parent != null) {
                    parent.requestDisallowInterceptTouchEvent(true);
                }
                if (userListener != null) {
                    userListener.onStartTrackingTouch(this);
                }
                updateFromTouch(event.getX());
                return true;
            }
            case MotionEvent.ACTION_MOVE: {
                if (userTouching) {
                    updateFromTouch(event.getX());
                }
                return true;
            }
            case MotionEvent.ACTION_UP: {
                if (userTouching) {
                    updateFromTouch(event.getX());
                    userTouching = false;
                    setPressed(false);
                    animatePress(0f);
                    if (userListener != null) {
                        userListener.onStopTrackingTouch(this);
                    }
                    ViewParent parent = getParent();
                    if (parent != null) {
                        parent.requestDisallowInterceptTouchEvent(false);
                    }
                    performClick();
                }
                return true;
            }
            case MotionEvent.ACTION_CANCEL: {
                if (userTouching && userListener != null) {
                    userListener.onStopTrackingTouch(this);
                }
                userTouching = false;
                setPressed(false);
                animatePress(0f);
                ViewParent parent = getParent();
                if (parent != null) {
                    parent.requestDisallowInterceptTouchEvent(false);
                }
                return true;
            }
            default:
                return true;
        }
    }

    @Override
    public boolean performClick() {
        super.performClick();
        return true;
    }

    private void updateFromTouch(float x) {
        int max = getMax();
        if (max <= 0 || getWidth() <= 0) {
            return;
        }
        float inset = thumbless ? 0f : dp(THUMB_PRESS_W_DP / 2f);
        float left = getPaddingLeft() + inset;
        float right = getWidth() - getPaddingRight() - inset;
        if (right <= left) {
            return;
        }
        float fraction = (x - left) / (right - left);
        fraction = Math.max(0f, Math.min(1f, fraction));
        int raw = Math.round(fraction * max);
        int snapped = snap(raw);
        if (snapped == getProgress()) {
            return;
        }
        super.setProgress(snapped);
        if (userListener != null) {
            userListener.onProgressChanged(this, snapped, true);
        }
        if (hapticsEnabled && snapped != lastHapticProgress) {
            lastHapticProgress = snapped;
            Haptics.tick(this);
        }
        invalidate();
    }

    private void animatePress(float target) {
        if (pressAnimator != null) {
            pressAnimator.cancel();
            pressAnimator = null;
        }
        if (!isAttachedToWindow() || getWidth() == 0) {
            press = target;
            invalidate();
            return;
        }
        pressAnimator = ValueAnimator.ofFloat(press, target);
        pressAnimator.setDuration(target > press ? 170L : 230L);
        pressAnimator.setInterpolator(new DecelerateInterpolator());
        pressAnimator.addUpdateListener(a -> {
            press = (float) a.getAnimatedValue();
            invalidate();
        });
        pressAnimator.start();
    }

    @Override
    protected void onDetachedFromWindow() {
        if (pressAnimator != null) {
            pressAnimator.cancel();
            pressAnimator = null;
        }
        super.onDetachedFromWindow();
    }

    @Override
    protected synchronized void onDraw(Canvas canvas) {
        syncTheme();
        int width = getWidth();
        int height = getHeight();
        if (width <= 0 || height <= 0) {
            return;
        }
        float cy = height / 2f;
        float inset = thumbless ? 0f : dp(THUMB_PRESS_W_DP / 2f);
        float left = getPaddingLeft() + inset;
        float right = width - getPaddingRight() - inset;
        if (right <= left) {
            return;
        }

        float trackH = dp(TRACK_HEIGHT_DP);
        trackRect.set(left, cy - trackH / 2f, right, cy + trackH / 2f);

        trackPaint.setShader(null);
        trackPaint.setColor(dark ? 0x5C787880 : 0x40787880);
        canvas.drawRoundRect(trackRect, trackH / 2f, trackH / 2f, trackPaint);
        trackPaint.setStyle(Paint.Style.STROKE);
        trackPaint.setStrokeWidth(dp(0.75f));
        trackPaint.setColor(dark ? 0x33FFFFFF : 0x26000000);
        canvas.drawRoundRect(trackRect, trackH / 2f, trackH / 2f, trackPaint);
        trackPaint.setStyle(Paint.Style.FILL);

        float fraction = getMax() <= 0 ? 0f : getProgress() / (float) getMax();
        float thumbX = left + fraction * (right - left);
        if (thumbX > left) {
            fillRect.set(left, trackRect.top, Math.max(left + trackH, thumbX), trackRect.bottom);

            fillPaint.setShader(null);
            fillPaint.setColor(accentColor);
            canvas.drawRoundRect(fillRect, trackH / 2f, trackH / 2f, fillPaint);

            fillPaint.setStyle(Paint.Style.STROKE);
            fillPaint.setStrokeWidth(dp(0.7f));
            fillPaint.setColor(0x66FFFFFF);
            float lineRight = Math.max(left + trackH, thumbX);
            canvas.drawLine(left + trackH / 2f, trackRect.top + dp(1.0f),
                    Math.max(left + trackH / 2f, lineRight - trackH / 2f),
                    trackRect.top + dp(1.0f), fillPaint);
            fillPaint.setStyle(Paint.Style.FILL);
        }

        if (!thumbless) {
            drawThumb(canvas, thumbX, cy);
        }
    }

    private void drawThumb(Canvas canvas, float cx, float cy) {
        float p = Math.max(0f, Math.min(1f, press));
        float thumbW = dp(THUMB_REST_W_DP + (THUMB_PRESS_W_DP - THUMB_REST_W_DP) * p);
        float thumbH = dp(THUMB_REST_H_DP + (THUMB_PRESS_H_DP - THUMB_REST_H_DP) * p);
        float radius = thumbH / 2f;
        thumbRect.set(cx - thumbW / 2f, cy - thumbH / 2f,
                cx + thumbW / 2f, cy + thumbH / 2f);

        shadowRect.set(thumbRect);
        shadowRect.offset(0f, dp(2.0f));
        shadowPaint.setAlpha(255);
        canvas.drawRoundRect(shadowRect, radius, radius, shadowPaint);

        int[] thumbColors = dark
                ? new int[]{0xFFFFFFFF, 0xF2F8FCFF, 0xC9DDEEFF}
                : new int[]{0xFFFFFFFF, 0xF7FAFFFF, 0xDDE8F5FF};
        thumbPaint.setShader(new LinearGradient(0f, thumbRect.top, 0f, thumbRect.bottom,
                thumbColors, null, Shader.TileMode.CLAMP));
        thumbPaint.setAlpha(255);
        canvas.drawRoundRect(thumbRect, radius, radius, thumbPaint);
        thumbPaint.setShader(null);

        thumbStroke.setColor(dark ? 0xE6FFFFFF : 0x30000000);
        canvas.drawRoundRect(thumbRect, radius, radius, thumbStroke);

        thumbRect.inset(dp(1.2f), dp(1.2f));
        thumbStroke.setStrokeWidth(dp(0.7f));
        thumbStroke.setColor(dark ? 0x5CFFFFFF : 0x1F000000);
        canvas.drawRoundRect(thumbRect, radius - dp(1.2f), radius - dp(1.2f), thumbStroke);
        thumbStroke.setStrokeWidth(dp(0.9f));

        float hy = cy - thumbH / 2f + dp(3.1f);
        thumbHighlight.setColor(dark ? 0xE6FFFFFF : 0xCCFFFFFF);
        canvas.drawLine(cx - thumbW * 0.27f, hy, cx + thumbW * 0.27f, hy, thumbHighlight);

        thumbHighlight.setColor((accentColor & 0x00FFFFFF) | (dark ? 0x2E000000 : 0x18000000));
        thumbHighlight.setStrokeWidth(dp(1.4f));
        float by = cy + thumbH / 2f - dp(2.8f);
        canvas.drawLine(cx - thumbW * 0.24f, by, cx + thumbW * 0.24f, by, thumbHighlight);
        thumbHighlight.setStrokeWidth(dp(1.15f));
    }

    private float dp(float value) {
        return value * density;
    }
}
