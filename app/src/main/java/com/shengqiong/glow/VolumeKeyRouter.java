package com.shengqiong.glow;

import android.content.Context;
import android.view.KeyEvent;

final class VolumeKeyRouter {

    private static final int STEP = 5;
    private static final long REPEAT_INTERVAL_MS = 70L;
    private static final String PREFS = "shengqiong";

    private static volatile long lastStepAt;

    private VolumeKeyRouter() {
    }

    static boolean enabled(Context context) {
        if (context == null) {
            return false;
        }
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getBoolean(CastingService.PREF_VOLUME_KEY_CONTROL, true);
    }

    static boolean isCasting() {
        CastCoordinator coordinator = CastCoordinator.get();
        return coordinator != null && coordinator.isActive();
    }

    static boolean handle(Context context, KeyEvent event) {
        if (context == null || event == null) {
            return false;
        }
        int code = event.getKeyCode();
        if (code != KeyEvent.KEYCODE_VOLUME_UP && code != KeyEvent.KEYCODE_VOLUME_DOWN) {
            return false;
        }
        if (!enabled(context) || !isCasting()) {
            return false;
        }
        if (event.getAction() == KeyEvent.ACTION_DOWN) {
            long now = android.os.SystemClock.uptimeMillis();
            if (event.getRepeatCount() == 0 || now - lastStepAt >= REPEAT_INTERVAL_MS) {
                lastStepAt = now;
                step(context, code == KeyEvent.KEYCODE_VOLUME_UP ? 1 : -1);
            }
        }
        return true;
    }

    static void step(Context context, int direction) {
        CastCoordinator coordinator = CastCoordinator.get();
        if (coordinator == null || direction == 0) {
            return;
        }
        int next = coordinator.volumePercent() + direction * STEP;
        coordinator.setVolume(Math.max(0, Math.min(100, next)));
        int percent = coordinator.volumePercent();
        VolumeHud.get().show(context, percent);
        Diag.log("volume", "音量键 " + (direction > 0 ? "+" : "-") + " → " + percent + "%");
    }
}