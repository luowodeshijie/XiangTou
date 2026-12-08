package com.shengqiong.glow.glass;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.PorterDuff;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.shengqiong.glow.R;

import java.util.ArrayList;
import java.util.List;

public class LiquidTabBar extends GlassCard {

    public interface OnTabSelectedListener {
        void onTabSelected(int index);
    }

    public static final class Tab {
        final int iconRes;
        final String label;

        public Tab(int iconRes, String label) {
            this.iconRes = iconRes;
            this.label = label;
        }
    }

    private final int selectedColor;
    private final int unselectedColor;

    private final List<Tab> tabs = new ArrayList<>();
    private final List<LinearLayout> tabViews = new ArrayList<>();
    private final List<ImageView> icons = new ArrayList<>();
    private final List<TextView> labels = new ArrayList<>();

    private final View indicator;
    private final LinearLayout strip;
    private final int touchSlop;
    private OnTabSelectedListener listener;
    private int selected = 0;
    private int tabWidth = 1;
    private int padding;
    private float downX;
    private float lastMoveX;
    private long lastMoveTime;
    private float dragVelocity;
    private boolean dragging;
    private ValueAnimator indicatorAnimator;

    public LiquidTabBar(Context context) {
        this(context, null);
    }

    public LiquidTabBar(Context context, AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public LiquidTabBar(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        boolean dark = isNight(context);

        selectedColor = dark ? 0xFF0A84FF : 0xFF007AFF;
        unselectedColor = dark ? 0xA6EBEBF5 : 0xA61C1C1E;
        padding = dp(6);
        touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        setClickable(true);
        setFocusable(true);

        indicator = new View(context);
        indicator.setBackgroundResource(R.drawable.bg_nav_indicator);
        indicator.setElevation(dp(3));
        addView(indicator, new FrameLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT));

        strip = new LinearLayout(context);
        strip.setOrientation(LinearLayout.HORIZONTAL);
        strip.setGravity(Gravity.CENTER);
        strip.setPadding(padding, 0, padding, 0);
        addView(strip, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    public void setTabs(List<Tab> values) {
        tabs.clear();
        tabs.addAll(values);
        strip.removeAllViews();
        tabViews.clear();
        icons.clear();
        labels.clear();

        for (int i = 0; i < tabs.size(); i++) {
            Tab tab = tabs.get(i);

            LinearLayout item = new LinearLayout(getContext());
            item.setOrientation(LinearLayout.VERTICAL);
            item.setGravity(Gravity.CENTER);
            item.setPadding(0, dp(7), 0, dp(6));
            item.setClickable(false);

            ImageView icon = new ImageView(getContext());
            icon.setImageResource(tab.iconRes);
            icon.setColorFilter(unselectedColor, PorterDuff.Mode.SRC_IN);
            item.addView(icon, new LinearLayout.LayoutParams(dp(22), dp(22)));

            TextView label = new TextView(getContext());
            label.setText(tab.label);
            label.setTextSize(10);
            label.setTextColor(unselectedColor);
            label.setIncludeFontPadding(false);
            label.setGravity(Gravity.CENTER);
            try {
                label.setTypeface(getResources().getFont(R.font.noto_sans_sc_bold));
            } catch (Throwable ignored) {
            }
            LinearLayout.LayoutParams labelLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            labelLp.topMargin = dp(2);
            item.addView(label, labelLp);

            LinearLayout.LayoutParams itemLp = new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.MATCH_PARENT, 1f);
            strip.addView(item, itemLp);
            tabViews.add(item);
            icons.add(icon);
            labels.add(label);
        }
        selected = 0;
        post(() -> {
            layoutIndicator();
            updateTints();
        });
    }

    public void setOnTabSelectedListener(OnTabSelectedListener value) {
        listener = value;
    }

    public void setSelectedTab(int index) {
        setSelectedTab(index, false);
    }

    public void setSelectedTab(int index, boolean animate) {
        if (animate) {
            select(index, true, false);
        } else {
            select(index, false, false);
            resetPill();
        }
    }

    public int getSelectedTab() {
        return selected;
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        layoutIndicator();
    }

    private void layoutIndicator() {
        if (tabs.isEmpty() || getWidth() == 0) {
            return;
        }
        int count = tabs.size();
        tabWidth = Math.max(1, (getWidth() - padding * 2) / count);
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) indicator.getLayoutParams();
        lp.width = tabWidth;
        lp.height = ViewGroup.LayoutParams.MATCH_PARENT;
        lp.topMargin = padding;
        lp.bottomMargin = padding;
        lp.gravity = Gravity.START | Gravity.CENTER_VERTICAL;
        indicator.setLayoutParams(lp);
        indicator.setPivotX(tabWidth / 2f);
        indicator.setPivotY(getHeight() / 2f);
        indicator.setTranslationX(padding + selected * tabWidth);
    }

