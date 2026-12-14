package com.shengqiong.glow;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.RemoteViews;

import java.util.List;

public final class CastWidgetProvider extends AppWidgetProvider {

    private static final String ACTION_STOP =
            "com.shengqiong.glow.oss.widget.STOP";
    private static final String ACTION_VOLUME_UP =
            "com.shengqiong.glow.oss.widget.VOLUME_UP";
    private static final String ACTION_VOLUME_DOWN =
            "com.shengqiong.glow.oss.widget.VOLUME_DOWN";
    private static final int PI_OPEN = 101;
    private static final int PI_START = 102;
    private static final int PI_STOP = 103;
    private static final int PI_VOLUME_UP = 104;
    private static final int PI_VOLUME_DOWN = 105;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    @Override
    public void onUpdate(Context context, AppWidgetManager manager, int[] appWidgetIds) {
        updateWidgets(context, manager, appWidgetIds);
    }

    @Override
    public void onAppWidgetOptionsChanged(Context context, AppWidgetManager manager,
                                           int appWidgetId, Bundle newOptions) {
        updateWidgets(context, manager, new int[]{appWidgetId});
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        super.onReceive(context, intent);
        if (intent == null || intent.getAction() == null) {
            return;
        }
        String action = intent.getAction();
        if (ACTION_STOP.equals(action)) {
            CastCoordinator.get().stop();
            try {
                context.stopService(new Intent(context, CastingService.class));
            } catch (Exception ignored) {
            }
            CastTileService.refresh(context);
            refresh(context);
            return;
        }
        if (ACTION_VOLUME_UP.equals(action) || ACTION_VOLUME_DOWN.equals(action)) {
            sendVolume(context, ACTION_VOLUME_UP.equals(action)
                    ? CastingService.ACTION_VOLUME_UP
                    : CastingService.ACTION_VOLUME_DOWN);
        }
    }

    public static void refresh(Context context) {
        if (context == null) {
            return;
        }
        Context app = context.getApplicationContext();
        MAIN.post(() -> {
            AppWidgetManager manager = AppWidgetManager.getInstance(app);
            int[] ids = manager.getAppWidgetIds(
                    new ComponentName(app, CastWidgetProvider.class));
            if (ids != null && ids.length > 0) {
                updateWidgets(app, manager, ids);
            }
        });
    }

    private static void updateWidgets(Context context, AppWidgetManager manager,
                                      int[] appWidgetIds) {
        if (context == null || manager == null || appWidgetIds == null) {
            return;
        }
        RemoteViews views = build(context);
        for (int id : appWidgetIds) {
            manager.updateAppWidget(id, views);
        }
    }

    private static RemoteViews build(Context context) {
        RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.widget_cast);
        views.setTextViewText(R.id.widget_brand, I18n.t(context, "响投"));
        CastCoordinator coordinator = CastCoordinator.get();
        boolean active = coordinator.isActive();
        boolean starting = coordinator.isStarting();
        boolean live = active || starting;
        List<DeviceScanner.Device> last = LastCastStore.load(context);
        List<DeviceScanner.Device> devices = live
                ? coordinator.activeDevices() : last;

        String status;
        if (starting) {
            status = I18n.t(context, "正在连接");
        } else if (active) {
            status = I18n.t(context, "正在投送");
        } else {
            status = I18n.t(context, "未投送");
        }
        views.setTextViewText(R.id.widget_status, status);
        views.setTextColor(R.id.widget_status, context.getColor(
                starting ? R.color.widget_accent
                        : (active ? R.color.widget_ok : R.color.widget_muted)));
        views.setViewVisibility(R.id.widget_dot_on, live ? View.VISIBLE : View.GONE);
        views.setViewVisibility(R.id.widget_dot_off, live ? View.GONE : View.VISIBLE);

        String title;
        String sub;
        if (live && !coordinator.targetName().isEmpty()) {
            title = coordinator.targetName();
        } else if (live) {
            title = I18n.t(context, "正在投送");
        } else if (!last.isEmpty()) {
            title = I18n.t(context, "上次投送") + " · " + summary(context, last);
        } else {
            title = I18n.t(context, "打开响投开始投送");
        }
        if (live) {
            sub = activeSub(context, devices, starting, coordinator.volumePercent());
        } else if (!last.isEmpty()) {
            sub = I18n.t(context, "点击开始，继续投送上次设备");
        } else {
            sub = I18n.t(context, "选择 HomePod 后即可投送");
        }
        views.setTextViewText(R.id.widget_title, title);
        views.setTextViewText(R.id.widget_sub, sub);

        views.setViewVisibility(R.id.widget_stop, live ? View.VISIBLE : View.GONE);
        views.setViewVisibility(R.id.widget_volume_down,
                active && !starting ? View.VISIBLE : View.GONE);
        views.setViewVisibility(R.id.widget_volume_up,
                active && !starting ? View.VISIBLE : View.GONE);

        String primary = live || last.isEmpty()
                ? I18n.t(context, "打开响投") : I18n.t(context, "开始投送");
        views.setTextViewText(R.id.widget_primary, primary);
        views.setOnClickPendingIntent(R.id.widget_primary,
                live || last.isEmpty() ? openApp(context) : startLastCast(context));
        views.setOnClickPendingIntent(R.id.widget_root, openApp(context));
        views.setOnClickPendingIntent(R.id.widget_stop,
                broadcast(context, ACTION_STOP, PI_STOP));
        views.setOnClickPendingIntent(R.id.widget_volume_down,
                broadcast(context, ACTION_VOLUME_DOWN, PI_VOLUME_DOWN));
        views.setOnClickPendingIntent(R.id.widget_volume_up,
                broadcast(context, ACTION_VOLUME_UP, PI_VOLUME_UP));
        return views;
    }

    private static String activeSub(Context context, List<DeviceScanner.Device> devices,
                                    boolean starting, int volume) {
        int count = devices == null ? 0 : devices.size();
        boolean english = I18n.isEnglish(context);
        String countText = english
                ? count + (count == 1 ? " device" : " devices")
                : count + " 台";
        if (starting) {
            return countText + " · " + I18n.t(context, "正在连接");
        }
        String volumeLabel = english ? "Volume " : "音量 ";
        return countText + " · " + volumeLabel + volume + "%";
    }

    private static String summary(Context context, List<DeviceScanner.Device> devices) {
        if (devices == null || devices.isEmpty()) {
            return "";
        }
        boolean english = I18n.isEnglish(context);
        if (devices.size() == 1) {
            return devices.get(0).name;
        }
        if (devices.size() == 2) {
            return devices.get(0).name + " + " + devices.get(1).name;
        }
        return devices.size() + (english ? " devices" : " 台设备");
    }

    private static void sendVolume(Context context, String action) {
        if (!CastCoordinator.get().isActive() || CastCoordinator.get().isStarting()) {
            return;
        }
        try {
            context.startService(new Intent(context, CastingService.class).setAction(action));
        } catch (Exception ignored) {
            return;
        }
        MAIN.postDelayed(() -> refresh(context), 350L);
    }

    private static PendingIntent openApp(Context context) {
        Intent intent = new Intent(context, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        return PendingIntent.getActivity(context, PI_OPEN, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private static PendingIntent startLastCast(Context context) {
        Intent intent = new Intent(context, TileLaunchActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return PendingIntent.getActivity(context, PI_START, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private static PendingIntent broadcast(Context context, String action, int requestCode) {
        Intent intent = new Intent(context, CastWidgetProvider.class).setAction(action);
        return PendingIntent.getBroadcast(context, requestCode, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }
}
