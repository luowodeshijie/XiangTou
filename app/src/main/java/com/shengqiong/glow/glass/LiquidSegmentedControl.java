package com.shengqiong.glow.glass;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.shengqiong.glow.R;
import com.shengqiong.glow.ThemeMode;

import java.util.ArrayList;
import java.util.List;

public final class LiquidSegmentedControl extends GlassCard {

    public interface OnSegmentSelectedListener {
        void onSegmentSelected(int index);
    }

    private final int padding;
    private final GlassCard indicator;
    private final LinearLayout strip;
    private final List<TextView> labels = new ArrayList<>();
    private final int touchSlop;
    private final Typeface regularTypeface;
    private final Typeface boldTypeface;
    private final RectF selectionRect = new RectF();
    private final float baseLabelPx;

    private GradientDrawable selectionLayer;
    private boolean selectionLayerDark;
    private int selected;
    private int selectedAtDown;
    private int segmentWidth = 1;
    private float position;
    private float downX;
    private float downY;
    private boolean dragging;
    private ValueAnimator animator;
    private OnSegmentSelectedListener listener;

    public LiquidSegmentedControl(Context context) {
        this(context, null);
    }

    public LiquidSegmentedControl(Context context, AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public LiquidSegmentedControl(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        padding = dp(4);
        baseLabelPx = TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_SP, 14f,
                context.getResources().getDisplayMetrics());
        touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        boolean dark = ThemeMode.isDark(context);
        regularTypeface = loadTypeface(R.font.noto_sans_sc_regular, Typeface.NORMAL);
        boldTypeface = loadTypeface(R.font.noto_sans_sc_bold, Typeface.BOLD);

        setClickable(true);
        setFocusable(true);
        setGlassRadiusDp(26f);
        setGlassTint(0xFFFFFFFF, dark ? 0.055f : 0.018f);
        setGlassDim(dark ? 0.012f : 0f);
        setBackground(trackBackground());

        indicator = new GlassCard(context);
        indicator.setClickable(false);
        indicator.setFocusable(false);
        indicator.setGlassRadiusDp(22f);

        indicator.setGlassTint(context.getColor(R.color.segment_selected_end),
                dark ? 0.90f : 0.94f);
        indicator.setGlassDim(0f);
        indicator.setGlassDispersion(dark ? 0.10f : 0f);
        if (!dark) {

            setGlassDispersion(0f);
            setGlassBlurDp(2.5f);
            setGlassRefractionDp(6f, -10f);
            indicator.setGlassBlurDp(2.5f);
            indicator.setGlassRefractionDp(5f, -8f);
        }
        indicator.setBackground(selectionBackground());
        selectionLayer = selectionBackground();
        selectionLayerDark = dark;
        addView(indicator, new FrameLayout.LayoutParams(
                0, ViewGroup.LayoutParams.MATCH_PARENT));

        strip = new LinearLayout(context);
        strip.setOrientation(LinearLayout.HORIZONTAL);
        strip.setGravity(Gravity.CENTER);
        strip.setPadding(padding, 0, padding, 0);
        strip.setClickable(false);
        strip.setFocusable(false);
        addView(strip, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);

        drawSelectionLayer(canvas);
    }

    private void drawSelectionLayer(Canvas canvas) {
        int width = getWidth();
        int height = getHeight();
        int count = Math.max(1, labels.size());
        if (width <= 0 || height <= 0 || labels.isEmpty()) {
            return;
        }
        boolean nowDark = ThemeMode.isDark(getContext());
        if (selectionLayer == null || nowDark != selectionLayerDark) {
            selectionLayer = selectionBackground();
            selectionLayerDark = nowDark;
        }
        float segW = Math.max(1f, (width - padding * 2f) / count);
        float left = padding + selected * segW;
        selectionRect.set(left, padding, left + segW, height - padding);
        selectionLayer.setBounds((int) selectionRect.left, (int) selectionRect.top,
                (int) selectionRect.right, (int) selectionRect.bottom);
        selectionLayer.draw(canvas);
    }

    public void refreshSelection() {
        selectionLayer = selectionBackground();
        selectionLayerDark = ThemeMode.isDark(getContext());
        layoutIndicator();
        indicator.invalidate();
        invalidate();
    }

