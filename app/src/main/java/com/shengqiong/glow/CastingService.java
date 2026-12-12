package com.shengqiong.glow;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.net.wifi.WifiManager;
import android.graphics.drawable.Icon;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;

import java.lang.ref.WeakReference;

public class CastingService extends Service {

    public static final String ACTION_START = "com.shengqiong.glow.oss.action.START";
    public static final String ACTION_STOP = "com.shengqiong.glow.oss.action.STOP";
    public static final String ACTION_LOCAL_OUTPUT =
            "com.shengqiong.glow.oss.action.LOCAL_OUTPUT";
    public static final String ACTION_SET_SYSTEM_ROUTE =
            "com.shengqiong.glow.oss.action.SET_SYSTEM_ROUTE";
    public static final String ACTION_VOLUME_UP =
            "com.shengqiong.glow.oss.action.VOLUME_UP";
    public static final String ACTION_VOLUME_DOWN =
            "com.shengqiong.glow.oss.action.VOLUME_DOWN";
    public static final String EXTRA_SYSTEM_ROUTE = "system_route";
    public static final String PREF_SYSTEM_MEDIA_OUTPUT = "system_media_output";
    public static final String PREF_NOTIFICATION_VOLUME =
            "notification_volume_enabled";
    public static final String PREF_VOLUME_KEY_CONTROL =
            "volume_key_control_enabled";
    public static final String PREF_ALAC_COMPRESSION =
            "alac_compression_enabled";

    public static final String EXTRA_HOST = "host";
    public static final String EXTRA_PORT = "port";
    public static final String EXTRA_NAME = "name";
    public static final String EXTRA_MODEL = "model";
    public static final String EXTRA_CN = "cn";
    public static final String EXTRA_ET = "et";
    public static final String EXTRA_TXT = "txt";
    public static final String EXTRA_INTERNAL = "internal";
    public static final String EXTRA_SHIZUKU = "shizuku_audio";
    public static final String EXTRA_ROOT = "root_audio";
    public static final String EXTRA_DLNA = "dlna_audio";
    public static final String EXTRA_RESULT_CODE = "result_code";
    public static final String EXTRA_RESULT_DATA = "result_data";
    public static final String EXTRA_LATENCY = "latency";
    public static final String EXTRA_DEVICES = "devices";
    public static final String EXTRA_STEREO = "stereo_split";
    public static final String EXTRA_SWAP_STEREO = "swap_stereo";
    public static final String EXTRA_CHANNEL_LAYOUT = "channel_layout";
    public static final String EXTRA_CHANNEL_DELAY_MS = "channel_delay_ms";
    public static final String EXTRA_GLOW = "sound_glow";

    public static volatile boolean RUNNING;

    private static final String CHANNEL_ID = "shengqiong_casting";
    private static final int NOTIFICATION_ID = 0x0A1C;
    private static WeakReference<CastingService> INSTANCE =
            new WeakReference<>(null);

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private MediaProjection projection;
    private MediaProjection.Callback projectionCallback;
    private CastMediaSession mediaSession;
    private volatile boolean rootMode;
    private volatile boolean shizukuMode;
    private volatile boolean dlnaMode;
    private volatile boolean cleanedUp;
    private int pushCount;

    private final Runnable progressTicker = new Runnable() {
        @Override
        public void run() {
            CastMediaSession session = mediaSession;
            if (session == null || !CastCoordinator.get().isActive()) {
                return;
            }
            CastCoordinator c = CastCoordinator.get();
            session.updateProgress(c.isSourcePlaying(),
                    c.metaPositionMs(),
                    c.metaDurationMs());
            pushCount++;
            if (c.isDlnaProgress() && pushCount % 40 == 0) {
                c.pushDlnaProgress();
            }
            mainHandler.postDelayed(this, 250L);
        }
    };
    private volatile boolean foregroundStarted;
    private String notificationName;
    private WifiManager.WifiLock lowLatencyWifiLock;
    private PowerManager.WakeLock cpuWakeLock;

