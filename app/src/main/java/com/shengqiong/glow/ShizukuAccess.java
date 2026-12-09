package com.shengqiong.glow;

import android.content.pm.PackageManager;

import rikka.shizuku.Shizuku;

final class ShizukuAccess {

    private ShizukuAccess() {
    }

    static boolean isBinderAvailable() {
        try {
            return Shizuku.pingBinder();
        } catch (Throwable ignored) {
            return false;
        }
    }

    static boolean hasPermission() {
        try {
            return isBinderAvailable()
                    && !Shizuku.isPreV11()
                    && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED;
        } catch (Throwable ignored) {
            return false;
        }
    }

    static int uid() {
        try {
            return Shizuku.getUid();
        } catch (Throwable ignored) {
            return -1;
        }
    }

    static String unavailableMessage() {
        if (!isBinderAvailable()) {
            return "未检测到 Shizuku。请先安装并启动 Shizuku，再选择「Shizuku」。";
        }
        if (!hasPermission()) {
            return "Shizuku 尚未授权给响投，请允许后再试。";
        }
        return "Shizuku 当前不可用。";
    }
}
