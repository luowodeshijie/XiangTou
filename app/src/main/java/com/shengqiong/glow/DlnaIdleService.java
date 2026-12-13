package com.shengqiong.glow;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

public class DlnaIdleService extends Service {

    static final String ACTION_FINISH = "com.shengqiong.glow.oss.action.DLNA_FINISH";

    private static final String CHANNEL_ID = "shengqiong_dlna_idle";
    private static final int NOTIFICATION_ID = 0x0A1D;

    private volatile String detail = "在音乐 App 里选择「响投 (HomePod)」";
    private volatile String lastTitle = "";
    private final Handler handler = new Handler(Looper.getMainLooper());

    static void ensureStarted(Context context) {
        if (context == null) {
            return;
        }
        try {
            Intent intent = new Intent(context, DlnaIdleService.class);
            if (Build.VERSION.SDK_INT >= 26) {
                context.startForegroundService(intent);
            } else {
                context.startService(intent);
            }
        } catch (Throwable e) {
            Diag.log("dlna", "启动待机服务失败: " + e.getMessage());
        }
    }

    static void finish(Context context) {
        if (context == null) {
            return;
        }
        try {
            context.stopService(new Intent(context, DlnaIdleService.class));
        } catch (Throwable ignored) {
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        Diag.log("dlna", "待机服务收到启动指令");
        if (intent != null && ACTION_FINISH.equals(intent.getAction())) {
            stopForeground(true);
            stopSelf();
            return START_NOT_STICKY;
        }
        startForegroundCompat();
        DlnaBridge.setAttachListener(() ->
                handler.postDelayed(this::refreshPlayingDetail, 900L));
        DlnaBridge.start(this, new DlnaRenderer.Listener() {
            @Override
            public void onTransport(String state, String title, String artist, long durationMs) {
                lastTitle = title == null ? "" : title;
                if (DlnaPlayer.STATE_PLAYING.equals(state)) {
                    refreshPlayingDetail();
                } else if (DlnaPlayer.STATE_PAUSED.equals(state)) {
                    detail = title == null || title.isEmpty()
                            ? "已暂停" : "已暂停 · " + title;
                    updateNotification();
                } else {
                    detail = "在音乐 App 里选择「响投 (HomePod)」";
                    updateNotification();
                }
            }

            @Override
            public void onError(String message) {
                Diag.log("dlna", "待机播放错误: " + message);
                detail = message == null ? "DLNA 播放失败" : message;
                updateNotification();
            }

            @Override
            public int getVolume() {
                CastCoordinator coordinator = CastCoordinator.get();
                if (coordinator.isActive() && !coordinator.isStarting()) {
                    return coordinator.volumePercent();
                }
                return 50;
            }

            @Override
            public void setVolume(int percent) {
                CastCoordinator coordinator = CastCoordinator.get();
                if (coordinator.isActive() && !coordinator.isStarting()) {
                    coordinator.setVolume(percent);
                }
            }
        });
        return START_STICKY;
    }

    private void refreshPlayingDetail() {
        CastCoordinator coordinator = CastCoordinator.get();
        boolean connected = coordinator.isActive() && !coordinator.isStarting();
        if (!connected) {
            detail = "已收到投送 · 点此返回响投，把声音投送至 HomePod";
        } else {
            detail = lastTitle.isEmpty() ? "正在投送" : "正在投送 · " + lastTitle;
        }
        updateNotification();
    }

    private void startForegroundCompat() {
        Notification notification = buildNotification();
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(NOTIFICATION_ID, notification,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
            } else {
                startForeground(NOTIFICATION_ID, notification);
            }
        } catch (Throwable e) {
            Diag.log("dlna", "待机前台通知失败: " + e.getMessage());
            try {
                startForeground(NOTIFICATION_ID, notification);
            } catch (Throwable ignored) {
            }
        }
    }

    private Notification buildNotification() {
        NotificationManager manager =
                (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(CHANNEL_ID,
                    I18n.t(this, "DLNA 投送"), NotificationManager.IMPORTANCE_LOW);
            channel.setDescription(I18n.t(this, "DLNA 待机与投送状态"));
            manager.createNotificationChannel(channel);
        }
        Intent open = new Intent(this, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pending = PendingIntent.getActivity(this, 0, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder builder = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? new Notification.Builder(this, CHANNEL_ID)
                : new Notification.Builder(this);
        builder.setSmallIcon(R.drawable.ic_homepod)
                .setContentTitle(I18n.t(this, "响投 · DLNA"))
                .setContentText(I18n.t(this, detail))
                .setContentIntent(pending)
                .setOngoing(true)
                .setShowWhen(false)
                .setCategory(Notification.CATEGORY_SERVICE);
        return builder.build();
    }

    private void updateNotification() {
        NotificationManager manager =
                (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager == null) {
            return;
        }
        try {
            manager.notify(NOTIFICATION_ID, buildNotification());
        } catch (Throwable ignored) {
        }
    }

    @Override
    public void onDestroy() {
        Diag.log("dlna", "DLNA 待机服务结束");
        DlnaBridge.stop();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