    public void setItems(String... items) {
        labels.clear();
        strip.removeAllViews();
        if (items != null) {
            for (String item : items) {
                TextView label = new TextView(getContext());
                label.setText(item);
                label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
                label.setGravity(Gravity.CENTER);
                label.setIncludeFontPadding(false);
                label.setSingleLine(true);
                label.setEllipsize(android.text.TextUtils.TruncateAt.END);
                label.setTag("no-auto-size");
                label.setClickable(false);
                label.setFocusable(false);
                label.setTypeface(regularTypeface);
                strip.addView(label, new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
                labels.add(label);
            }
        }
        selected = Math.max(0, Math.min(selected, Math.max(0, labels.size() - 1)));
        position = selected;
        updateTextColors();
        requestLayout();
        post(this::layoutIndicator);
    }

    public void setOnSegmentSelectedListener(OnSegmentSelectedListener value) {
        listener = value;
    }

    public void setSelected(int index, boolean animate) {
        if (labels.isEmpty()) {
            return;
        }
        int next = Math.max(0, Math.min(labels.size() - 1, index));
        selected = next;
        updateTextColors();
        if (!animate || !isAttachedToWindow() || getWidth() == 0) {
            cancelAnimator();
            position = next;
            layoutIndicator();
            return;
        }
        cancelAnimator();
        animator = ValueAnimator.ofFloat(position, next);
        animator.setDuration(390);
        animator.setInterpolator(new SpringInterpolator(0.52f, 2.2f));
        animator.addUpdateListener(a -> {
            position = (float) a.getAnimatedValue();
            applyPosition();
        });
        animator.start();
    }

    public int getSelected() {
        return selected;
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        layoutIndicator();
    }

    private void layoutIndicator() {
        int count = Math.max(1, labels.size());
        if (getWidth() == 0 || getHeight() == 0) {
            return;
        }
        segmentWidth = Math.max(1, (getWidth() - padding * 2) / count);
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) indicator.getLayoutParams();
        lp.width = segmentWidth;
        lp.height = Math.max(1, getHeight() - padding * 2);
        lp.leftMargin = 0;
        lp.topMargin = 0;
        lp.gravity = Gravity.START | Gravity.CENTER_VERTICAL;
        indicator.setLayoutParams(lp);
        indicator.setPivotX(segmentWidth / 2f);
        indicator.setPivotY(lp.height / 2f);
        applyPosition();
        indicator.invalidate();
    }

    private void applyPosition() {
        indicator.setTranslationX(padding + position * segmentWidth);
    }

    private void updateTextColors() {
        int unselected = getContext().getColor(R.color.segment_text_unselected);
        int selectedColor = getContext().getColor(R.color.segment_selected_text);
        for (int i = 0; i < labels.size(); i++) {
            TextView label = labels.get(i);
            boolean isSelected = i == selected;
            label.setTextColor(isSelected ? selectedColor : unselected);
            label.setTypeface(isSelected ? boldTypeface : regularTypeface);
            if (isSelected) {
                label.setShadowLayer(1f, 0f, dp(1f), 0x40000000);
            } else {
                label.setShadowLayer(0f, 0f, 0f, 0x00000000);
            }
        }
        post(this::fitLabels);
    }

    public void fitLabelSizes() {
        fitLabels();
    }