    @Override
    public void onCreate() {
        super.onCreate();
        RUNNING = true;
        INSTANCE = new WeakReference<>(this);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null) {
            if (foregroundStarted) {
                Diag.log("service", "服务被系统重建，保持前台状态");
                acquireCpuWakeLock();
                return START_STICKY;
            }
            Diag.log("service", "空 intent 且无投送，停止服务");
            stopSelf();
            return START_NOT_STICKY;
        }
        if (ACTION_VOLUME_UP.equals(intent.getAction())
                || ACTION_VOLUME_DOWN.equals(intent.getAction())) {
            if (CastCoordinator.get().isActive()
                    && !CastCoordinator.get().isStarting()) {
                int direction = ACTION_VOLUME_UP.equals(intent.getAction()) ? 5 : -5;
                int next = Math.max(0, Math.min(100,
                        CastCoordinator.get().volumePercent() + direction));
                CastCoordinator.get().setVolume(next);
                if (mediaSession != null) {
                    mediaSession.refreshVolume();
                }
                Diag.log("service", "通知中心音量: " + next + "%");
            }
            return START_NOT_STICKY;
        }
        if (ACTION_STOP.equals(intent.getAction())) {
            Diag.log("service", "收到停止指令");
            mainHandler.removeCallbacks(progressTicker);
            stopCastAndRestore();
            stopForeground(true);
            stopSelf();
            return START_NOT_STICKY;
        }
        if (ACTION_LOCAL_OUTPUT.equals(intent.getAction())) {
            Diag.log("service", "通知栏切回本机音频");
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                HomePodRouteProviderService.selectLocalOutput(this);
            }
            CastCoordinator.get().suspendForSystemOutput("通知栏切回本机音频");
            return START_NOT_STICKY;
        }
        if (ACTION_SET_SYSTEM_ROUTE.equals(intent.getAction())) {
            boolean enabled = intent.getBooleanExtra(EXTRA_SYSTEM_ROUTE, false);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                if (enabled) {
                    HomePodRouteBridge.start(this);
                } else {
                    HomePodRouteBridge.stop(this);
                }
            }
            Diag.log("service", "系统媒体输出: " + (enabled ? "开" : "关"));
            return START_NOT_STICKY;
        }
        if (!ACTION_START.equals(intent.getAction())) {
            return START_NOT_STICKY;
        }

        boolean internal = intent.getBooleanExtra(EXTRA_INTERNAL, true);
        boolean root = intent.getBooleanExtra(EXTRA_ROOT, false);
        boolean shizuku = intent.getBooleanExtra(EXTRA_SHIZUKU, false);
        boolean dlna = intent.getBooleanExtra(EXTRA_DLNA, false);
        rootMode = root;
        shizukuMode = shizuku;
        dlnaMode = dlna;
        cleanedUp = false;
        if (root) {
            RootTaskGuardService.start(this);
        } else {
            RootTaskGuardService.stop(this);
        }
        String requestedName = intent.getStringExtra(EXTRA_NAME);
        if (dlna) {
            if (mediaSession == null) {
                mediaSession = new CastMediaSession(this, requestedName);
            } else {
                mediaSession.updateTarget(requestedName);
            }
        } else if (mediaSession != null) {
            mediaSession.release();
            mediaSession = null;
        }
        startForegroundCompat(internal, root, shizuku, dlna, requestedName);
        acquireCpuWakeLock();
        mainHandler.removeCallbacks(progressTicker);
        mainHandler.postDelayed(progressTicker, 400L);

        if (internal) {
            int resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, 0);
            Intent resultData = intent.getParcelableExtra(EXTRA_RESULT_DATA);
            if (resultData != null) {
                try {
                    MediaProjectionManager manager =
                            (MediaProjectionManager) getSystemService(Context.MEDIA_PROJECTION_SERVICE);
                    projection = manager.getMediaProjection(resultCode, resultData);
                    projectionCallback = new MediaProjection.Callback() {
                        @Override
                        public void onStop() {
                            Diag.log("service", "系统回收了录屏权限");
                            CastCoordinator.get().stop();
                            stopSelf();
                        }
                    };
                    projection.registerCallback(projectionCallback, new Handler(Looper.getMainLooper()));
                } catch (Exception e) {
                    Diag.log("service", "获取 MediaProjection 失败: " + e);
                }
            }
        }

        int latency = intent.getIntExtra(EXTRA_LATENCY, 110250);
        java.util.List<DeviceScanner.Device> targets = new java.util.ArrayList<>();
        String[] encoded = intent.getStringArrayExtra(EXTRA_DEVICES);
        if (encoded != null) {
            for (String entry : encoded) {
                if (entry == null) {
                    continue;
                }
                String[] f = entry.split("\u0001", -1);
                if (f.length < 7) {
                    continue;
                }
                int port;
                try {
                    port = Integer.parseInt(f[2]);
                } catch (Exception e) {
                    continue;
                }
                targets.add(new DeviceScanner.Device(f[0], f[1], port, f[3], f[4], f[5], f[6],
                        false, f.length > 7 && "1".equals(f[7])));
            }
        }
        if (targets.isEmpty()) {
            String host = intent.getStringExtra(EXTRA_HOST);
            if (host == null || host.trim().isEmpty()) {
                Diag.log("service", "启动参数缺少设备地址");
                stopSelf();
                return START_NOT_STICKY;
            }
            targets.add(new DeviceScanner.Device(
                    intent.getStringExtra(EXTRA_NAME),
                    host,
                    intent.getIntExtra(EXTRA_PORT, 5000),
                    intent.getStringExtra(EXTRA_MODEL),
                    intent.getStringExtra(EXTRA_CN),
                    intent.getStringExtra(EXTRA_ET),
                    intent.getStringExtra(EXTRA_TXT)));
        }
        boolean splitStereo = intent.getBooleanExtra(EXTRA_STEREO, false) && targets.size() == 2;
        boolean swapStereo = splitStereo && intent.getBooleanExtra(EXTRA_SWAP_STEREO, false);
        int channelLayout = intent.getIntExtra(EXTRA_CHANNEL_LAYOUT,
                splitStereo ? ChannelLayout.STEREO : ChannelLayout.MULTI);
        int channelDelayMs = intent.getIntExtra(EXTRA_CHANNEL_DELAY_MS, 0);
        CastCoordinator.get().setGlowEnabled(intent.getBooleanExtra(EXTRA_GLOW, true));
        CastCoordinator.get().start(this, targets, internal, root, shizuku, projection,
                latency, channelLayout, channelDelayMs, swapStereo, dlna);
        acquireLowLatencyWifiLock();
        notificationName = CastCoordinator.get().targetName();
        updateNotification();
        if (mediaSession != null) {
            mediaSession.updateTarget(CastCoordinator.get().targetName());
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {

            boolean systemRoute = getSharedPreferences("shengqiong", MODE_PRIVATE)
                    .getBoolean(PREF_SYSTEM_MEDIA_OUTPUT, false);
            if (systemRoute) {
                HomePodRouteBridge.start(this);
            } else {
                HomePodRouteBridge.stop(this);
            }
        }
        return START_STICKY;
    }

    private void startForegroundCompat(boolean internal, boolean root, boolean shizuku,
                                       boolean dlna, String name) {
        notificationName = name;
        Notification notification = buildNotification();
        int type;
        if (internal) {
            type = ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION;
        } else if (dlna) {
            type = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
                    ? ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK : 0;
        } else if (root || shizuku) {
            type = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
                    ? ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK : 0;
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            type = ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE;
        } else {
            type = 0;
        }
        try {
            startForeground(NOTIFICATION_ID, notification, type);
        } catch (Exception e) {
            Diag.log("service", "带类型的 startForeground 失败，回退普通通知: " + e);
            startForeground(NOTIFICATION_ID, notification);
        }
        foregroundStarted = true;
    }

    private Notification buildNotification() {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(CHANNEL_ID,
                    "AirPlay 投送", NotificationManager.IMPORTANCE_LOW);
            channel.setDescription("投送进行中的常驻通知");
            if (nm != null) {
                nm.createNotificationChannel(channel);
            }
        }

        boolean volumeControls = getSharedPreferences("shengqiong", MODE_PRIVATE)
                .getBoolean(PREF_NOTIFICATION_VOLUME, true);
        int volume = CastCoordinator.get().volumePercent();

        Intent stopIntent = new Intent(this, CastingService.class).setAction(ACTION_STOP);
        PendingIntent stopPending = PendingIntent.getService(this, 1, stopIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Intent localIntent = new Intent(this, CastingService.class).setAction(ACTION_LOCAL_OUTPUT);
        PendingIntent localPending = PendingIntent.getService(this, 3, localIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Intent openIntent = new Intent(this, MainActivity.class)
                .setAction(MainActivity.ACTION_OPEN_PLAYER)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent openPending = PendingIntent.getActivity(this, 2, openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Notification.Builder builder = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? new Notification.Builder(this, CHANNEL_ID)
                : new Notification.Builder(this);
        String target = notificationName == null || notificationName.trim().isEmpty()
                ? "AirPlay 音频输出" : ("目标：" + notificationName);
        builder.setSmallIcon(R.drawable.ic_homepod)
                .setContentTitle("响投正在投送")
                .setContentText(volumeControls ? target + " · 音量 " + volume + "%" : target)
                .setSubText(volumeControls ? "通知中心音量控制" : null)
                .setContentIntent(openPending)
                .setCategory(Notification.CATEGORY_TRANSPORT)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setShowWhen(false);

        Notification.Action localAction = new Notification.Action.Builder(
                Icon.createWithResource(this, android.R.drawable.stat_sys_headset),
                "切回本机", localPending).build();
        Notification.Action stopAction = new Notification.Action.Builder(
                Icon.createWithResource(this, android.R.drawable.stat_sys_headset),
                "停止", stopPending).build();
        if (volumeControls) {
            Intent downIntent = new Intent(this, CastingService.class)
                    .setAction(ACTION_VOLUME_DOWN);
            PendingIntent downPending = PendingIntent.getService(this, 4, downIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            Intent upIntent = new Intent(this, CastingService.class)
                    .setAction(ACTION_VOLUME_UP);
            PendingIntent upPending = PendingIntent.getService(this, 5, upIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            builder.setProgress(100, volume, false)
                    .addAction(new Notification.Action.Builder(
                            Icon.createWithResource(this, R.drawable.ic_volume_minus),
                            "音量 −", downPending).build())
                    .addAction(new Notification.Action.Builder(
                            Icon.createWithResource(this, R.drawable.ic_volume_plus),
                            "音量 +", upPending).build())
                    .addAction(stopAction)
                    .addAction(localAction);
        } else {
            builder.addAction(localAction).addAction(stopAction);
        }

        if (!volumeControls && mediaSession != null) {
            builder.setStyle(new Notification.MediaStyle()
                    .setMediaSession(mediaSession.token())
                    .setShowActionsInCompactView(0, 1));
        }
        return builder.build();
    }

    private void updateNotification() {
        if (!foregroundStarted || cleanedUp) {
            return;
        }
        try {
            NotificationManager nm =
                    (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (nm != null) {
                nm.notify(NOTIFICATION_ID, buildNotification());
            }
        } catch (Exception e) {
            Diag.log("service", "更新通知失败: " + e);
        }
    }

    public static void refreshVolumeNotification() {
        CastingService service = INSTANCE.get();
        if (service == null) {
            return;
        }
        service.mainHandler.post(service::refreshVolumeNotificationOnMain);
    }

    public static void refreshVolumeKeyControl() {
        CastingService service = INSTANCE.get();
        if (service == null) {
            return;
        }
        service.mainHandler.post(() -> {
            if (service.mediaSession != null) {
                service.mediaSession.setVolumeKeyControl(
                        service.getSharedPreferences("shengqiong", MODE_PRIVATE)
                                .getBoolean(PREF_VOLUME_KEY_CONTROL, true));
            }
        });
    }

    private void refreshVolumeNotificationOnMain() {
        if (cleanedUp) {
            return;
        }
        if (mediaSession != null) {
            mediaSession.refreshVolume();
        }
        updateNotification();
    }

    @Override
    public void onTaskRemoved(Intent rootIntent) {


        Diag.log("service", "任务被移除，保持后台投送");
        acquireCpuWakeLock();
        super.onTaskRemoved(rootIntent);
    }

    private void acquireCpuWakeLock() {
        if (cpuWakeLock != null && cpuWakeLock.isHeld()) {
            return;
        }
        try {
            PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
            if (pm == null) {
                return;
            }
            PowerManager.WakeLock lock = pm.newWakeLock(
                    PowerManager.PARTIAL_WAKE_LOCK, "XiangTou:casting");
            lock.setReferenceCounted(false);
            lock.acquire();
            cpuWakeLock = lock;
            Diag.log("service", "投送 CPU 唤醒锁已获取");
        } catch (Throwable e) {
            Diag.log("service", "CPU 唤醒锁获取失败: " + e);
        }
    }

    private void releaseCpuWakeLock() {
        PowerManager.WakeLock lock = cpuWakeLock;
        cpuWakeLock = null;
        if (lock == null) {
            return;
        }
        try {
            if (lock.isHeld()) {
                lock.release();
            }
            Diag.log("service", "投送 CPU 唤醒锁已释放");
        } catch (Throwable ignored) {
        }
    }

    private void acquireLowLatencyWifiLock() {


        if (lowLatencyWifiLock != null && lowLatencyWifiLock.isHeld()) {
            return;
        }
        try {
            WifiManager wifi = (WifiManager) getApplicationContext()
                    .getSystemService(Context.WIFI_SERVICE);
            if (wifi == null) {
                return;
            }
            WifiManager.WifiLock lock = wifi.createWifiLock(
                    WifiManager.WIFI_MODE_FULL_HIGH_PERF, "XiangTou:casting-wifi");
            lock.setReferenceCounted(false);
            lock.acquire();
            lowLatencyWifiLock = lock;
            Diag.log("service", "投送 Wi-Fi 高性能锁已获取");
        } catch (Exception e) {
            Diag.log("service", "投送 Wi-Fi 高性能锁获取失败: " + e);
        }
    }

    private void releaseLowLatencyWifiLock() {
        WifiManager.WifiLock lock = lowLatencyWifiLock;
        lowLatencyWifiLock = null;
        if (lock == null) {
            return;
        }
        try {
            if (lock.isHeld()) {
                lock.release();
            }
            Diag.log("service", "投送 Wi-Fi 高性能锁已释放");
        } catch (Exception e) {
            Diag.log("service", "投送 Wi-Fi 高性能锁释放失败: " + e);
        }
    }

    private void stopCastAndRestore() {
        if (cleanedUp) {
            return;
        }
        cleanedUp = true;

        releaseCpuWakeLock();
        releaseLowLatencyWifiLock();
        CastCoordinator.get().stopAndWait("服务停止", 2800L);
        AudioRouteRecovery.restore(this);
        RootTaskGuardService.stop(this);
    }

    @Override
    public void onDestroy() {
        mainHandler.removeCallbacks(progressTicker);
        RUNNING = false;
        CastTileService.refresh(this);
        Diag.log("service", "服务销毁");
        stopCastAndRestore();
        if (projection != null && projectionCallback != null) {
            try {
                projection.unregisterCallback(projectionCallback);
            } catch (Exception ignored) {
            }
        }
        CastCoordinator.get().stop();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HomePodRouteBridge.stop(this);
        }
        if (mediaSession != null) {
            mediaSession.release();
            mediaSession = null;
        }
        foregroundStarted = false;
        if (INSTANCE.get() == this) {
            INSTANCE = new WeakReference<>(null);
        }
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
