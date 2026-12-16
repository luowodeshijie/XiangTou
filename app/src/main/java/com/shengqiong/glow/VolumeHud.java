package com.shengqiong.glow;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;

final class VolumeHud {

    private static final long HOLD_MS = 1300L;
    private static final long FADE_MS = 180L;
    private static final int SIZE_DP = 152;
    private static final int SEGMENTS = 16;
    private static final VolumeHud INSTANCE = new VolumeHud();

    static VolumeHud get() {
        return INSTANCE;
    }

    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable fadeOut = this::fadeOutNow;

    private WindowManager windowManager;
    private HudView view;
    private boolean attached;

    private VolumeHud() {
    }

    void show(Context context, int percent) {
        if (context == null) {
            return;
        }
        if (!context.getSharedPreferences("shengqiong", Context.MODE_PRIVATE)
                .getBoolean(CastingService.PREF_VOLUME_HUD, true)) {
            return;
        }
        Context app = context.getApplicationContext();
        int value = Math.max(0, Math.min(100, percent));
        main.post(() -> showOnMain(app, value));
    }

    void dismiss() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            main.post(this::dismissNow);
            return;
        }
        dismissNow();
    }

    private void showOnMain(Context context, int percent) {
        if (!Settings.canDrawOverlays(context)) {
            return;
        }
        if (windowManager == null) {
            windowManager = (WindowManager) context.getSystemService(Context.WINDOW_SERVICE);
        }
        if (windowManager == null) {
            return;
        }
        if (view == null) {
            view = new HudView(context);
        }
        view.setPercent(percent, attached);
        if (!attached) {
            try {
                windowManager.addView(view, params(context));
                attached = true;
            } catch (Throwable e) {
                Diag.log("hud", "音量浮窗添加失败: " + e.getMessage());
                return;
            }
        }
        view.animate().cancel();
        view.setAlpha(1f);
        main.removeCallbacks(fadeOut);
        main.postDelayed(fadeOut, HOLD_MS);
    }

    private void fadeOutNow() {
        if (!attached || view == null) {
            return;
        }
        view.animate().alpha(0f).setDuration(FADE_MS).withEndAction(this::detach);
    }

    private void dismissNow() {
        main.removeCallbacks(fadeOut);
        if (view != null) {
            view.animate().cancel();
        }
        detach();
    }

    private void detach() {
        if (!attached || view == null || windowManager == null) {
            return;
        }
        attached = false;
        try {
            windowManager.removeViewImmediate(view);
        } catch (Throwable ignored) {
        }
    }

    private WindowManager.LayoutParams params(Context context) {
        WindowManager.LayoutParams p = new WindowManager.LayoutParams();
        p.type = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY;
        p.format = PixelFormat.TRANSLUCENT;
        p.flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL;
        p.gravity = Gravity.CENTER;
        p.width = dp(context, SIZE_DP);
        p.height = dp(context, SIZE_DP);
        return p;
    }

    private static int dp(Context context, int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }

    private static final class HudView extends View {

        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final Rect iconRect = new Rect();
        private final float density;
        private final Drawable icon;
        private float shown;
        private ValueAnimator animator;

        HudView(Context context) {
            super(context);
            density = context.getResources().getDisplayMetrics().density;
            Drawable loaded = null;
            try {
                PackageManager pm = context.getPackageManager();
                loaded = pm.getApplicationIcon(context.getPackageName());
            } catch (Throwable ignored) {
            }
            icon = loaded;
            textPaint.setTextAlign(Paint.Align.CENTER);
            textPaint.setTextSize(18f * density);
            textPaint.setFakeBoldText(true);
            textPaint.setColor(0xF2FFFFFF);
            setLayerType(View.LAYER_TYPE_SOFTWARE, null);
        }

        void setPercent(int percent, boolean animate) {
            float target = Math.max(0, Math.min(100, percent));
            if (animator != null) {
                animator.cancel();
            }
            if (!animate) {
                shown = target;
                invalidate();
                return;
            }
            animator = ValueAnimator.ofFloat(shown, target);
            animator.setDuration(130L);
            animator.addUpdateListener(a -> {
                shown = (float) a.getAnimatedValue();
                invalidate();
            });
            animator.start();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth();
            float h = getHeight();
            float radius = 32f * density;

            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xE01E1E20);
            rect.set(0f, 0f, w, h);
            canvas.drawRoundRect(rect, radius, radius, paint);

            paint.setColor(0x12FFFFFF);
            rect.set(0.5f * density, 0.5f * density, w - 0.5f * density, h - 0.5f * density);
            canvas.drawRoundRect(rect, radius, radius, paint);

            int level = Math.round(shown);
            drawIcon(canvas, w, h);
            drawPercent(canvas, w, h, level);
            drawSegments(canvas, w, h, level);
        }

        private void drawIcon(Canvas canvas, float w, float h) {
            if (icon == null) {
                return;
            }
            float size = 46f * density;
            float cx = w / 2f;
            float top = h * 0.16f;
            iconRect.set(Math.round(cx - size / 2f), Math.round(top),
                    Math.round(cx + size / 2f), Math.round(top + size));
            icon.setBounds(iconRect);
            icon.draw(canvas);
        }

        private void drawPercent(Canvas canvas, float w, float h, int level) {
            float baseline = h * 0.62f;
            canvas.drawText(level + "%", w / 2f, baseline, textPaint);
        }

        private void drawSegments(Canvas canvas, float w, float h, int level) {
            float margin = 22f * density;
            float gap = 3f * density;
            float height = 5f * density;
            float top = h - 30f * density;
            float usable = w - margin * 2f - gap * (SEGMENTS - 1);
            float segWidth = usable / SEGMENTS;
            int filled = Math.round(level * SEGMENTS / 100f);
            paint.setStyle(Paint.Style.FILL);
            for (int i = 0; i < SEGMENTS; i++) {
                float left = margin + i * (segWidth + gap);
                paint.setColor(i < filled ? 0xF2FFFFFF : 0x3DFFFFFF);
                rect.set(left, top, left + segWidth, top + height);
                canvas.drawRoundRect(rect, height / 2f, height / 2f, paint);
            }
        }
    }
}