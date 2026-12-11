package com.shengqiong.glow;

import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.IBinder;

public final class RootTaskGuardService extends Service {

    static void start(Context context) {
        if (context == null) {
            return;
        }
        try {
            context.startService(new Intent(context, RootTaskGuardService.class));
        } catch (Throwable e) {
            Diag.log("root-guard", "启动任务守卫失败: " + e.getMessage());
        }
    }

    static void stop(Context context) {
        if (context == null) {
            return;
        }
        try {
            context.stopService(new Intent(context, RootTaskGuardService.class));
        } catch (Throwable ignored) {
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        Diag.log("root-guard", "Root 任务守卫已启动");
        return START_STICKY;
    }

    @Override
    public void onDestroy() {


        Diag.log("root-guard", "任务守卫销毁，保留投送");
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
