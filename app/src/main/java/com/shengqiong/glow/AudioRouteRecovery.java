package com.shengqiong.glow;

import android.content.Context;
import android.media.AudioManager;

final class AudioRouteRecovery {

    private AudioRouteRecovery() {
    }

    static void restore(Context context) {
        if (context == null) {
            return;
        }
        AudioManager am = (AudioManager) context.getApplicationContext()
                .getSystemService(Context.AUDIO_SERVICE);
        if (am == null) {
            return;
        }
        try {
            if (am.getMode() != AudioManager.MODE_NORMAL) {
                am.setMode(AudioManager.MODE_NORMAL);
            }
        } catch (Throwable ignored) {
        }
        try {

            am.adjustStreamVolume(AudioManager.STREAM_MUSIC,
                    AudioManager.ADJUST_SAME, 0);
        } catch (Throwable ignored) {
        }
        Diag.log("root", "已请求恢复本机音频路由");
    }
}
