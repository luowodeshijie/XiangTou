package com.shengqiong.glow;

import android.content.Context;
import android.media.MediaRoute2Info;
import android.media.MediaRouter2;
import android.media.RouteDiscoveryPreference;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import java.util.Arrays;
import java.util.List;

final class HomePodRouteBridge {

    private static final String TAG = "route";
    private static final String ROUTE_PREFIX = "shengqiong.glow.oss.route.";
    private static final String LOCAL_ROUTE_ID = ROUTE_PREFIX + "local.speaker";

    private static MediaRouter2 router;
    private static MediaRouter2.RouteCallback callback;
    private static MediaRouter2.TransferCallback transferCallback;
    private static Handler handler;
    private static boolean transferredToHomePod;
    private static boolean followSystemSelection = true;
    private static boolean systemOutputSuspended;
    private static long lastTransferAttempt;

    private HomePodRouteBridge() {
    }

    static void start(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            return;
        }
        Context app = context.getApplicationContext();
        HomePodRouteProviderService.setEnabled(app, true);

        transferredToHomePod = false;
        followSystemSelection = true;
        systemOutputSuspended = false;
        lastTransferAttempt = 0L;
        if (router != null) {
            HomePodRouteProviderService.refresh(app);
            scheduleTransferRetries(app);
            return;
        }
        try {
            handler = new Handler(Looper.getMainLooper());
            router = MediaRouter2.getInstance(app);
            callback = new MediaRouter2.RouteCallback() {
                @Override
                public void onRoutesAdded(List<MediaRoute2Info> routes) {
                    attemptTransfer(routes);
                }

                @Override
                public void onRoutesChanged(List<MediaRoute2Info> routes) {
                    attemptTransfer(routes);
                }
            };
            transferCallback = new MediaRouter2.TransferCallback() {
                @Override
                public void onTransfer(MediaRouter2.RoutingController newController,
                                       MediaRouter2.RoutingController oldController) {
                    if (newController == null) {
                        return;
                    }
                    if (hasHomePod(newController.getSelectedRoutes())) {
                        transferredToHomePod = true;
                        systemOutputSuspended = false;
                        Diag.log(TAG, "系统输出已切到 HomePod: "
                                + routeNames(newController.getSelectedRoutes()));
                    } else {
                        Diag.log(TAG, "系统输出仍不是 HomePod: "
                                + routeNames(newController.getSelectedRoutes()));
                        if (transferredToHomePod) {
                            handleSystemOutputLeftHomePod("系统输出已切到本机/蓝牙");
                        }
                    }
                }

                @Override
                public void onTransferFailure(MediaRoute2Info route) {
                    boolean wasCasting = transferredToHomePod;
                    transferredToHomePod = false;
                    Diag.log(TAG, "系统输出切换失败: "
                            + (route == null ? "null" : route.getName()));

                    if (wasCasting && !isHomePodRoute(route)) {
                        handleSystemOutputLeftHomePod("系统输出切换失败，主动释放本机音频");
                    }
                }
            };

            RouteDiscoveryPreference preference = new RouteDiscoveryPreference.Builder(
                    Arrays.asList(

                            MediaRoute2Info.FEATURE_LIVE_AUDIO,
                            MediaRoute2Info.FEATURE_REMOTE_AUDIO_PLAYBACK,
                            MediaRoute2Info.FEATURE_REMOTE_PLAYBACK), false)
                    .build();
            router.registerRouteCallback(app.getMainExecutor(), callback, preference);
            router.registerTransferCallback(app.getMainExecutor(), transferCallback);
            HomePodRouteProviderService.refresh(app);

            scheduleTransferRetries(app);
            handler.postDelayed(() -> HomePodRouteProviderService.refresh(app), 1200);
            Diag.log(TAG, "已注册 HomePod 系统输出发现");
        } catch (Throwable e) {
            Diag.log(TAG, "注册系统输出发现失败: " + e.getMessage());
        }
    }

    private static void scheduleTransferRetries(Context app) {
        if (handler == null) {
            return;
        }
        handler.removeCallbacksAndMessages(null);
        long[] delays = new long[]{0L, 300L, 900L, 1800L, 3500L};
        for (long delay : delays) {
            handler.postDelayed(() -> {
                if (transferredToHomePod || router == null) {
                    return;
                }
                HomePodRouteProviderService.refresh(app);
                attemptTransfer(router.getRoutes());
            }, delay);
        }
    }

    static void onRoutesReady() {
        if (router == null || handler == null) {
            return;
        }
        handler.post(() -> attemptTransfer(router.getRoutes()));
    }

    private static void attemptTransfer(List<MediaRoute2Info> routes) {
        if (!followSystemSelection || transferredToHomePod
                || router == null || routes == null || routes.isEmpty()) {
            return;
        }
        long now = SystemClock.uptimeMillis();
        if (now - lastTransferAttempt < 250L) {
            return;
        }
        for (MediaRoute2Info route : routes) {
            if (!isHomePodRoute(route)) {
                continue;
            }
            lastTransferAttempt = now;
            try {
                router.transferTo(route);
                Diag.log(TAG, "请求系统输出切到 HomePod: " + route.getName());
            } catch (Throwable e) {
                Diag.log(TAG, "请求系统输出切换失败: " + e.getMessage());
            }
            return;
        }
    }

    static void onSuspended() {
        followSystemSelection = false;
        transferredToHomePod = false;
        systemOutputSuspended = true;
    }

    private static void handleSystemOutputLeftHomePod(String reason) {
        if (systemOutputSuspended) {
            return;
        }
        systemOutputSuspended = true;
        transferredToHomePod = false;
        followSystemSelection = false;
        Diag.log(TAG, reason);
        CastCoordinator.get().suspendForSystemOutput(reason);
        HomePodRouteProviderService.markSystemOutputLeftHomePod();
    }

    static void onUserSelectedHomePod() {
        followSystemSelection = true;
        transferredToHomePod = true;
        systemOutputSuspended = false;
    }

    static boolean hasSystemSpeakerRoute() {
        if (router == null) {
            return false;
        }
        try {
            for (MediaRoute2Info route : router.getRoutes()) {

                if (route != null && route.isSystemRoute()
                        && "DEFAULT_ROUTE".equals(route.getId())) {
                    return true;
                }
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    private static boolean hasHomePod(List<MediaRoute2Info> routes) {
        if (routes == null) {
            return false;
        }
        for (MediaRoute2Info route : routes) {
            if (isHomePodRoute(route)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isHomePodRoute(MediaRoute2Info route) {
        if (route == null || route.getId() == null) {
            return false;
        }
        String id = route.getId();
        return id.startsWith(ROUTE_PREFIX) && !LOCAL_ROUTE_ID.equals(id);
    }

    private static String routeNames(List<MediaRoute2Info> routes) {
        if (routes == null || routes.isEmpty()) {
            return "无选中路由";
        }
        StringBuilder out = new StringBuilder();
        for (MediaRoute2Info route : routes) {
            if (out.length() > 0) {
                out.append(", ");
            }
            out.append(route == null ? "null" : route.getName());
        }
        return out.toString();
    }

    static void stop(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            return;
        }
        if (handler != null) {
            handler.removeCallbacksAndMessages(null);
        }
        if (router != null && callback != null) {
            try {
                router.unregisterRouteCallback(callback);
            } catch (Throwable e) {
                Diag.log(TAG, "注销系统输出发现失败: " + e.getMessage());
            }
        }
        if (router != null && transferCallback != null) {
            try {
                router.unregisterTransferCallback(transferCallback);
            } catch (Throwable e) {
                Diag.log(TAG, "注销系统输出转移监听失败: " + e.getMessage());
            }
        }
        router = null;
        callback = null;
        transferCallback = null;
        handler = null;
        transferredToHomePod = false;
        followSystemSelection = true;
        systemOutputSuspended = false;
        lastTransferAttempt = 0L;
        Context app = context.getApplicationContext();

        CastCoordinator.get().clearFocus();
        HomePodRouteProviderService.setEnabled(app, false);
    }
}
