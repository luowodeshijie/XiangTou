package com.shengqiong.glow;

import android.Manifest;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.drawable.Icon;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;
import android.widget.Toast;

import java.lang.ref.WeakReference;
import java.util.List;

public final class CastTileService extends TileService {

    private static final String PREFS = "shengqiong";
    private static final String PREF_GLOW = "glow_enabled";
    private static final String PREF_SWAP_HOST = "stereo_left_host";
    private static final String PREF_DELAY_MS = ChannelLayout.PREF_STEREO_DELAY_MS;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static WeakReference<CastTileService> live = new WeakReference<>(null);

    @Override
    public void onCreate() {
        super.onCreate();
        live = new WeakReference<>(this);
    }

    @Override
    public void onDestroy() {
        if (live.get() == this) {
            live.clear();
        }
        super.onDestroy();
    }

    public static void refresh(Context context) {
        if (context == null) {
            return;
        }
        Context app = context.getApplicationContext();
        MAIN.post(() -> {
            CastTileService service = live.get();
            if (service != null && service.getQsTile() != null) {
                service.updateTile(service.isCasting());
                return;
            }
            try {
                TileService.requestListeningState(app,
                        new ComponentName(app, CastTileService.class));
            } catch (Exception ignored) {
            }
        });
    }

    @Override
    public void onTileAdded() {
        super.onTileAdded();
        updateTile(false);
    }

    @Override
    public void onStartListening() {
        super.onStartListening();
        updateTile(isCasting());
    }

    @Override
    public void onClick() {
        super.onClick();
        if (isCasting()) {
            stopCasting();
            updateTile(false);
            return;
        }

        SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        List<DeviceScanner.Device> devices = LastCastStore.load(this);
        if (devices.isEmpty()) {
            toast(I18n.t(this, "先在响投里选择并连接一次 HomePod"));
            return;
        }

        int sourceMode = SourceMode.load(this);
        boolean dlna = prefs.getBoolean("dlna_mode_enabled", false);
        if (!dlna && (sourceMode == SourceMode.INTERNAL
                || (sourceMode == SourceMode.MIC
                && checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED)
                || (sourceMode == SourceMode.SHIZUKU
                && !ShizukuAccess.hasPermission()))) {

            openLaunchActivity();
            return;
        }

        startCasting(this, devices, sourceMode, 0, null);
        updateTile(true);
    }

    private boolean isCasting() {
        CastCoordinator c = CastCoordinator.get();
        return c.isActive() || c.isStarting();
    }

