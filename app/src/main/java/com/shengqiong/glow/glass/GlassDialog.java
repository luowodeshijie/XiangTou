package com.shengqiong.glow.glass;

import com.shengqiong.glow.ThemeMode;

import android.app.Activity;
import java.lang.ref.WeakReference;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Build;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.shengqiong.glow.I18n;
import com.shengqiong.glow.R;

import java.util.ArrayList;
import java.util.function.IntConsumer;

public final class GlassDialog extends Dialog {

    public static final class Builder {
        private final Activity activity;
        private final ViewGroup backdrop;
        private String title;
        private String message;
        private int iconRes;
        private View content;
        private String positiveText;
        private Runnable positiveAction;
        private String negativeText;
        private Runnable negativeAction;
        private String[] items;
        private IntConsumer itemAction;
        private boolean cancelable = true;
        private boolean itemsFirst;

        public Builder(Activity activity, ViewGroup backdrop) {
            this.activity = activity;
            this.backdrop = backdrop;
        }

        public Builder icon(int resId) {
            iconRes = resId;
            return this;
        }

        public Builder title(String value) {
            title = value == null ? null : I18n.t(activity, value);
            return this;
        }

        public Builder message(String value) {
            message = value == null ? null : I18n.longMessage(activity, value);
            return this;
        }

        public Builder content(View value) {
            content = value;
            return this;
        }

        public Builder positive(String text, Runnable action) {
            positiveText = text == null ? null : I18n.t(activity, text);
            positiveAction = action;
            return this;
        }

        public Builder negative(String text, Runnable action) {
            negativeText = text == null ? null : I18n.t(activity, text);
            negativeAction = action;
            return this;
        }

        public Builder items(String[] values, IntConsumer action) {
            if (values == null) {
                items = null;
            } else {
                items = new String[values.length];
                for (int i = 0; i < values.length; i++) {
                    items[i] = I18n.t(activity, values[i]);
                }
            }
            itemAction = action;
            return this;
        }

        public Builder itemsFirst() {
            itemsFirst = true;
            return this;
        }

        public Builder cancelable(boolean value) {
            cancelable = value;
            return this;
        }

        public GlassDialog show() {
            GlassDialog dialog = new GlassDialog(activity, this);
            dialog.show();
            return dialog;
        }
    }

    private final Activity activity;
    private final ViewGroup backdrop;
    private final String title;
    private final String message;
    private final int iconRes;
    private final View content;
    private final String positiveText;
    private final Runnable positiveAction;
    private final String negativeText;
    private final Runnable negativeAction;
    private final String[] items;
    private final IntConsumer itemAction;
    private final boolean cancelable;
    private final boolean itemsFirst;
    private static final ArrayList<WeakReference<GlassDialog>> LIVE = new ArrayList<>();
    private GlassCard card;
    private boolean dismissing;

    private GlassDialog(Activity activity, Builder b) {
        super(activity, android.R.style.Theme_Translucent_NoTitleBar);
        this.activity = activity;
        this.backdrop = b.backdrop;
        this.title = b.title;
        this.message = b.message;
        this.iconRes = b.iconRes;
        this.content = b.content;
        this.positiveText = b.positiveText;
        this.positiveAction = b.positiveAction;
        this.negativeText = b.negativeText;
        this.negativeAction = b.negativeAction;
        this.items = b.items;
        this.itemAction = b.itemAction;
        this.cancelable = b.cancelable;
        this.itemsFirst = b.itemsFirst;
        setCanceledOnTouchOutside(cancelable);
        setCancelable(cancelable);
    }