    private void fitLabels() {
        int count = labels.size();
        int width = getWidth();
        if (count == 0 || width <= 0) {
            return;
        }
        float cell = (width - padding * 2f) / count;
        float available = Math.max(1f, cell - dp(8f));
        float minPx = TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_SP, 7f,
                getResources().getDisplayMetrics());
        for (TextView label : labels) {
            android.graphics.Paint measurePaint = new android.graphics.Paint(label.getPaint());
            measurePaint.setTextSize(baseLabelPx);
            float measured = measurePaint.measureText(label.getText().toString());
            float target = measured > available
                    ? Math.max(minPx, baseLabelPx * available / measured)
                    : baseLabelPx;
            if (Math.abs(label.getTextSize() - target) > 0.5f) {
                label.setTextSize(TypedValue.COMPLEX_UNIT_PX, target);
            }
        }
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        super.onLayout(changed, left, top, right, bottom);
        fitLabels();
    }

    private GradientDrawable trackBackground() {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setShape(GradientDrawable.RECTANGLE);
        drawable.setCornerRadius(dp(26f));
        drawable.setColor(getContext().getColor(R.color.segment_track));
        drawable.setStroke(dp(1f), getContext().getColor(R.color.segment_track_stroke));
        return drawable;
    }

    private GradientDrawable selectionBackground() {
        GradientDrawable drawable = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{
                        getContext().getColor(R.color.segment_selected_start),
                        getContext().getColor(R.color.segment_selected_end)
                });
        drawable.setShape(GradientDrawable.RECTANGLE);
        drawable.setCornerRadius(dp(22f));
        drawable.setStroke(dp(1f),
                getContext().getColor(R.color.segment_selected_stroke));
        return drawable;
    }

    private Typeface loadTypeface(int fontRes, int fallbackStyle) {
        try {
            return getResources().getFont(fontRes);
        } catch (Throwable ignored) {
            return Typeface.create(Typeface.DEFAULT, fallbackStyle);
        }
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent event) {

        return isEnabled() && !labels.isEmpty();
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (!isEnabled() || labels.isEmpty()) {
            return false;
        }
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                selectedAtDown = selected;
                downX = event.getX();
                downY = event.getY();
                dragging = false;
                cancelAnimator();
                setPressed(true);
                ViewParent downParent = getParent();
                if (downParent != null) {
                    downParent.requestDisallowInterceptTouchEvent(true);
                }
                Haptics.press(this);
                indicator.animate().cancel();
                indicator.animate().scaleX(1.035f).scaleY(0.955f)
                        .setDuration(110)
                        .setInterpolator(new android.view.animation.DecelerateInterpolator())
                        .start();
                return true;
            case MotionEvent.ACTION_MOVE: {
                float dx = event.getX() - downX;
                float dy = event.getY() - downY;
                if (!dragging && Math.abs(dy) > touchSlop && Math.abs(dy) > Math.abs(dx)) {

                    ViewParent verticalParent = getParent();
                    if (verticalParent != null) {
                        verticalParent.requestDisallowInterceptTouchEvent(false);
                    }
                }
                if (!dragging && Math.abs(dx) > touchSlop && Math.abs(dx) > Math.abs(dy)) {
                    dragging = true;
                    ViewParent moveParent = getParent();
                    if (moveParent != null) {
                        moveParent.requestDisallowInterceptTouchEvent(true);
                    }
                }
                if (dragging) {
                    float raw = (event.getX() - padding) / Math.max(1f, segmentWidth);
                    position = Math.max(0f, Math.min(labels.size() - 1f, raw));
                    int nearest = indexAt(position);
                    if (nearest != selected) {
                        selected = nearest;
                        updateTextColors();
                        Haptics.tick(this);
                    }
                    applyPosition();
                }
                return true;
            }
            case MotionEvent.ACTION_UP: {
                ViewParent upParent = getParent();
                if (upParent != null) {
                    upParent.requestDisallowInterceptTouchEvent(false);
                }
                setPressed(false);
                indicator.animate().scaleX(1f).scaleY(1f)
                        .setDuration(360)
                        .setInterpolator(new SpringInterpolator(0.50f, 2.45f))
                        .start();
                int next;
                if (dragging) {
                    next = indexAt(position);
                } else {
                    float raw = (event.getX() - padding) / Math.max(1f, segmentWidth);
                    next = indexAt(raw);
                }
                boolean changed = next != selectedAtDown;
                setSelected(next, true);
                if (!dragging && changed) {
                    Haptics.tick(this);
                }
                if (changed && listener != null) {
                    listener.onSegmentSelected(next);
                }
                dragging = false;
                return true;
            }
            case MotionEvent.ACTION_CANCEL:
                ViewParent cancelParent = getParent();
                if (cancelParent != null) {
                    cancelParent.requestDisallowInterceptTouchEvent(false);
                }
                setPressed(false);
                indicator.animate().scaleX(1f).scaleY(1f)
                        .setDuration(360)
                        .setInterpolator(new SpringInterpolator(0.50f, 2.45f))
                        .start();
                setSelected(selectedAtDown, true);
                dragging = false;
                return true;
        }
        return super.onTouchEvent(event);
    }

    private int indexAt(float raw) {
        int count = labels.size();
        if (count <= 0) {
            return 0;
        }

        int index = (int) Math.floor(raw);
        return Math.max(0, Math.min(count - 1, index));
    }

    @Override
    public boolean performClick() {
        super.performClick();
        if (labels.size() > 1) {
            int next = (selected + 1) % labels.size();
            setSelected(next, true);
            if (listener != null) {
                listener.onSegmentSelected(next);
            }
        }
        return true;
    }

    private void cancelAnimator() {
        if (animator != null) {
            animator.cancel();
            animator = null;
        }
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
