package com.shengqiong.glow.glass;

import com.shengqiong.glow.ThemeMode;

import android.app.Activity;
import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;

import com.shengqiong.glow.I18n;
import com.shengqiong.glow.R;

public final class GlassToast {
    private static final String TAG = "shengqiong_glass_toast";

    private GlassToast() {
    }

    public static void show(Context context, CharSequence text) {
        show(context, text, false);
    }

    public static void show(Context context, CharSequence text, boolean longDuration) {
        CharSequence translated = I18n.t(context, text);
        if (context instanceof Activity) {
            Activity activity = (Activity) context;
            if (!activity.isFinishing()) {
                showOverlay(activity, translated, longDuration);
                return;
            }
        }

    }

    private static void showOverlay(Activity activity, CharSequence text, boolean longDuration) {
        View decor = activity.getWindow().getDecorView();
        if (!(decor instanceof ViewGroup)) {
            return;
        }
        ViewGroup root = (ViewGroup) decor;
        View old = root.findViewWithTag(TAG);
        if (old != null) {
            root.removeView(old);
        }

        GlassCard card = new GlassCard(activity);
        card.setTag(TAG);
        card.setGlassRadiusDp(24f);
        boolean dark = ThemeMode.isDark(activity);
        card.setGlassTint(0xFFFFFFFF, dark ? 0.12f : 0.24f);
        card.setElevation(dp(activity, 14));
        card.setClickable(false);
        card.setFocusable(false);

        View bg = activity.findViewById(R.id.glass_backdrop);
        if (bg instanceof ViewGroup) {
            try {
                card.bind((ViewGroup) bg);
            } catch (Throwable ignored) {
            }
        }

        TextView label = new TextView(activity);
        label.setText(text);
        label.setTextColor(dark ? 0xFFFFFFFF : 0xFF000000);
        label.setTextSize(13);
        label.setIncludeFontPadding(false);
        label.setGravity(Gravity.CENTER);
        label.setMaxLines(3);
        label.setPadding(dp(activity, 18), dp(activity, 11), dp(activity, 18), dp(activity, 11));
        try {
            label.setTypeface(activity.getResources().getFont(R.font.noto_sans_sc_regular));
        } catch (Throwable ignored) {
        }
        card.addView(label, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        lp.bottomMargin = dp(activity, 100);
        root.addView(card, lp);

        card.setAlpha(0f);
        card.setScaleX(0.88f);
        card.setScaleY(0.88f);
        card.setTranslationY(dp(activity, 14));
        card.animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .translationY(0f)
                .setDuration(380)
                .setInterpolator(new SpringInterpolator(0.55f, 2.35f))
                .start();

        long delay = longDuration ? 2800L : 1700L;
        card.postDelayed(() -> {
            if (card.getParent() == null) {
                return;
            }
            card.animate()
                    .alpha(0f)
                    .scaleX(0.94f)
                    .scaleY(0.94f)
                    .translationY(dp(activity, 8))
                    .setDuration(220)
                    .setInterpolator(new android.view.animation.AccelerateInterpolator())
                    .withEndAction(() -> {
                        if (card.getParent() != null) {
                            root.removeView(card);
                        }
                    })
                    .start();
        }, delay);
    }

    private static int dp(Context context, float value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }
}
