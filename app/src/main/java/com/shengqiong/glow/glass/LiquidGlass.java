package com.shengqiong.glow.glass;

import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.os.Build;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.ViewTreeObserver;
import android.widget.FrameLayout;

import java.lang.ref.WeakReference;

@SuppressLint("ViewConstructor")
public class LiquidGlass extends FrameLayout {
    private Impl impl;
    private ViewGroup target;
    private boolean listenerAdded = false;
    private boolean backdropDirty;
    protected final Config config;
    private ValueAnimator highlightAnimator;
    private float highlightX;
    private float highlightY;
    private float highlightStrength;
    private long lastHighlightFrame;
    private final Path clipPath = new Path();
    private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rimHighlightPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rimShadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float rimWidthPx;
    private Shader rimHighlightShader;
    private int rimShaderW, rimShaderH;

    private static class PreDrawListener implements ViewTreeObserver.OnPreDrawListener {
        private final WeakReference<LiquidGlass> liquidGlassRef;

        public PreDrawListener(LiquidGlass liquidGlass) {
            this.liquidGlassRef = new WeakReference<>(liquidGlass);
        }

        @Override
        public boolean onPreDraw() {
            LiquidGlass liquidGlass = liquidGlassRef.get();
            if (liquidGlass != null && liquidGlass.impl != null) {
                liquidGlass.impl.onPreDraw();
            }
            return true;
        }
    }

    private static class RoundRectOutlineProvider extends ViewOutlineProvider {
        private final float cornerRadius;

        public RoundRectOutlineProvider(float cornerRadius) {
            this.cornerRadius = cornerRadius;
        }