    private void select(int index, boolean animate, boolean notify) {
        if (tabs.isEmpty()) {
            return;
        }
        int next = Math.max(0, Math.min(tabs.size() - 1, index));
        boolean changed = next != selected;
        selected = next;
        float targetX = padding + selected * tabWidth;
        cancelIndicatorAnimator();
        if (animate && isAttachedToWindow()) {
            indicatorAnimator = ValueAnimator.ofFloat(indicator.getTranslationX(), targetX);

            indicatorAnimator.setDuration(500);
            indicatorAnimator.setInterpolator(new SpringInterpolator(0.50f, 1.95f));
            indicatorAnimator.addUpdateListener(a -> {
                float x = (float) a.getAnimatedValue();
                float max = Math.max(padding, getWidth() - padding - tabWidth);
                indicator.setTranslationX(Math.max(padding, Math.min(max, x)));
            });
            indicatorAnimator.start();
            animatePillRelease();
        } else {
            indicator.setTranslationX(targetX);
        }
        updateTints();
        if (changed && animate) {
            bounceTab(selected);
            if (notify) {
                performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            }
        } else if (notify && animate) {
            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        }
        if (notify && listener != null) {
            listener.onTabSelected(selected);
        }
    }

    private void animatePillRelease() {
        indicator.animate()
                .scaleX(1f)
                .scaleY(1f)
                .translationY(0f)
                .setDuration(440)
                .setInterpolator(new SpringInterpolator(0.53f, 2.15f))
                .start();
    }

    private void bounceTab(int index) {
        if (index < 0 || index >= tabViews.size()) {
            return;
        }
        View item = tabViews.get(index);
        item.animate().cancel();
        item.setScaleX(0.92f);
        item.setScaleY(0.92f);
        item.animate()
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(470)
                .setInterpolator(new SpringInterpolator(0.48f, 2.55f))
                .start();
    }

    private void resetPill() {
        cancelIndicatorAnimator();
        indicator.animate().cancel();
        indicator.setScaleX(1f);
        indicator.setScaleY(1f);
        indicator.setTranslationY(0f);
    }

    private void cancelIndicatorAnimator() {
        if (indicatorAnimator != null) {
            indicatorAnimator.cancel();
            indicatorAnimator = null;
        }
    }

    private void updateTints() {
        for (int i = 0; i < icons.size(); i++) {
            boolean active = i == selected;
            int color = active ? selectedColor : unselectedColor;
            icons.get(i).setColorFilter(color, PorterDuff.Mode.SRC_IN);
            labels.get(i).setTextColor(color);
        }
    }

    private void updateTints(int previewIndex) {
        for (int i = 0; i < icons.size(); i++) {
            boolean active = i == previewIndex;
            int color = active ? selectedColor : unselectedColor;
            icons.get(i).setColorFilter(color, PorterDuff.Mode.SRC_IN);
            labels.get(i).setTextColor(color);
        }
    }

    private int indexAt(float x) {
        if (tabs.isEmpty()) {
            return 0;
        }
        int index = (int) ((x - padding) / Math.max(1, tabWidth));
        return Math.max(0, Math.min(tabs.size() - 1, index));
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (tabs.isEmpty()) {
            return super.onTouchEvent(event);
        }
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = event.getX();
                lastMoveX = downX;
                lastMoveTime = SystemClock.uptimeMillis();
                dragVelocity = 0f;
                dragging = false;
                cancelIndicatorAnimator();
                indicator.animate().cancel();

                indicator.animate()
                        .scaleX(1.025f)
                        .scaleY(0.965f)
                        .setDuration(130)
                        .setInterpolator(new DecelerateInterpolator())
                        .start();
                if (getParent() != null) {
                    getParent().requestDisallowInterceptTouchEvent(true);
                }
                return true;
            case MotionEvent.ACTION_MOVE:
                long now = SystemClock.uptimeMillis();
                long dt = Math.max(1, now - lastMoveTime);
                float dx = event.getX() - lastMoveX;
                dragVelocity = Math.abs(dx) / dt;
                if (!dragging && Math.abs(event.getX() - downX) > touchSlop) {
                    dragging = true;
                }
                if (dragging) {
                    float half = tabWidth / 2f;
                    float x = Math.max(padding + half,
                            Math.min(getWidth() - padding - half, event.getX()));
                    indicator.setTranslationX(x - half);

                    float stretch = Math.min(0.17f, 0.035f + dragVelocity * 0.06f);
                    indicator.setScaleX(1f + stretch);
                    indicator.setScaleY(1f - stretch * 0.52f);
                    updateTints(indexAt(x));
                }
                lastMoveX = event.getX();
                lastMoveTime = now;
                return true;
            case MotionEvent.ACTION_UP:
                select(indexAt(event.getX()), true, true);
                if (getParent() != null) {
                    getParent().requestDisallowInterceptTouchEvent(false);
                }
                performClick();
                return true;
            case MotionEvent.ACTION_CANCEL:
                select(selected, true, false);
                if (getParent() != null) {
                    getParent().requestDisallowInterceptTouchEvent(false);
                }
                return true;
            default:
                return super.onTouchEvent(event);
        }
    }

    @Override
    public boolean performClick() {
        super.performClick();
        return true;
    }

    @Override
    protected void onDetachedFromWindow() {
        cancelIndicatorAnimator();
        indicator.animate().cancel();
        super.onDetachedFromWindow();
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
