package com.shengqiong.glow.glass;

import android.view.HapticFeedbackConstants;
import android.view.View;

public final class Haptics {
    private Haptics() {
    }

    public static void tick(View view) {
        if (view != null) {
            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        }
    }

    public static void press(View view) {
        if (view != null) {
            view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
        }
    }
}