        @Override
        public void getOutline(View v, Outline o) {
            o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), cornerRadius);
        }
    }

    private final PreDrawListener preDrawListener = new PreDrawListener(this);

    public LiquidGlass(Context c, Config config) {
        super(c);
        setLayerType(LAYER_TYPE_HARDWARE, null);
        this.config = config;
        init();
    }

    public LiquidGlass(Context c, Config config, AttributeSet attrs) {
        super(c, attrs);
        setLayerType(LAYER_TYPE_HARDWARE, null);
        this.config = config;
        init();
    }

    public LiquidGlass(Context c, Config config, AttributeSet attrs, int defStyleAttr) {
        super(c, attrs, defStyleAttr);
        setLayerType(LAYER_TYPE_HARDWARE, null);
        this.config = config;
        init();
    }

    public void bind(ViewGroup source) {
        init(source);
    }

    public void init(ViewGroup target) {
        if (this.target != null) removePreDrawListener();
        if (impl != null) {
            impl.dispose();
            impl = null;
        }

        this.target = target;

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            try {
                impl = new LiquidGlassImpl(this, target, config);
                addPreDrawListener();
                requestLayout();
                invalidate();
            } catch (Throwable t) {

                impl = null;
                android.util.Log.w("GlassCard", "AGSL liquid glass unavailable", t);
            }
        } else {
            removePreDrawListener();
        }
    }

    private void init() {
        setWillNotDraw(false);
        setLayerType(LAYER_TYPE_HARDWARE, null);
        rimWidthPx = Math.max(1f, getResources().getDisplayMetrics().density * 0.9f);
        rimPaint.setStyle(Paint.Style.STROKE);
        rimPaint.setStrokeWidth(rimWidthPx);
        rimPaint.setColor(0x4DFFFFFF);
        rimShadowPaint.setStyle(Paint.Style.STROKE);
        rimShadowPaint.setStrokeWidth(rimWidthPx);
        rimShadowPaint.setColor(0x14000000);
        rimHighlightPaint.setStyle(Paint.Style.STROKE);
        rimHighlightPaint.setStrokeWidth(rimWidthPx);
        updateOutlineProvider();
    }

    @Override
    public void draw(Canvas canvas) {
        if (config.CORNER_RADIUS_PX > 0 && getWidth() > 0 && getHeight() > 0) {
            int save = canvas.save();
            clipPath.reset();
            clipPath.addRoundRect(0f, 0f, getWidth(), getHeight(),
                    config.CORNER_RADIUS_PX, config.CORNER_RADIUS_PX, Path.Direction.CW);
            canvas.clipPath(clipPath);
            super.draw(canvas);
            canvas.restoreToCount(save);
        } else {
            super.draw(canvas);
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (impl != null) {
            if (backdropDirty) {
                backdropDirty = false;
                impl.forceRecord();
                impl.onPreDraw();
            }
            impl.draw(canvas);
            drawLiquidRim(canvas);
        }
    }

    @Override
    protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        if (visibility == VISIBLE && impl != null) {
            markBackdropDirty();
        }
    }

    private void drawLiquidRim(Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 1 || h <= 1) {
            return;
        }
        float inset = rimWidthPx * 0.5f;
        float radius = Math.max(0f, config.CORNER_RADIUS_PX - inset);

        canvas.drawRoundRect(inset, inset, w - inset, h - inset, radius, radius,
                rimShadowPaint);
        canvas.drawRoundRect(inset, inset, w - inset, h - inset, radius, radius, rimPaint);
        if (rimHighlightShader == null || rimShaderW != w || rimShaderH != h) {
            rimHighlightShader = new LinearGradient(
                    0f, inset, 0f, Math.max(inset + 1f, h * 0.55f),
                    new int[]{0x8CFFFFFF, 0x1AFFFFFF, 0x00FFFFFF},
                    new float[]{0f, 0.46f, 1f}, Shader.TileMode.CLAMP);
            rimShaderW = w;
            rimShaderH = h;
            rimHighlightPaint.setShader(rimHighlightShader);
        }
        canvas.drawRoundRect(inset, inset, w - inset, h - inset, radius, radius,
                rimHighlightPaint);
    }

    public void updateParameters() {
        if (impl != null) {
            impl.onPreDraw();
            invalidate();
        }
        updateOutlineProvider();
    }

    public void refreshBackdrop() {
        if (impl != null) {
            impl.forceRecord();
            invalidate();
        }
    }

    public void markBackdropDirty() {
        backdropDirty = true;
        invalidate();
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent event) {
        if (impl != null) {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    animateHighlight(event.getX(), event.getY());
                    break;
                case MotionEvent.ACTION_MOVE: {
                    long now = SystemClock.uptimeMillis();
                    if (now - lastHighlightFrame >= 32L) {
                        lastHighlightFrame = now;
                        setHighlight(event.getX(), event.getY(), 1f);
                    }
                    break;
                }
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    fadeHighlight();
                    break;
                default:
                    break;
            }
        }
        return super.dispatchTouchEvent(event);
    }

    private void animateHighlight(float x, float y) {
        cancelHighlightAnimator();
        highlightX = x;
        highlightY = y;
        highlightStrength = 1f;
        setHighlight(x, y, 1f);
    }

    private void setHighlight(float x, float y, float strength) {
        highlightX = x;
        highlightY = y;
        highlightStrength = strength;
        if (impl != null) {
            impl.setHighlight(x, y, strength);
        }
    }

    private void fadeHighlight() {
        if (impl == null) {
            return;
        }
        cancelHighlightAnimator();
        highlightAnimator = ValueAnimator.ofFloat(highlightStrength, 0f);
        highlightAnimator.setDuration(560L);
        highlightAnimator.setInterpolator(new android.view.animation.DecelerateInterpolator());
        highlightAnimator.addUpdateListener(a ->
                setHighlight(highlightX, highlightY, (float) a.getAnimatedValue()));
        highlightAnimator.start();
    }

    private void cancelHighlightAnimator() {
        if (highlightAnimator != null) {
            highlightAnimator.cancel();
            highlightAnimator = null;
        }
    }

    private void updateOutlineProvider() {
        if (config.CORNER_RADIUS_PX > 0) {
            setOutlineProvider(new RoundRectOutlineProvider(config.CORNER_RADIUS_PX));
            setClipToOutline(true);
            invalidateOutline();
        } else {
            setOutlineProvider(null);
            setClipToOutline(false);
        }
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        config.WIDTH = w;
        config.HEIGHT = h;
        if (impl != null) impl.onSizeChanged(w, h);
        updateOutlineProvider();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        addPreDrawListener();
    }

    @Override
    protected void onDetachedFromWindow() {
        removePreDrawListener();
        cancelHighlightAnimator();
        if (impl != null) impl.dispose();
        super.onDetachedFromWindow();
    }

    private void addPreDrawListener() {
        if (target != null && !listenerAdded) {
            target.getViewTreeObserver().addOnPreDrawListener(preDrawListener);
            listenerAdded = true;
        }
    }

    private void removePreDrawListener() {
        if (target != null && listenerAdded) {
            target.getViewTreeObserver().removeOnPreDrawListener(preDrawListener);
            listenerAdded = false;
        }
    }
}
