package com.shengqiong.glow.glass;

import android.view.MotionEvent;
import android.view.View;

public final class JellyPress {
    private JellyPress() {
    }

    public static void attach(View view) {
        if (view == null) {
            return;
        }
        view.setOnTouchListener((v, event) -> {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    Haptics.press(v);
                    v.animate().cancel();
                    v.animate().scaleX(0.975f).scaleY(0.975f)
                            .setDuration(110)
                            .setInterpolator(new android.view.animation.DecelerateInterpolator())
                            .start();
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    v.animate().cancel();
                    v.animate().scaleX(1f).scaleY(1f)
                            .setDuration(430)
                            .setInterpolator(new SpringInterpolator(0.50f, 2.45f))
                            .start();
                    break;
                default:
                    break;
            }
            return false;
        });
    }
}
