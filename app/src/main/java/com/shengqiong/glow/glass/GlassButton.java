package com.shengqiong.glow.glass;

import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.TypedArray;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.shengqiong.glow.R;

public final class GlassButton extends GlassCard {

    private final LinearLayout content;
    private final ImageView icon;
    private final TextView label;
    private boolean hasText;
    private boolean hasIcon;
    private boolean iconOnly;
    private int iconGap;
    private float lastRadius = -1f;
    private int contentGravity = Gravity.CENTER;
    private int baseTint = 0xFFFFFFFF;
    private float baseTintAlpha = 0.16f;
    private boolean pressing;
    private final int touchSlop;
    private float downX, downY;
    private boolean dragging;

    public GlassButton(Context context) {
        this(context, null);
    }

    public GlassButton(Context context, AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public GlassButton(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        setClickable(true);
        setFocusable(true);
        touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        setGlassTint(0xFFFFFFFF, isNight(getContext()) ? 0.075f : 0.035f);

        content = new LinearLayout(context);
        content.setOrientation(LinearLayout.HORIZONTAL);
        content.setGravity(Gravity.CENTER);
        content.setClickable(false);
        content.setFocusable(false);

        icon = new ImageView(context);
        icon.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        icon.setClickable(false);
        icon.setFocusable(false);

        label = new TextView(context);
        label.setIncludeFontPadding(false);
        label.setGravity(Gravity.CENTER);
        label.setMaxLines(1);
        label.setEllipsize(android.text.TextUtils.TruncateAt.END);
        label.setClickable(false);
        label.setFocusable(false);

        addView(content, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        if (attrs != null) {
            readAttributes(attrs);
        }
        applyFont();
        applyLayout();
        iconOnly = hasIcon && !hasText;
    }

    private void readAttributes(AttributeSet attrs) {
        TypedArray a = getContext().obtainStyledAttributes(attrs, new int[]{
                android.R.attr.text,
                android.R.attr.textColor,
                android.R.attr.textSize,
                android.R.attr.gravity,
                android.R.attr.drawableStart,
                android.R.attr.drawablePadding,
                android.R.attr.drawableTint,
                android.R.attr.src,
                android.R.attr.tint,
                android.R.attr.fontFamily,
                android.R.attr.textStyle,
                android.R.attr.letterSpacing,
                android.R.attr.maxLines
        });
        try {
            CharSequence value = a.getText(0);
            if (value != null) {
                label.setText(value);
                hasText = value.length() > 0;
            }
            ColorStateList colors = a.getColorStateList(1);
            if (colors != null) {
                label.setTextColor(colors);
            } else {
                label.setTextColor(isNight(getContext()) ? 0xFFFFFFFF : 0xFF000000);
            }
            float size = a.getDimension(2, -1f);
            if (size > 0f) {
                label.setTextSize(TypedValue.COMPLEX_UNIT_PX, size);
            } else {
                label.setTextSize(14);
            }
            contentGravity = a.getInt(3, Gravity.CENTER);
            content.setGravity(contentGravity);

            int gap = a.getDimensionPixelSize(5, 0);
            int drawableRes = a.getResourceId(4, 0);
            int srcRes = a.getResourceId(7, 0);
            Drawable drawable = a.getDrawable(4);
            Drawable src = a.getDrawable(7);
            if (drawable != null) {
                icon.setImageDrawable(drawable);
                hasIcon = true;
            } else if (drawableRes != 0) {
                icon.setImageResource(drawableRes);
                hasIcon = true;
            } else if (src != null) {
                icon.setImageDrawable(src);
                hasIcon = true;
            } else if (srcRes != 0) {

                icon.setImageResource(srcRes);
                hasIcon = true;
            }
            if (hasIcon) {
                iconGap = gap;
                ColorStateList tint = a.getColorStateList(6);
                if (tint == null) {
                    tint = a.getColorStateList(8);
                }
                if (tint != null) {
                    icon.setImageTintList(tint);
                }
            }
            int fontRes = a.getResourceId(9, 0);
            if (fontRes != 0) {
                try {
                    label.setTypeface(getResources().getFont(fontRes));
                } catch (Throwable ignored) {
                }
            } else {
                int style = a.getInt(10, Typeface.NORMAL);
                try {
                    label.setTypeface(getResources().getFont(style == Typeface.BOLD
                            ? R.font.noto_sans_sc_bold : R.font.noto_sans_sc_regular));
                } catch (Throwable ignored) {
                }
            }
            label.setLetterSpacing(a.getFloat(11, 0f));
            int maxLines = a.getInt(12, 1);
            label.setMaxLines(Math.max(1, maxLines));
        } finally {
            a.recycle();
        }
    }

    private void applyFont() {
        if (label.getTypeface() == null) {
            try {
                label.setTypeface(getResources().getFont(R.font.noto_sans_sc_regular));
            } catch (Throwable ignored) {
            }
        }
    }

    private void applyLayout() {
        content.removeAllViews();
        int gap = hasIcon && hasText ? Math.max(iconGap, dp(6)) : 0;
        if (hasIcon) {
            LinearLayout.LayoutParams iconLp;
            if (hasText) {
                iconLp = new LinearLayout.LayoutParams(dp(18), dp(18));
            } else {
                iconLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT);
            }
            content.addView(icon, iconLp);
        }
        if (hasText) {
            LinearLayout.LayoutParams labelLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            if (hasIcon && gap > 0) {
                labelLp.leftMargin = gap;
            }
            content.addView(label, labelLp);
        }
        content.setGravity(contentGravity);
    }

    public void setText(CharSequence value) {
        label.setText(value);
        hasText = value != null && value.length() > 0;
        iconOnly = hasIcon && !hasText;
        applyLayout();
        refreshFallback();
    }

    public CharSequence getText() {
        return label.getText();
    }

    public void setTextColor(int color) {
        label.setTextColor(color);
    }

    public void setTextSize(float sp) {
        label.setTextSize(sp);
    }

    public void setImageResource(int resId) {
        icon.setImageResource(resId);
        hasIcon = resId != 0;
        iconOnly = hasIcon && !hasText;
        applyLayout();
        refreshFallback();
    }

    public void setIconTint(int color) {
        icon.setImageTintList(ColorStateList.valueOf(color));
    }

    @Override
    public void setGlassTint(int color, float alpha) {
        super.setGlassTint(color, alpha);
        if (!pressing) {
            baseTint = color;
            baseTintAlpha = alpha;
        }
        refreshFallback();
    }

    private void refreshFallback() {
        GradientDrawable d = new GradientDrawable();
        float alpha = pressing ? Math.min(0.62f, baseTintAlpha + 0.13f) : baseTintAlpha;
        int r = Color.red(baseTint);
        int g = Color.green(baseTint);
        int b = Color.blue(baseTint);
        boolean nearWhite = r > 244 && g > 244 && b > 244;
        boolean dark = isNight(getContext());
        float a;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {

            a = Math.max(0.20f, Math.min(0.62f, alpha * 1.35f));
            if (nearWhite) {

                r = dark ? 255 : 28;
                g = dark ? 255 : 28;
                b = dark ? 255 : 30;
                if (iconOnly) {
                    a = pressing ? 0.19f : 0.13f;
                } else {
                    a = pressing ? 0.16f : 0.10f;
                }
            }
        } else {
            a = Math.max(0.88f, Math.min(1f, alpha));
        }
        d.setColor(Color.argb((int) (255 * a), r, g, b));
        d.setCornerRadius(lastRadius > 0f ? lastRadius : dp(999));
        d.setStroke(dp(1), nearWhite
                ? (dark ? 0x33FFFFFF : 0x1A000000) : 0x33FFFFFF);
        setBackground(d);
    }

    public void setSegmentSelected(boolean selected) {
        if (selected) {
            setGlassTint(isNight(getContext()) ? 0xFF0A84FF : 0xFF007AFF, 0.34f);
            label.setTextColor(0xFFFFFFFF);
        } else {
            setGlassTint(0xFFFFFFFF, 0.10f);
            label.setTextColor(isNight(getContext()) ? 0xFFFFFFFF : 0xFF000000);
        }
    }

    public void setSemibold() {
        try {
            label.setTypeface(getResources().getFont(R.font.noto_sans_sc_bold));
        } catch (Throwable ignored) {
        }
    }

    public void setContentGravity(int gravity) {
        contentGravity = gravity;
        content.setGravity(gravity);
    }

    public void setProminent(int tintColor) {
        setGlassTint(tintColor, 0.36f);
        label.setTextColor(0xFFFFFFFF);
        setSemibold();
    }

    public void setProminent(int tintColor, float alpha) {
        setGlassTint(tintColor, alpha);
        label.setTextColor(0xFFFFFFFF);
        setSemibold();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        float radius = Math.min(w, h) / 2f;
        if (radius > 0f && Math.abs(radius - lastRadius) > 0.5f) {
            lastRadius = radius;
            setGlassRadiusDp(radius / getResources().getDisplayMetrics().density);
            refreshFallback();
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (!isEnabled()) {
            return false;
        }
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = event.getX();
                downY = event.getY();
                dragging = false;
                pressing = true;
                setPressed(true);
                Haptics.press(this);
                ViewParent parent = getParent();
                if (parent != null) {
                    parent.requestDisallowInterceptTouchEvent(true);
                }
                super.setGlassTint(baseTint, Math.min(0.62f, baseTintAlpha + 0.13f));
                refreshFallback();
                animate().cancel();
                animate().scaleX(0.965f).scaleY(0.965f)
                        .setDuration(110)
                        .setInterpolator(new android.view.animation.DecelerateInterpolator())
                        .start();
                return true;
            case MotionEvent.ACTION_MOVE: {
                float dx = event.getX() - downX;
                float dy = event.getY() - downY;
                if (!dragging && Math.hypot(dx, dy) > touchSlop * 1.25f) {
                    dragging = true;
                }
                if (dragging) {
                    applyJelly(dx, dy);
                }
                return true;
            }
            case MotionEvent.ACTION_UP: {
                boolean wasDragging = dragging;
                dragging = false;
                pressing = false;
                ViewParent upParent = getParent();
                if (upParent != null) {
                    upParent.requestDisallowInterceptTouchEvent(false);
                }
                super.setGlassTint(baseTint, baseTintAlpha);
                refreshFallback();
                releaseJelly();
                setPressed(false);
                if (!wasDragging) {

                    performClick();
                }
                return true;
            }
            case MotionEvent.ACTION_CANCEL:
                dragging = false;
                pressing = false;
                ViewParent cancelParent = getParent();
                if (cancelParent != null) {
                    cancelParent.requestDisallowInterceptTouchEvent(false);
                }
                super.setGlassTint(baseTint, baseTintAlpha);
                refreshFallback();
                releaseJelly();
                setPressed(false);
                return true;
        }
        return super.onTouchEvent(event);
    }

    private void applyJelly(float dx, float dy) {
        int w = Math.max(1, getWidth());
        int h = Math.max(1, getHeight());
        float nx = dx / w;
        float ny = dy / h;
        float amount = Math.min(0.24f, (Math.abs(nx) + Math.abs(ny)) * 0.72f);
        if (Math.abs(dx) >= Math.abs(dy)) {
            setScaleX(1f + amount);
            setScaleY(1f - amount * 0.46f);
        } else {
            setScaleX(1f - amount * 0.46f);
            setScaleY(1f + amount);
        }
        float maxShift = dp(20);
        setTranslationX(Math.max(-maxShift, Math.min(maxShift, dx * 0.16f)));
        setTranslationY(Math.max(-maxShift, Math.min(maxShift, dy * 0.16f)));
        setRotation(Math.max(-4f, Math.min(4f, nx * 4.5f)));
    }

    private void releaseJelly() {
        animate().cancel();
        animate().scaleX(1f).scaleY(1f).translationX(0f).translationY(0f)
                .rotation(0f)
                .setDuration(500)
                .setInterpolator(new SpringInterpolator(0.43f, 2.9f))
                .start();
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
