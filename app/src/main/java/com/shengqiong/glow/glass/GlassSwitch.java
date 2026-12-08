package com.shengqiong.glow.glass;

import com.shengqiong.glow.ThemeMode;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.content.res.TypedArray;
import android.util.AttributeSet;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ViewConfiguration;
import android.view.ViewParent;
import android.widget.CompoundButton;

public final class GlassSwitch extends CompoundButton {
    private final int trackOff;
    private final int trackOn;
    private final boolean darkTheme;

    private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint knobPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float density;

    private float progress;
    private ValueAnimator animator;
    private ValueAnimator stretchAnimator;
    private final int touchSlop;
    private float downX;
    private boolean draggingSwitch;
    private boolean dragHapticOn;
    private float dragStretch;

    public GlassSwitch(Context context) {
        this(context, null);
    }

    public GlassSwitch(Context context, AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public GlassSwitch(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        darkTheme = ThemeMode.isDark(context);
        trackOff = darkTheme ? 0xFF3A3A3C : 0xFFE5E5EA;
        trackOn = darkTheme ? 0xFF30D158 : 0xFF34C759;
        density = getResources().getDisplayMetrics().density;
        touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        setButtonDrawable(null);

        int rowBackground = 0;
        if (attrs != null) {
            TypedArray a = context.obtainStyledAttributes(attrs, new int[]{android.R.attr.background});
            rowBackground = a.getResourceId(0, 0);
            a.recycle();
        }
        setBackground(null);
        if (rowBackground != 0) {
            setBackgroundResource(rowBackground);
        }
        setStateListAnimator(null);
        setWillNotDraw(false);
        setSaveEnabled(false);
        setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        setIncludeFontPadding(false);
        setClickable(true);
        setFocusable(true);
        shadowPaint.setColor(darkTheme ? 0x66000000 : 0x26000000);
        shadowPaint.setStyle(Paint.Style.FILL);
        rimPaint.setStyle(Paint.Style.STROKE);
        rimPaint.setStrokeWidth(dp(0.9f));
        rimPaint.setColor(darkTheme ? 0x4DFFFFFF : 0x66FFFFFF);
    }

    @Override
    public void setChecked(boolean checked) {
        boolean changed = isChecked() != checked;
        super.setChecked(checked);
        if (changed) {
            animateTo(checked ? 1f : 0f);
        }
    }

    private void animateTo(float target) {
        if (animator != null) {
            animator.cancel();
        }
        if (!isAttachedToWindow() || getWidth() == 0) {
            progress = target;
            invalidate();
            return;
        }
        animator = ValueAnimator.ofFloat(progress, target);
        animator.setDuration(420);
        animator.setInterpolator(new SpringInterpolator(0.52f, 2.35f));
        animator.addUpdateListener(a -> {
            progress = (float) a.getAnimatedValue();
            invalidate();
        });
        animator.start();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        progress = isChecked() ? 1f : 0f;
    }

    @Override
    protected void onDetachedFromWindow() {
        if (animator != null) {
            animator.cancel();
            animator = null;
        }
        if (stretchAnimator != null) {
            stretchAnimator.cancel();
            stretchAnimator = null;
        }
        super.onDetachedFromWindow();
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (!isEnabled()) {
            return super.onTouchEvent(event);
        }
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                downX = event.getX();
                draggingSwitch = false;
                dragHapticOn = progress >= 0.5f;
                setPressed(true);
                animate().cancel();
                animate().scaleX(1.025f).scaleY(0.945f)
                        .setDuration(120)
                        .setInterpolator(new android.view.animation.DecelerateInterpolator())
                        .start();
                ViewParent parent = getParent();
                if (parent != null) {
                    parent.requestDisallowInterceptTouchEvent(true);
                }
                return true;
            }
            case MotionEvent.ACTION_MOVE: {
                float dx = event.getX() - downX;
                if (!draggingSwitch && Math.abs(dx) > touchSlop) {
                    draggingSwitch = true;
                }
                if (draggingSwitch) {
                    float left = trackLeft();
                    float right = trackRight();
                    float knobSize = dp(27);
                    float inset = dp(2);
                    float usable = Math.max(1f, (right - left) - knobSize - inset * 2f);
                    float target = (event.getX() - left - inset - knobSize / 2f) / usable;
                    progress = Math.max(0f, Math.min(1f, target));
                    boolean nowOn = progress >= 0.5f;
                    if (nowOn != dragHapticOn) {
                        dragHapticOn = nowOn;
                        Haptics.tick(this);
                    }
                    dragStretch = Math.max(-0.16f, Math.min(0.16f,
                            dx / Math.max(1f, right - left)));
                    invalidate();
                }
                return true;
            }
            case MotionEvent.ACTION_UP: {
                ViewParent parent = getParent();
                if (parent != null) {
                    parent.requestDisallowInterceptTouchEvent(false);
                }
                setPressed(false);
                animate().cancel();
                animate().scaleX(1f).scaleY(1f)
                        .setDuration(430)
                        .setInterpolator(new SpringInterpolator(0.50f, 2.45f))
                        .start();
                if (draggingSwitch) {
                    boolean target = progress >= 0.5f;
                    if (target != isChecked()) {
                        setChecked(target);
                    } else {
                        animateTo(target ? 1f : 0f);
                    }
                    animateStretchToZero();
                    draggingSwitch = false;
                } else {
                    performClick();
                }
                Haptics.tick(this);
                return true;
            }
            case MotionEvent.ACTION_CANCEL: {
                ViewParent parent = getParent();
                if (parent != null) {
                    parent.requestDisallowInterceptTouchEvent(false);
                }
                setPressed(false);
                animate().cancel();
                animate().scaleX(1f).scaleY(1f)
                        .setDuration(430)
                        .setInterpolator(new SpringInterpolator(0.50f, 2.45f))
                        .start();
                animateTo(isChecked() ? 1f : 0f);
                animateStretchToZero();
                draggingSwitch = false;
                return true;
            }
        }
        return true;
    }

    private float trackLeft() {
        boolean hasText = getText() != null && getText().length() > 0;
        float baseRight = getWidth() - (hasText ? dp(8) : 0f);
        return Math.max(0, baseRight - dp(51));
    }

    private float trackRight() {
        boolean hasText = getText() != null && getText().length() > 0;
        return getWidth() - (hasText ? dp(8) : 0f);
    }

    private void animateStretchToZero() {
        if (stretchAnimator != null) {
            stretchAnimator.cancel();
        }
        stretchAnimator = ValueAnimator.ofFloat(dragStretch, 0f);
        stretchAnimator.setDuration(420);
        stretchAnimator.setInterpolator(new SpringInterpolator(0.45f, 2.8f));
        stretchAnimator.addUpdateListener(a -> {
            dragStretch = (float) a.getAnimatedValue();
            invalidate();
        });
        stretchAnimator.start();
    }

    @Override
    protected void onDraw(Canvas canvas) {

        super.onDraw(canvas);

        float trackWidth = dp(51);
        float trackHeight = dp(31);
        float knobSize = dp(27);
        float inset = dp(2);
        boolean hasText = getText() != null && getText().length() > 0;

        float baseRight = getWidth() - (hasText ? dp(8) : 0f);
        float baseLeft = Math.max(0, baseRight - trackWidth);
        float stretchPx = dragStretch * trackWidth;
        float left = Math.max(0, baseLeft - stretchPx);
        float right = Math.min(getWidth(), baseRight + stretchPx);
        float top = (getHeight() - trackHeight) / 2f;
        float clamped = Math.max(0f, Math.min(1f, progress));
        float usable = Math.max(1f, (right - left) - knobSize - inset * 2f);
        float cx = left + inset + knobSize / 2f + clamped * usable;
        float cy = top + trackHeight / 2f;

        int color = blend(trackOff, trackOn, clamped);

        trackPaint.setShader(new LinearGradient(0f, top, 0f, top + trackHeight,
                new int[]{lighten(color, 0.22f), color, darken(color, 0.12f)},
                new float[]{0f, 0.52f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRoundRect(left, top, right, top + trackHeight,
                trackHeight / 2f, trackHeight / 2f, trackPaint);
        trackPaint.setShader(null);
        canvas.drawRoundRect(left + dp(0.45f), top + dp(0.45f),
                right - dp(0.45f), top + trackHeight - dp(0.45f),
                (trackHeight - dp(0.9f)) / 2f, (trackHeight - dp(0.9f)) / 2f, rimPaint);

        canvas.drawCircle(cx, cy + dp(1.4f), knobSize / 2f, shadowPaint);
        knobPaint.setColor(0xFFFDFDFD);
        canvas.drawCircle(cx, cy, knobSize / 2f, knobPaint);
        rimPaint.setStrokeWidth(dp(0.7f));
        rimPaint.setColor(0x55FFFFFF);
        canvas.drawCircle(cx, cy, knobSize / 2f - dp(0.35f), rimPaint);
        rimPaint.setStrokeWidth(dp(0.9f));
        rimPaint.setColor(darkTheme ? 0x4DFFFFFF : 0x66FFFFFF);
    }

    private static int blend(int from, int to, float fraction) {
        return Color.argb(
                Math.round(Color.alpha(from) + (Color.alpha(to) - Color.alpha(from)) * fraction),
                Math.round(Color.red(from) + (Color.red(to) - Color.red(from)) * fraction),
                Math.round(Color.green(from) + (Color.green(to) - Color.green(from)) * fraction),
                Math.round(Color.blue(from) + (Color.blue(to) - Color.blue(from)) * fraction));
    }

    private static int lighten(int color, float amount) {
        int r = Math.min(255, Math.round(Color.red(color) + (255 - Color.red(color)) * amount));
        int g = Math.min(255, Math.round(Color.green(color) + (255 - Color.green(color)) * amount));
        int b = Math.min(255, Math.round(Color.blue(color) + (255 - Color.blue(color)) * amount));
        return Color.argb(Color.alpha(color), r, g, b);
    }

    private static int darken(int color, float amount) {
        int r = Math.max(0, Math.round(Color.red(color) * (1f - amount)));
        int g = Math.max(0, Math.round(Color.green(color) * (1f - amount)));
        int b = Math.max(0, Math.round(Color.blue(color) * (1f - amount)));
        return Color.argb(Color.alpha(color), r, g, b);
    }

    private float dp(float value) {
        return value * density;
    }
}