    @Override
    public void show() {
        super.show();
        Window window = getWindow();
        if (window == null) {
            return;
        }
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        boolean dark = ThemeMode.isDark(activity);
        int primaryColor = dark ? 0xFFFFFFFF : 0xFF000000;
        int secondaryColor = dark ? 0xFFAEAEB2 : 0xFF3C3C43;
        window.setDimAmount(dark ? 0.38f : 0.14f);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            try {
                window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND);
                window.setBackgroundBlurRadius(dp(22));
            } catch (Throwable ignored) {

            }
        }

        FrameLayout root = new FrameLayout(activity);
        root.setPadding(dp(24), dp(72), dp(24), dp(72));

        GlassCard card = new GlassCard(activity);
        this.card = card;
        card.setGlassRadiusDp(28f);
        card.setGlassTint(0xFFFFFFFF, dark ? 0.10f : 0.12f);
        if (backdrop != null) {
            card.bind(backdrop);
        }

        LinearLayout column = new LinearLayout(activity);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setPadding(dp(22), dp(22), dp(22), dp(18));

        LinearLayout body = new LinearLayout(activity);
        body.setOrientation(LinearLayout.VERTICAL);
        int cardMax = activity.getResources().getDisplayMetrics().heightPixels - dp(144);
        MaxHeightScrollView bodyScroll = new MaxHeightScrollView(activity,
                Math.max(dp(180), cardMax - dp(116)));
        bodyScroll.setFillViewport(false);
        bodyScroll.setVerticalScrollBarEnabled(false);
        bodyScroll.setHorizontalScrollBarEnabled(false);
        bodyScroll.setVerticalFadingEdgeEnabled(false);
        bodyScroll.setHorizontalFadingEdgeEnabled(false);
        bodyScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        bodyScroll.addView(body, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        column.addView(bodyScroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        if (iconRes != 0) {
            ImageView icon = new ImageView(activity);
            icon.setImageResource(iconRes);
            icon.setColorFilter(primaryColor);
            LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(
                    dp(42), dp(42));
            iconLp.gravity = Gravity.CENTER_HORIZONTAL;
            iconLp.bottomMargin = dp(10);
            body.addView(icon, iconLp);
        }

        if (title != null && !title.isEmpty()) {
            TextView titleView = makeText(title, 20, primaryColor, true);
            body.addView(titleView, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        if (itemsFirst && items != null && items.length > 0) {
            body.addView(buildItemsList(primaryColor, dark), itemsLayoutParams());
        }

        if (message != null && !message.isEmpty()) {
            MaxHeightScrollView scroll = new MaxHeightScrollView(activity, 0);
            scroll.setFillViewport(false);
            scroll.setVerticalScrollBarEnabled(false);
            scroll.setVerticalFadingEdgeEnabled(false);
            scroll.setHorizontalFadingEdgeEnabled(false);
            scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
            TextView messageView = makeText(message, 13, secondaryColor, false);
            messageView.setLineSpacing(dp(4), 1f);
            scroll.addView(messageView, new ScrollView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = dp(10);
            body.addView(scroll, lp);
        }

        if (content != null) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = dp(12);
            body.addView(content, lp);
        }

        if (!itemsFirst && items != null && items.length > 0) {
            body.addView(buildItemsList(primaryColor, dark), itemsLayoutParams());
        }

        LinearLayout buttons = new LinearLayout(activity);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        buttons.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams buttonsLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        buttonsLp.topMargin = dp(16);
        column.addView(buttons, buttonsLp);

        if (negativeText != null && !negativeText.isEmpty()) {
            GlassButton negative = new GlassButton(activity);
            negative.setText(negativeText);
            negative.setTextSize(14);
            negative.setTextColor(activity.getColor(R.color.accent));
            negative.setPadding(dp(16), dp(10), dp(16), dp(10));
            negative.setGlassTint(0xFFFFFFFF, dark ? 0.07f : 0.08f);
            negative.bind(backdrop);
            negative.setOnClickListener(v -> {
                dismiss();
                if (negativeAction != null) {
                    negativeAction.run();
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = dp(7);
            buttons.addView(negative, lp);
        }

        if (positiveText != null && !positiveText.isEmpty()) {
            GlassButton positive = new GlassButton(activity);
            positive.setText(positiveText);
            positive.setTextSize(14);
            positive.setProminent(activity.getColor(R.color.accent), 0.36f);
            positive.setMinimumWidth(dp(78));
            positive.setPadding(dp(18), dp(10), dp(18), dp(10));
            positive.bind(backdrop);
            positive.setOnClickListener(v -> {
                dismiss();
                if (positiveAction != null) {
                    positiveAction.run();
                }
            });
            buttons.addView(positive, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        if (buttons.getChildCount() == 0) {
            column.removeView(buttons);
        }

        LIVE.add(new WeakReference<>(this));
        FrameLayout.LayoutParams cardLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cardLp.gravity = Gravity.CENTER;
        card.addView(column, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(card, cardLp);
        setContentView(root, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        I18n.translateTree(root);

        card.setAlpha(0f);
        card.setScaleX(0.88f);
        card.setScaleY(0.88f);
        card.setTranslationY(dp(18));
        card.animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .translationY(0f)
                .setDuration(430)
                .setInterpolator(new SpringInterpolator(0.55f, 2.25f))
                .start();
    }

    @Override
    public void dismiss() {
        if (dismissing) {
            return;
        }
        unregister();
        if (card != null && card.getParent() != null && isShowing()) {
            dismissing = true;
            GlassCard closing = card;
            closing.animate().cancel();
            closing.animate()
                    .alpha(0f)
                    .scaleX(0.93f)
                    .scaleY(0.93f)
                    .translationY(dp(12))
                    .setDuration(190)
                    .setInterpolator(new android.view.animation.AccelerateInterpolator())
                    .withEndAction(() -> {
                        dismissing = false;
                        card = null;
                        GlassDialog.super.dismiss();
                    })
                    .start();
        } else {
            super.dismiss();
        }
    }

    public static void refreshVisible(Activity activity) {
        ArrayList<WeakReference<GlassDialog>> stale = new ArrayList<>();
        for (WeakReference<GlassDialog> ref : new ArrayList<>(LIVE)) {
            GlassDialog dialog = ref.get();
            if (dialog == null || dialog.dismissing) {
                stale.add(ref);
                continue;
            }
            if (dialog.activity != activity || !dialog.isShowing()) {
                continue;
            }
            ViewGroup backdrop = activity.findViewById(R.id.glass_backdrop);
            dialog.refreshBackdropTree(backdrop);
        }
        LIVE.removeAll(stale);
    }

    private void refreshBackdropTree(ViewGroup backdrop) {
        View decor = getWindow() == null ? null : getWindow().peekDecorView();
        if (decor == null) {
            return;
        }
        applyBackdrop(decor, backdrop);
    }

    private void applyBackdrop(View view, ViewGroup backdrop) {
        if (view instanceof LiquidGlass) {
            LiquidGlass glass = (LiquidGlass) view;
            if (backdrop != null) {
                glass.init(backdrop);
            }
            glass.markBackdropDirty();
            return;
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                applyBackdrop(group.getChildAt(i), backdrop);
            }
        }
    }

    private void unregister() {
        ArrayList<WeakReference<GlassDialog>> stale = new ArrayList<>();
        for (WeakReference<GlassDialog> ref : LIVE) {
            GlassDialog dialog = ref.get();
            if (dialog == null || dialog == this) {
                stale.add(ref);
            }
        }
        LIVE.removeAll(stale);
    }

    private TextView makeText(String text, int sp, int color, boolean semibold) {
        TextView view = new TextView(activity);
        view.setText(text);
        view.setTextSize(sp);
        view.setTextColor(color);
        view.setIncludeFontPadding(false);
        try {
            view.setTypeface(activity.getResources().getFont(
                    semibold ? R.font.noto_sans_sc_bold : R.font.noto_sans_sc_regular));
        } catch (Throwable ignored) {
        }
        return view;
    }

    private LinearLayout.LayoutParams itemsLayoutParams() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(itemsFirst ? 4 : 12);
        lp.bottomMargin = dp(itemsFirst ? 6 : 0);
        return lp;
    }

    private LinearLayout buildItemsList(int primaryColor, boolean dark) {
        LinearLayout list = new LinearLayout(activity);
        list.setOrientation(LinearLayout.VERTICAL);
        for (int i = 0; i < items.length; i++) {
            final int index = i;
            GlassButton row = new GlassButton(activity);
            row.setText(items[i]);
            row.setTextSize(14);
            row.setTextColor(primaryColor);
            row.setPadding(dp(16), 0, dp(16), 0);
            row.setContentGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            row.setGlassTint(0xFFFFFFFF, dark ? 0.08f : 0.10f);
            row.bind(backdrop);
            row.setOnClickListener(v -> {
                dismiss();
                if (itemAction != null) {
                    itemAction.accept(index);
                }
            });
            LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
            rowLp.bottomMargin = dp(3);
            list.addView(row, rowLp);
        }
        return list;
    }

    private int dp(float value) {
        return Math.round(value * activity.getResources().getDisplayMetrics().density);
    }

    private static final class MaxHeightScrollView extends ScrollView {
        private final int maxHeightPx;

        MaxHeightScrollView(Context context, int maxHeightPx) {
            super(context);
            this.maxHeightPx = maxHeightPx > 0 ? maxHeightPx
                    : Math.round(320 * getResources().getDisplayMetrics().density);
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int maxSpec = MeasureSpec.makeMeasureSpec(maxHeightPx, MeasureSpec.AT_MOST);
            super.onMeasure(widthMeasureSpec, maxSpec);
        }
    }
}
