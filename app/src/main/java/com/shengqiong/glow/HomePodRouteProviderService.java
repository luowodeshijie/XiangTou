package com.shengqiong.glow;

import android.content.Context;
import android.content.Intent;
import android.media.MediaRoute2Info;
import android.media.MediaRoute2ProviderService;
import android.media.RouteDiscoveryPreference;
import android.media.RoutingSessionInfo;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class HomePodRouteProviderService extends MediaRoute2ProviderService {

    static final String ACTION_REFRESH = "com.shengqiong.glow.oss.action.REFRESH_ROUTES";
    static final String ACTION_LOCAL_OUTPUT = "com.shengqiong.glow.oss.action.LOCAL_OUTPUT";
    private static final String TAG = "route";
    private static final String ROUTE_PREFIX = "shengqiong.glow.oss.route.";
    private static final String LOCAL_ROUTE_ID = ROUTE_PREFIX + "local.speaker";
    private static final String DEFAULT_SESSION_ID = "shengqiong-session-main";

    private static volatile boolean enabled;
    private static volatile HomePodRouteProviderService instance;

    private final Map<String, DeviceScanner.Device> routeDevices = new LinkedHashMap<>();
    private final Map<String, RoutingSessionInfo> sessions = new LinkedHashMap<>();
    private final Handler main = new Handler(Looper.getMainLooper());
    private int sessionCounter;
    private String defaultSessionId;
    private String activeRouteId;
    private String lastFocusedHost;
    private Runnable pendingStop;

    private boolean awaitingSystemOutput;

    private boolean localRoutePublished;

    static void setEnabled(Context context, boolean value) {
        enabled = value;
        refresh(context);
    }

    static void refresh(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            return;
        }
        try {
            context.startService(new Intent(context, HomePodRouteProviderService.class)
                    .setAction(ACTION_REFRESH));
        } catch (Throwable e) {
            Diag.log(TAG, "刷新系统输出路由失败: " + e.getMessage());
        }
    }

    static void selectLocalOutput(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            return;
        }
        try {
            context.startService(new Intent(context, HomePodRouteProviderService.class)
                    .setAction(ACTION_LOCAL_OUTPUT));
        } catch (Throwable e) {
            Diag.log(TAG, "切换本机输出失败: " + e.getMessage());
        }
    }

    static void markSystemOutputLeftHomePod() {
        HomePodRouteProviderService service = instance;
        if (service != null) {
            service.applySystemOutputLeftHomePod();
        }
    }

    private void applySystemOutputLeftHomePod() {
        awaitingSystemOutput = true;
        activeRouteId = null;
        lastFocusedHost = null;
        cancelPendingStop();
        CastCoordinator.get().clearFocus();
        HomePodRouteBridge.onSuspended();
    }

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
        publishRoutes();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_LOCAL_OUTPUT.equals(intent.getAction())) {
            markSystemOutputLeftHomePod();
            CastCoordinator.get().suspendForSystemOutput("通知栏切回本机音频");
            publishRoutes();
            return START_NOT_STICKY;
        }
        publishRoutes();
        return START_NOT_STICKY;
    }

    @Override
    public void onDiscoveryPreferenceChanged(RouteDiscoveryPreference preference) {
        publishRoutes();
    }

    private void publishRoutes() {
        if (!enabled) {
            releaseAllSessions();
            routeDevices.clear();
            localRoutePublished = false;
            try {
                notifyRoutes(Collections.emptyList());
            } catch (Throwable ignored) {
            }
            return;
        }
        List<DeviceScanner.Device> devices = CastCoordinator.get().activeDevices();
        Map<String, DeviceScanner.Device> next = new LinkedHashMap<>();
        List<MediaRoute2Info> infos = new ArrayList<>();
        for (DeviceScanner.Device device : devices) {
            if (device == null || TextUtils.isEmpty(device.host)) {
                continue;
            }
            String id = routeId(device.host);
            next.put(id, device);
            infos.add(buildRoute(id, device));
        }
        routeDevices.clear();
        routeDevices.putAll(next);
        localRoutePublished = !next.isEmpty();
        if (localRoutePublished) {

            infos.add(buildLocalRoute());
        }
        try {
            notifyRoutes(infos);
            Diag.log(TAG, "系统输出路由更新: " + infos.size() + " 台");
        } catch (Throwable e) {
            Diag.log(TAG, "发布系统输出路由失败: " + e.getMessage());
        }

        HomePodRouteBridge.onRoutesReady();
    }

    private MediaRoute2Info buildRoute(String routeId, DeviceScanner.Device device) {
        int volume = clamp(CastCoordinator.get().deviceVolumePercent(device.host));
        String name = TextUtils.isEmpty(device.name) ? "HomePod" : device.name;
        return new MediaRoute2Info.Builder(routeId, name)
                .setDescription("响投 · AirPlay 2")

                .setIconUri(HomePodRouteIconProvider.iconUri(device.isHomePodMini()))
                .setConnectionState(MediaRoute2Info.CONNECTION_STATE_CONNECTED)
                .setVolumeHandling(MediaRoute2Info.PLAYBACK_VOLUME_VARIABLE)
                .setVolumeMax(100)
                .setVolume(volume)
                .addFeature(MediaRoute2Info.FEATURE_REMOTE_AUDIO_PLAYBACK)
                .addFeature(MediaRoute2Info.FEATURE_REMOTE_PLAYBACK)
                .build();
    }

    private MediaRoute2Info buildLocalRoute() {
        return new MediaRoute2Info.Builder(LOCAL_ROUTE_ID, "手机扬声器")
                .setDescription("本机扬声器 · 不经过响投")
                .setConnectionState(MediaRoute2Info.CONNECTION_STATE_CONNECTED)
                .setVolumeHandling(MediaRoute2Info.PLAYBACK_VOLUME_FIXED)
                .setVolumeMax(100)
                .setVolume(100)
                .addFeature(MediaRoute2Info.FEATURE_LIVE_AUDIO)
                .build();
    }

    private void syncDefaultSession() {
        if (routeDevices.isEmpty()) {
            releaseAllSessions();
            return;
        }

        if (awaitingSystemOutput || CastCoordinator.get().isSuspended()) {
            return;
        }

        String preferred = activeRouteId;
        if (preferred == null || !routeDevices.containsKey(preferred)) {
            preferred = routeDevices.keySet().iterator().next();
        }
        activeRouteId = preferred;

        if (defaultSessionId == null) {
            defaultSessionId = DEFAULT_SESSION_ID;
            RoutingSessionInfo.Builder builder = new RoutingSessionInfo.Builder(
                    defaultSessionId, getPackageName())
                    .setName("响投")
                    .setVolumeHandling(MediaRoute2Info.PLAYBACK_VOLUME_VARIABLE)
                    .setVolumeMax(100)
                    .setVolume(sessionVolume(preferred));
            builder.addSelectedRoute(preferred);
            addSelectableRoutes(builder, preferred);
            RoutingSessionInfo info = builder.build();
            sessions.put(defaultSessionId, info);
            try {
                notifySessionCreated(REQUEST_ID_NONE, info);
                Diag.log(TAG, "主动发布系统输出会话: 当前 " + preferred
                        + " client=" + info.getClientPackageName());
                focusRoute(preferred);
            } catch (Throwable e) {

                sessions.remove(defaultSessionId);
                defaultSessionId = null;
                Diag.log(TAG, "主动发布系统输出会话失败: " + e.getMessage());
            }
            return;
        }

        RoutingSessionInfo old = sessions.get(defaultSessionId);
        if (old == null) {
            defaultSessionId = null;
            return;
        }
        RoutingSessionInfo.Builder builder = new RoutingSessionInfo.Builder(old)
                .clearSelectedRoutes()
                .clearSelectableRoutes()
                .setVolume(sessionVolume(preferred));
        builder.addSelectedRoute(preferred);
        addSelectableRoutes(builder, preferred);
        RoutingSessionInfo updated = builder.build();
        sessions.put(defaultSessionId, updated);
        try {
            notifySessionUpdated(updated);
            focusRoute(preferred);
        } catch (Throwable e) {
            Diag.log(TAG, "更新系统输出会话失败: " + e.getMessage());
        }
    }

    private void addSelectableRoutes(RoutingSessionInfo.Builder builder, String selected) {
        for (String route : routeDevices.keySet()) {
            if (!TextUtils.equals(route, selected)) {

                builder.addSelectableRoute(route);
                builder.addTransferableRoute(route);
            }
        }
        if (localRoutePublished && !TextUtils.equals(selected, LOCAL_ROUTE_ID)) {
            builder.addSelectableRoute(LOCAL_ROUTE_ID);
            builder.addTransferableRoute(LOCAL_ROUTE_ID);
        }
    }

    private int sessionVolume(String routeId) {
        DeviceScanner.Device device = routeDevices.get(routeId);
        return device == null ? clamp(CastCoordinator.get().volumePercent())
                : clamp(CastCoordinator.get().deviceVolumePercent(device.host));
    }

    private void focusRoute(String routeId) {
        DeviceScanner.Device device = routeDevices.get(routeId);
        String host = device == null ? null : device.host;
        if (!TextUtils.equals(lastFocusedHost, host)) {
            lastFocusedHost = host;
            if (host == null) {
                CastCoordinator.get().clearFocus();
            } else {
                CastCoordinator.get().focusDevice(host);
            }
        }
    }

    private void cancelPendingStop() {
        if (pendingStop != null) {
            main.removeCallbacks(pendingStop);
            pendingStop = null;
        }
    }

    private void scheduleSuspendIfNoSelection() {
        cancelPendingStop();
        pendingStop = () -> {
            pendingStop = null;
            if (activeRouteId == null) {
                awaitingSystemOutput = true;
                HomePodRouteBridge.onSuspended();
                CastCoordinator.get().suspendForSystemOutput("系统输出切到手机扬声器/蓝牙");
            }
        };
        main.postDelayed(pendingStop, 700);
    }

    private void releaseAllSessions() {
        cancelPendingStop();
        for (String id : new ArrayList<>(sessions.keySet())) {
            try {
                notifySessionReleased(id);
            } catch (Throwable ignored) {
            }
        }
        sessions.clear();
        defaultSessionId = null;
        activeRouteId = null;
        lastFocusedHost = null;
        awaitingSystemOutput = false;
        CastCoordinator.get().clearFocus();
    }

    private void createLocalSession(long requestId, String packageName) {
        if (!enabled) {
            notifyRequestFailed(requestId, REASON_ROUTE_NOT_AVAILABLE);
            return;
        }
        cancelPendingStop();
        awaitingSystemOutput = true;
        activeRouteId = null;
        lastFocusedHost = null;
        CastCoordinator.get().clearFocus();
        HomePodRouteBridge.onSuspended();
        CastCoordinator.get().suspendForSystemOutput("系统输出选择手机扬声器");
        String id = "shengqiong-local-" + (++sessionCounter);
        String clientPackage = TextUtils.isEmpty(packageName) ? getPackageName() : packageName;
        RoutingSessionInfo.Builder builder = new RoutingSessionInfo.Builder(id, clientPackage)
                .setName("手机扬声器")
                .addSelectedRoute(LOCAL_ROUTE_ID)
                .setVolumeHandling(MediaRoute2Info.PLAYBACK_VOLUME_FIXED)
                .setVolumeMax(100)
                .setVolume(100);
        addSelectableRoutes(builder, LOCAL_ROUTE_ID);
        RoutingSessionInfo info = builder.build();
        sessions.put(id, info);
        try {
            notifySessionCreated(requestId, info);
            Diag.log(TAG, "创建本机会话: client=" + info.getClientPackageName());
        } catch (Throwable e) {
            Diag.log(TAG, "创建本机会话失败: " + e.getMessage());
        }
    }

    @Override
    public void onCreateSession(long requestId, String packageName, String routeId,
                                Bundle sessionHints) {
        if (isLocalRoute(routeId)) {
            createLocalSession(requestId, packageName);
            return;
        }
        DeviceScanner.Device device = routeDevices.get(routeId);
        if (!enabled || device == null) {
            notifyRequestFailed(requestId, REASON_ROUTE_NOT_AVAILABLE);
            return;
        }
        cancelPendingStop();
        awaitingSystemOutput = false;
        activeRouteId = routeId;
        focusRoute(routeId);
        if (CastCoordinator.get().isSuspended()) {

            HomePodRouteBridge.onUserSelectedHomePod();
            CastCoordinator.get().resumeFromSystemOutput();
        }
        String id = "shengqiong-session-" + (++sessionCounter);
        String name = TextUtils.isEmpty(device.name) ? "响投" : device.name;
        String clientPackage = TextUtils.isEmpty(packageName) ? getPackageName() : packageName;

        RoutingSessionInfo.Builder builder = new RoutingSessionInfo.Builder(id, clientPackage)
                .setName(name)
                .addSelectedRoute(routeId)
                .setVolumeHandling(MediaRoute2Info.PLAYBACK_VOLUME_VARIABLE)
                .setVolumeMax(100)
                .setVolume(sessionVolume(routeId));
        addSelectableRoutes(builder, routeId);
        RoutingSessionInfo info = builder.build();
        sessions.put(id, info);
        try {
            notifySessionCreated(requestId, info);
            Diag.log(TAG, "创建系统输出会话: id=" + id + " client="
                    + info.getClientPackageName() + " route=" + routeId);
        } catch (Throwable e) {
            Diag.log(TAG, "创建系统输出会话失败: " + e.getMessage());
        }
    }

    @Override
    public void onSelectRoute(long requestId, String sessionId, String routeId) {
        RoutingSessionInfo info = sessions.get(sessionId);
        if (isLocalRoute(routeId)) {
            if (!enabled || info == null) {
                notifyRequestFailed(requestId, REASON_ROUTE_NOT_AVAILABLE);
                return;
            }
            cancelPendingStop();
            awaitingSystemOutput = true;
            activeRouteId = null;
            lastFocusedHost = null;
            CastCoordinator.get().clearFocus();
            HomePodRouteBridge.onSuspended();
            CastCoordinator.get().suspendForSystemOutput("系统输出选择手机扬声器");
            RoutingSessionInfo.Builder builder = new RoutingSessionInfo.Builder(info)
                    .clearSelectedRoutes()
                    .clearSelectableRoutes()
                    .setVolumeHandling(MediaRoute2Info.PLAYBACK_VOLUME_FIXED)
                    .setVolumeMax(100)
                    .setVolume(100)
                    .addSelectedRoute(LOCAL_ROUTE_ID);
            addSelectableRoutes(builder, LOCAL_ROUTE_ID);
            RoutingSessionInfo updated = builder.build();
            sessions.put(sessionId, updated);
            try {
                notifySessionUpdated(updated);
            } catch (Throwable e) {
                Diag.log(TAG, "切换本机输出失败: " + e.getMessage());
            }
            return;
        }
        if (!enabled || info == null || !routeDevices.containsKey(routeId)) {
            notifyRequestFailed(requestId, REASON_ROUTE_NOT_AVAILABLE);
            return;
        }
        cancelPendingStop();
        awaitingSystemOutput = false;
        activeRouteId = routeId;
        if (CastCoordinator.get().isSuspended()) {
            HomePodRouteBridge.onUserSelectedHomePod();
            CastCoordinator.get().resumeFromSystemOutput();
        }
        RoutingSessionInfo.Builder builder = new RoutingSessionInfo.Builder(info)
                .clearSelectedRoutes()
                .clearSelectableRoutes()
                .setVolume(sessionVolume(routeId))
                .addSelectedRoute(routeId);
        addSelectableRoutes(builder, routeId);
        RoutingSessionInfo updated = builder.build();
        sessions.put(sessionId, updated);
        try {
            notifySessionUpdated(updated);
        } catch (Throwable e) {
            Diag.log(TAG, "切换系统输出失败: " + e.getMessage());
        }
        focusRoute(routeId);
    }

    @Override
    public void onDeselectRoute(long requestId, String sessionId, String routeId) {
        RoutingSessionInfo info = sessions.get(sessionId);
        if (info == null || !info.getSelectedRoutes().contains(routeId)) {
            notifyRequestFailed(requestId, REASON_INVALID_COMMAND);
            return;
        }
        if (TextUtils.equals(activeRouteId, routeId)) {
            activeRouteId = null;
        }
        RoutingSessionInfo.Builder builder = new RoutingSessionInfo.Builder(info)
                .removeSelectedRoute(routeId);
        if (info.getSelectedRoutes().size() > 1) {
            builder.addSelectableRoute(routeId);
        }
        RoutingSessionInfo updated = builder.build();
        sessions.put(sessionId, updated);
        try {
            notifySessionUpdated(updated);
        } catch (Throwable ignored) {
        }
        if (updated.getSelectedRoutes().isEmpty()) {

            lastFocusedHost = null;
            awaitingSystemOutput = true;
            CastCoordinator.get().clearFocus();
            HomePodRouteBridge.onSuspended();
            scheduleSuspendIfNoSelection();
        }
    }

    @Override
    public void onTransferToRoute(long requestId, String sessionId, String routeId) {
        RoutingSessionInfo info = sessions.get(sessionId);
        if (isLocalRoute(routeId)) {
            if (!enabled || info == null) {
                notifyRequestFailed(requestId, REASON_ROUTE_NOT_AVAILABLE);
                return;
            }
            cancelPendingStop();
            awaitingSystemOutput = true;
            activeRouteId = null;
            lastFocusedHost = null;
            CastCoordinator.get().clearFocus();
            HomePodRouteBridge.onSuspended();
            CastCoordinator.get().suspendForSystemOutput("系统输出选择手机扬声器");
            RoutingSessionInfo.Builder builder = new RoutingSessionInfo.Builder(info)
                    .clearSelectedRoutes()
                    .clearSelectableRoutes()
                    .setVolumeHandling(MediaRoute2Info.PLAYBACK_VOLUME_FIXED)
                    .setVolumeMax(100)
                    .setVolume(100)
                    .addSelectedRoute(LOCAL_ROUTE_ID);
            addSelectableRoutes(builder, LOCAL_ROUTE_ID);
            RoutingSessionInfo updated = builder.build();
            sessions.put(sessionId, updated);
            try {
                notifySessionUpdated(updated);
            } catch (Throwable ignored) {
            }
            return;
        }
        if (!enabled || info == null || !routeDevices.containsKey(routeId)) {
            notifyRequestFailed(requestId, REASON_ROUTE_NOT_AVAILABLE);
            return;
        }
        cancelPendingStop();
        awaitingSystemOutput = false;
        activeRouteId = routeId;
        if (CastCoordinator.get().isSuspended()) {
            HomePodRouteBridge.onUserSelectedHomePod();
            CastCoordinator.get().resumeFromSystemOutput();
        }
        RoutingSessionInfo.Builder builder = new RoutingSessionInfo.Builder(info)
                .clearSelectedRoutes()
                .addSelectedRoute(routeId)
                .clearSelectableRoutes()
                .setVolume(sessionVolume(routeId));
        addSelectableRoutes(builder, routeId);
        RoutingSessionInfo updated = builder.build();
        sessions.put(sessionId, updated);
        try {
            notifySessionUpdated(updated);
        } catch (Throwable ignored) {
        }
        focusRoute(routeId);
    }

    @Override
    public void onReleaseSession(long requestId, String sessionId) {
        RoutingSessionInfo removed = sessions.remove(sessionId);
        if (removed == null) {
            notifyRequestFailed(requestId, REASON_INVALID_COMMAND);
            return;
        }
        notifySessionReleased(sessionId);
        boolean wasDefault = TextUtils.equals(sessionId, defaultSessionId);
        if (wasDefault) {
            defaultSessionId = null;
        }

        boolean selectedWasActive = activeRouteId != null
                && removed.getSelectedRoutes().contains(activeRouteId);
        boolean stillSelected = false;
        if (selectedWasActive) {
            for (RoutingSessionInfo remaining : sessions.values()) {
                if (remaining.getSelectedRoutes().contains(activeRouteId)) {
                    stillSelected = true;
                    break;
                }
            }
        }
        if (selectedWasActive && !stillSelected) {
            activeRouteId = null;
            lastFocusedHost = null;
            awaitingSystemOutput = true;
            CastCoordinator.get().clearFocus();
            HomePodRouteBridge.onSuspended();
            scheduleSuspendIfNoSelection();
        }
    }

    @Override
    public void onSetRouteVolume(long requestId, String routeId, int volume) {
        DeviceScanner.Device device = routeDevices.get(routeId);
        if (device == null) {
            notifyRequestFailed(requestId, REASON_ROUTE_NOT_AVAILABLE);
            return;
        }
        int value = clamp(volume);
        CastCoordinator.get().setDeviceVolume(device.host, value);
        publishRoutes();
        updateSessionsVolume(routeId, value);
    }

    @Override
    public void onSetSessionVolume(long requestId, String sessionId, int volume) {
        RoutingSessionInfo info = sessions.get(sessionId);
        if (info == null) {
            notifyRequestFailed(requestId, REASON_INVALID_COMMAND);
            return;
        }
        int value = clamp(volume);
        if (info.getSelectedRoutes().size() == 1) {
            DeviceScanner.Device device = routeDevices.get(info.getSelectedRoutes().get(0));
            if (device != null) {
                CastCoordinator.get().setDeviceVolume(device.host, value);
            } else {
                CastCoordinator.get().setVolume(value);
            }
        } else {
            CastCoordinator.get().setVolume(value);
        }
        RoutingSessionInfo updated = new RoutingSessionInfo.Builder(info)
                .setVolume(value)
                .build();
        sessions.put(sessionId, updated);
        notifySessionUpdated(updated);
        publishRoutes();
    }

    private void updateSessionsVolume(String routeId, int volume) {
        for (Map.Entry<String, RoutingSessionInfo> entry : new ArrayList<>(sessions.entrySet())) {
            RoutingSessionInfo info = entry.getValue();
            if (!info.getSelectedRoutes().contains(routeId)) {
                continue;
            }
            RoutingSessionInfo updated = new RoutingSessionInfo.Builder(info)
                    .setVolume(volume)
                    .build();
            sessions.put(entry.getKey(), updated);
            try {
                notifySessionUpdated(updated);
            } catch (Throwable ignored) {
            }
        }
    }

    @Override
    public void onDestroy() {
        cancelPendingStop();
        routeDevices.clear();
        sessions.clear();
        defaultSessionId = null;
        activeRouteId = null;
        lastFocusedHost = null;
        awaitingSystemOutput = false;
        localRoutePublished = false;
        if (instance == this) {
            instance = null;
        }
        CastCoordinator.get().clearFocus();
        try {
            notifyRoutes(Collections.emptyList());
        } catch (Throwable ignored) {
        }
        super.onDestroy();
    }

    private static boolean isLocalRoute(String routeId) {
        return LOCAL_ROUTE_ID.equals(routeId);
    }

    private static String routeId(String host) {
        return ROUTE_PREFIX + Integer.toHexString(host == null ? 0 : host.hashCode());
    }

    private static int clamp(int value) {
        return Math.max(0, Math.min(100, value));
    }
}