    private void updateTile(boolean active) {
        Tile tile = getQsTile();
        if (tile == null) {
            return;
        }
        CastCoordinator coordinator = CastCoordinator.get();
        List<DeviceScanner.Device> devices = coordinator.isActive() || coordinator.isStarting()
                ? coordinator.activeDevices() : LastCastStore.load(this);
        if (devices.isEmpty()) {
            devices = LastCastStore.load(this);
        }
        tile.setState(active ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
        if (Build.VERSION.SDK_INT >= 30) {
            tile.setStateDescription(I18n.t(this, active ? "正在投送" : "未投送"));
        }
        String label = active && devices.isEmpty() ? I18n.t(this, "响投投送中") : tileLabel(devices);
        String subtitle = tileSubtitle(devices);
        tile.setLabel(label);
        tile.setSubtitle(subtitle);
        tile.setContentDescription(subtitle.isEmpty() ? label : label + ", " + subtitle);
        tile.setIcon(Icon.createWithResource(this, tileIcon(devices)));
        tile.updateTile();
    }

    private String tileLabel(List<DeviceScanner.Device> devices) {
        if (devices == null || devices.isEmpty()) {
            return I18n.t(this, "响投投送");
        }
        if (devices.size() == 1) {
            return shortModel(devices.get(0));
        }
        if (!allHomePod(devices)) {
            return I18n.t(this, "设备 ×") + devices.size();
        }
        boolean allMini = true;
        boolean allMini2 = true;
        for (DeviceScanner.Device d : devices) {
            if (!d.isHomePodMini()) {
                allMini = false;
                allMini2 = false;
                break;
            }
            if (!d.isHomePodMiniSecondGeneration()) {
                allMini2 = false;
            }
        }
        if (allMini2) {
            return "HomePod mini 2 ×" + devices.size();
        }
        return (allMini ? "HomePod mini ×" : "HomePod ×") + devices.size();
    }

    private String shortModel(DeviceScanner.Device device) {
        if (!device.isHomePod()) {
            return device.displayModel();
        }
        if (device.isHomePodMini()) {
            return device.isHomePodMiniSecondGeneration()
                    ? "HomePod mini 2" : "HomePod mini";
        }
        if (device.isHomePodSecondGeneration()) {
            return "HomePod 2";
        }
        if (device.isHomePodFirstGeneration()) {
            return "HomePod 1";
        }
        return "HomePod";
    }

    private boolean allHomePod(List<DeviceScanner.Device> devices) {
        for (DeviceScanner.Device d : devices) {
            if (!d.isHomePod()) {
                return false;
            }
        }
        return true;
    }

    private String tileSubtitle(List<DeviceScanner.Device> devices) {
        if (devices == null || devices.isEmpty()) {
            return "";
        }
        if (devices.size() == 1) {
            return "1 台 · " + devices.get(0).displayModel();
        }
        StringBuilder models = new StringBuilder();
        for (DeviceScanner.Device d : devices) {
            if (models.length() > 0) {
                models.append(" + ");
            }
            models.append(d.displayModel());
        }
        return devices.size() + " 台 · " + models;
    }

    private int tileIcon(List<DeviceScanner.Device> devices) {
        if (devices == null || devices.isEmpty()) {
            return R.drawable.ic_homepod;
        }
        if (!allHomePod(devices)) {
            return R.drawable.ic_airplay;
        }
        if (devices.size() == 1) {
            return devices.get(0).isHomePodMini()
                    ? R.drawable.ic_homepod_mini : R.drawable.ic_homepod;
        }
        if (devices.size() == 2) {
            return R.drawable.ic_homepod_pair;
        }
        return R.drawable.ic_homepod_multi;
    }

    private static boolean matchesSavedStereoPair(SharedPreferences prefs,
                                                   List<DeviceScanner.Device> devices) {
        if (prefs == null || devices == null || devices.size() != 2) {
            return false;
        }
        String left = prefs.getString("stereo_left_host", "");
        String right = prefs.getString("stereo_right_host", "");
        if (left.isEmpty() || right.isEmpty()) {
            return false;
        }
        String a = devices.get(0).host;
        String b = devices.get(1).host;
        return (a.equals(left) && b.equals(right))
                || (a.equals(right) && b.equals(left));
    }

    static void startCasting(Context context, List<DeviceScanner.Device> devices,
                             int sourceMode, int resultCode, Intent resultData) {
        if (context == null || devices == null || devices.isEmpty()) {
            return;
        }
        SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        boolean dlnaMode = prefs.getBoolean("dlna_mode_enabled", false);
        if (dlnaMode) {
            DlnaIdleService.ensureStarted(context);
        }
        int layout = ChannelLayout.fromPref(prefs.getString(ChannelLayout.PREF_KEY, "multi"));
        if (!ChannelLayout.supports(layout, devices.size())) {
            layout = ChannelLayout.MULTI;
        }
        if (layout == ChannelLayout.STEREO
                && !matchesSavedStereoPair(prefs, devices)) {
            layout = ChannelLayout.MULTI;
        }
        boolean stereo = layout == ChannelLayout.STEREO && devices.size() == 2;

        DeviceScanner.Device first = devices.get(0);
        StringBuilder names = new StringBuilder();
        String[] encoded = new String[devices.size()];
        for (int i = 0; i < devices.size(); i++) {
            DeviceScanner.Device d = devices.get(i);
            if (names.length() > 0) {
                names.append(" + ");
            }
            names.append(d.name);
            encoded[i] = d.name + "\u0001" + d.host + "\u0001" + d.port + "\u0001"
                    + d.model + "\u0001" + d.codecs + "\u0001" + d.encryption + "\u0001"
                    + d.txtSummary;
        }

        int delayMs = Math.max(0, Math.min(10000, prefs.getInt(PREF_DELAY_MS, 0)));
        boolean swap = stereo && prefs.getString(PREF_SWAP_HOST, "")
                .equals(devices.get(1).host);

        Intent intent = new Intent(context, CastingService.class)
                .setAction(CastingService.ACTION_START)
                .putExtra(CastingService.EXTRA_HOST, first.host)
                .putExtra(CastingService.EXTRA_PORT, first.port)
                .putExtra(CastingService.EXTRA_NAME, names.toString())
                .putExtra(CastingService.EXTRA_MODEL, first.model)
                .putExtra(CastingService.EXTRA_CN, first.codecs)
                .putExtra(CastingService.EXTRA_ET, first.encryption)
                .putExtra(CastingService.EXTRA_TXT, first.txtSummary)
                .putExtra(CastingService.EXTRA_DEVICES, encoded)
                .putExtra(CastingService.EXTRA_STEREO, stereo)
                .putExtra(CastingService.EXTRA_CHANNEL_LAYOUT, layout)
                .putExtra(CastingService.EXTRA_CHANNEL_DELAY_MS, delayMs)
                .putExtra(CastingService.EXTRA_SWAP_STEREO, swap)
                .putExtra(CastingService.EXTRA_INTERNAL,
                        !dlnaMode && sourceMode == SourceMode.INTERNAL)
                .putExtra(CastingService.EXTRA_SHIZUKU,
                        !dlnaMode && sourceMode == SourceMode.SHIZUKU)
                .putExtra(CastingService.EXTRA_ROOT,
                        !dlnaMode && sourceMode == SourceMode.ROOT)
                .putExtra(CastingService.EXTRA_DLNA, dlnaMode)
                .putExtra(CastingService.EXTRA_SOURCE_MODE, sourceMode)
                .putExtra(CastingService.EXTRA_LATENCY, delayMs * 44100 / 1000)
                .putExtra(CastingService.EXTRA_GLOW, prefs.getBoolean(PREF_GLOW, true));

        if (resultData != null) {
            intent.putExtra(CastingService.EXTRA_RESULT_CODE, resultCode);
            intent.putExtra(CastingService.EXTRA_RESULT_DATA, resultData);
        }

        CastCoordinator.get().setInitialVolume(-1);
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                context.startForegroundService(intent);
            } else {
                context.startService(intent);
            }
        } catch (Exception e) {
            Toast.makeText(context, "启动失败：" + e.getMessage(), Toast.LENGTH_SHORT).show();
            refresh(context);
        }
    }

    private void stopCasting() {
        CastCoordinator.get().stop();
        try {
            stopService(new Intent(this, CastingService.class));
        } catch (Exception ignored) {
        }
    }

    private void openLaunchActivity() {
        Intent intent = new Intent(this, TileLaunchActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                        | Intent.FLAG_ACTIVITY_CLEAR_TOP
                        | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        try {
            startActivityAndCollapse(intent);
        } catch (Exception e) {
            try {
                startActivity(intent);
            } catch (Exception ignored) {
            }
        }
    }

    private void toast(String text) {
        Toast.makeText(this, text, Toast.LENGTH_SHORT).show();
    }
}
