package com.shengqiong.glow;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import com.shengqiong.glow.glass.GlassButton;
import com.shengqiong.glow.glass.GlassDialog;
import com.shengqiong.glow.glass.GlassSwitch;
import com.shengqiong.glow.glass.GlassToast;
import com.shengqiong.glow.glass.Haptics;
import com.shengqiong.glow.glass.JellyPress;
import com.shengqiong.glow.glass.LiquidGlassSeekBar;
import com.shengqiong.glow.glass.LiquidSegmentedControl;

public final class AudioPage {

    public interface Host {
        DeviceScanner.Device[] currentPair();

        List<DeviceScanner.Device> selectedDevices();

        boolean isStereoPairActive();

    }

    private static final class DeviceVolumeRow {
        final DeviceScanner.Device device;
        final LiquidGlassSeekBar seek;
        final TextView percent;

        DeviceVolumeRow(DeviceScanner.Device device, LiquidGlassSeekBar seek, TextView percent) {
            this.device = device;
            this.seek = seek;
            this.percent = percent;
        }
    }

    private final Activity activity;
    private final SharedPreferences prefs;
    private final Host host;

    private final View routeCard;
    private final TextView leftName;
    private final TextView rightName;
    private final TextView leftModel;
    private final TextView rightModel;
    private final ImageView leftIcon;
    private final ImageView rightIcon;
    private final TextView status;
    private final View swap;
    private final View volumeLink;
    private final TextView volumeLinkValue;
    private final LiquidGlassSeekBar masterVolume;
    private final TextView masterPercent;
    private final View masterRow;
    private final GlassSwitch notificationVolume;
    private final GlassSwitch notificationAllVolume;
    private final GlassSwitch lockscreenVolume;
    private final GlassSwitch volumeKeyControl;
    private final GlassSwitch volumeHudControl;
    private final View volumeHudDivider;
    private final GlassSwitch volumeMemory;
    private final GlassSwitch alacCompression;
    private final LiquidSegmentedControl castMode;
    private final GlassSwitch autoSync;
    private final GlassSwitch redundantPackets;
    private final LiquidGlassSeekBar delaySeek;
    private final TextView delayValue;
    private final TextView latencyStats;
    private final TextView currentLatency;
    private final Handler latencyHandler;
    private final Runnable latencyTicker;
    private final LiquidGlassSeekBar channelDelaySeek;
    private final TextView channelDelayValue;
    private final View channelDelayCard;
    private final View extraBufferGroup;
    private final View experimentalEntry;
    private final LinearLayout deviceVolumeContainer;
    private final List<DeviceVolumeRow> deviceVolumeRows = new ArrayList<>();

    private String leftHost;
    private String rightHost;
    private boolean leftMini;
    private boolean rightMini;
    private boolean syncingNotificationVolume;
    private boolean syncingNotificationAllVolume;
    private boolean syncingLockscreenVolume;
    private boolean syncingVolumeKeyControl;
    private boolean syncingVolumeHud;
    private static final String PREF_LOCKSCREEN_PROMPTED = "lockscreen_volume_prompted";
    private static final String PREF_PAIR_VOLUME_NOTICE = "pair_volume_notice_shown";
    private boolean syncingVolumeMemory;
    private boolean syncingAlacCompression;
    private boolean syncingAutoSync;
    private boolean syncingRedundantPackets;
    private int castModeIndex = CastCoordinator.CAST_MODE_NATIVE;
    private boolean stereoPairActive;

    public AudioPage(Activity activity, View root, SharedPreferences prefs, Host host) {
        this.activity = activity;
        this.prefs = prefs;
        this.host = host;

        routeCard = root.findViewById(R.id.audio_route_card);
        leftName = root.findViewById(R.id.audio_left_name);
        rightName = root.findViewById(R.id.audio_right_name);
        leftModel = root.findViewById(R.id.audio_left_model);
        rightModel = root.findViewById(R.id.audio_right_model);
        leftIcon = root.findViewById(R.id.audio_left_icon);
        rightIcon = root.findViewById(R.id.audio_right_icon);
        status = root.findViewById(R.id.audio_status);
        swap = root.findViewById(R.id.audio_swap);
        volumeLink = root.findViewById(R.id.audio_volume_link);
        volumeLinkValue = root.findViewById(R.id.audio_volume_link_value);
        masterVolume = root.findViewById(R.id.audio_master_volume);
        masterPercent = root.findViewById(R.id.audio_master_pct);
        masterRow = root.findViewById(R.id.audio_master_row);
        notificationVolume = root.findViewById(R.id.chk_notification_volume);
        notificationAllVolume = root.findViewById(R.id.chk_notification_all_volume);
        lockscreenVolume = root.findViewById(R.id.chk_lockscreen_volume);
        volumeKeyControl = root.findViewById(R.id.chk_volume_keys);
        volumeHudControl = root.findViewById(R.id.chk_volume_hud);
        volumeHudDivider = root.findViewById(R.id.div_volume_hud);
        volumeMemory = root.findViewById(R.id.chk_volume_memory);
        alacCompression = root.findViewById(R.id.chk_alac_compression);
        castMode = root.findViewById(R.id.audio_cast_mode);
        autoSync = root.findViewById(R.id.chk_auto_sync);
        redundantPackets = root.findViewById(R.id.chk_redundant_packets);
        delaySeek = root.findViewById(R.id.audio_delay_seek);
        delayValue = root.findViewById(R.id.audio_delay_value);
        latencyStats = root.findViewById(R.id.audio_latency_stats);
        currentLatency = root.findViewById(R.id.audio_current_latency);
        latencyHandler = new Handler(Looper.getMainLooper());
        latencyTicker = new Runnable() {
            @Override
            public void run() {
                if (latencyStats != null) {
                    latencyStats.setText(CastCoordinator.get().syncStatus());
                }
                updateCurrentLatency();
                latencyHandler.postDelayed(this, 1000L);
            }
        };
        channelDelaySeek = root.findViewById(R.id.audio_channel_delay_seek);
        channelDelayValue = root.findViewById(R.id.audio_channel_delay_value);
        channelDelayCard = root.findViewById(R.id.audio_channel_delay_card);
        extraBufferGroup = root.findViewById(R.id.audio_extra_buffer_group);
        masterVolume.setStepSize(5);
        delaySeek.setStepSize(1);
        channelDelaySeek.setStepSize(50);
        experimentalEntry = root.findViewById(R.id.audio_experimental_entry);
        experimentalEntry.setOnClickListener(v -> activity.startActivity(
                new Intent(activity, ExperimentalFeaturesActivity.class)));
        JellyPress.attach(experimentalEntry);
        deviceVolumeContainer = root.findViewById(R.id.audio_device_volume_container);
        wireMasterVolume();
        wireVolumeLink();
        wireNotificationVolume();
        wireVolumeKeyControl();
        wireVolumeHud();
        wireVolumeMemory();
        wireAlacCompression();
        wireCastModes();
        wireAutoSync();
        wireRedundantPackets();
        wirePlaybackDelay();
        wireChannelDelay();
        if (latencyStats != null) {
            latencyStats.setOnClickListener(
                    v -> latencyStats.setText(CastCoordinator.get().syncStatus()));
        }
        if (swap instanceof GlassButton) {
            GlassButton swapButton = (GlassButton) swap;

            swapButton.setImageResource(R.drawable.ic_swap);
            swapButton.setIconTint(0xFFFFFFFF);
            swapButton.setContentGravity(Gravity.CENTER);
            swapButton.setProminent(activity.getColor(R.color.warn), 0.28f);
            swapButton.setAlpha(1f);
        }

        root.findViewById(R.id.audio_left_column)
                .setOnClickListener(v -> identify("左声道", leftName.getText().toString()));
        root.findViewById(R.id.audio_right_column)
                .setOnClickListener(v -> identify("右声道", rightName.getText().toString()));
        swap.setOnClickListener(v -> swapChannels());
        JellyPress.attach(root.findViewById(R.id.audio_left_column));
        JellyPress.attach(root.findViewById(R.id.audio_right_column));
        I18n.translateTree(root);
    }

    private void wireVolumeLink() {
        volumeLinkValue.setText(CastCoordinator.get().volumeLinkName(
                CastCoordinator.get().volumeLinkMode()));
        volumeLink.setOnClickListener(v -> new GlassDialog.Builder(activity,
                (ViewGroup) activity.findViewById(R.id.glass_backdrop))
                .title("主从音量")
                .itemsFirst()
                .message("先分别拖好每台 HomePod 的音量，再选跟随方式。\n\n"
                        + "· 原生：总音量取最高的那台设备，拖动时其余设备按同一比例缩放。\n"
                        + "· 同步：总音量把所有设备设成同一数值。\n"
                        + "· 固定差值：保留每台与总音量的差值，总音量变化时一起移动。\n"
                        + "· 按比例：保留每台与总音量的比例，总音量变化时按比例缩放。\n"
                        + "· 单独调整：总音量不再联动，每台设备独立调节。\n\n"
                        + "切换模式会以当前各台音量为基准重新建立关系。")
                .items(new String[]{"原生", "同步", "固定差值", "按比例", "单独调整"}, which -> {
                    int mode;
                    if (which == 0) {
                        mode = CastCoordinator.VOLUME_LINK_AVERAGE;
                    } else if (which == 4) {
                        mode = CastCoordinator.VOLUME_LINK_INDEPENDENT;
                    } else {
                        mode = which - 1;
                    }
                    CastCoordinator.get().setVolumeLinkMode(mode);
                    updateVolumeLinkUi();
                    for (DeviceVolumeRow row : deviceVolumeRows) {
                        int value = CastCoordinator.get().deviceVolumePercent(row.device.host);
                        row.seek.setProgress(value);
                        row.percent.setText(value + "%");
                    }
                    int master = CastCoordinator.get().volumePercent();
                    masterVolume.setProgress(master);
                    masterPercent.setText(master + "%");
                    GlassToast.show(activity,
                            "主从音量：" + CastCoordinator.volumeLinkName(mode), false);
                })
                .negative("取消", null)
                .show());
        updateVolumeLinkUi();
        JellyPress.attach(volumeLink);
    }

    private void syncLinkedRows(String sourceHost) {
        CastCoordinator c = CastCoordinator.get();
        for (DeviceVolumeRow row : deviceVolumeRows) {
            if (row.device.host == null || row.device.host.equals(sourceHost)
                    || row.seek == null) {
                continue;
            }
            int value = c.deviceVolumePercent(row.device.host);
            row.seek.setProgress(value);
            row.percent.setText(value + "%");
        }
        int master = c.volumePercent();
        if (masterVolume != null) {
            masterVolume.setProgress(master);
        }
        if (masterPercent != null) {
            masterPercent.setText(master + "%");
        }
    }

    private void maybeShowPairVolumeNotice() {
        List<DeviceScanner.Device> selected = host.selectedDevices();
        if (selected == null || selected.size() < 2) {
            return;
        }
        if (prefs.getBoolean(PREF_PAIR_VOLUME_NOTICE, false)) {
            return;
        }
        prefs.edit().putBoolean(PREF_PAIR_VOLUME_NOTICE, true).apply();
        new GlassDialog.Builder(activity,
                (ViewGroup) activity.findViewById(R.id.glass_backdrop))
                .title("立体声对与独立音量")
                .message("如果两台 HomePod 在家庭 App 里仍然是立体声对，系统会强制它们音量一致，"
                        + "这时即便响投分开发送，实际声音也可能被接收端同步。\n\n"
                        + "遇到这种情况，需要先在家庭 App 取消立体声。")
                .positive("知道了", null)
                .show();
    }

    private void updateVolumeLinkUi() {
        int mode = CastCoordinator.get().volumeLinkMode();
        volumeLinkValue.setText(CastCoordinator.volumeLinkName(mode));
        List<DeviceScanner.Device> selected = host.selectedDevices();
        int count = selected == null ? 0 : selected.size();
        boolean independent = mode == CastCoordinator.VOLUME_LINK_INDEPENDENT && count >= 2;
        if (masterRow != null) {
            masterRow.setVisibility(independent ? View.GONE : View.VISIBLE);
        }
        if (masterPercent != null) {
            masterPercent.setVisibility(independent ? View.GONE : View.VISIBLE);
        }
    }

    private int displayMasterVolume() {
        int current = CastCoordinator.get().volumePercent();
        if (!CastCoordinator.get().isActive()) {
            int remembered = CastCoordinator.get().rememberedMasterVolume(activity);
            if (remembered >= 0) {
                return remembered;
            }
        }
        return current;
    }

    private int displayDeviceVolume(DeviceScanner.Device device) {
        int current = CastCoordinator.get().deviceVolumePercent(device.host);
        if (!CastCoordinator.get().isActive()) {
            int remembered = CastCoordinator.get().rememberedDeviceVolume(
                    activity, device.host, device.name);
            if (remembered >= 0) {
                return remembered;
            }
        }
        return current;
    }

    private void wireMasterVolume() {
        masterVolume.setMax(100);
        int initialMaster = displayMasterVolume();
        masterVolume.setProgress(initialMaster);
        masterPercent.setText(initialMaster + "%");
        masterVolume.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (fromUser) {
                    masterPercent.setText(progress + "%");
                    CastCoordinator.get().setVolume(progress);
                    for (DeviceVolumeRow row : deviceVolumeRows) {
                        int value = CastCoordinator.get().deviceVolumePercent(row.device.host);
                        row.seek.setProgress(value);
                        row.percent.setText(value + "%");
                    }
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
                Haptics.press(seekBar);
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
                int value = seekBar.getProgress();
                CastCoordinator.get().setVolume(value);
                for (DeviceVolumeRow row : deviceVolumeRows) {
                    int per = CastCoordinator.get().deviceVolumePercent(row.device.host);
                    row.seek.setProgress(per);
                    row.percent.setText(per + "%");
                }
                masterPercent.setText(value + "%");
            }
        });
    }

    private void wireNotificationVolume() {
        if (notificationVolume == null) {
            return;
        }
        boolean enabled = prefs.getBoolean(CastingService.PREF_NOTIFICATION_VOLUME, true);
        syncingNotificationVolume = true;
        notificationVolume.setChecked(enabled);
        syncingNotificationVolume = false;
        updateNotificationAllVisibility(enabled);
        updateLockscreenVolumeVisibility(enabled);
        if (lockscreenVolume != null) {
            boolean lockEnabled = prefs.getBoolean(CastingService.PREF_LOCKSCREEN_VOLUME, true);
            syncingLockscreenVolume = true;
            lockscreenVolume.setChecked(lockEnabled);
            syncingLockscreenVolume = false;
            lockscreenVolume.setOnCheckedChangeListener((button, checked) -> {
                if (syncingLockscreenVolume) {
                    return;
                }
                if (!checked) {
                    prefs.edit().putBoolean(CastingService.PREF_LOCKSCREEN_VOLUME, false).apply();
                    CastingService.refreshVolumeNotification();
                    GlassToast.show(activity, "已关闭：锁屏不显示音量控制", false);
                    return;
                }
                requestLockscreenAuthorization();
            });
        }
        notificationVolume.setOnCheckedChangeListener((button, checked) -> {
            if (syncingNotificationVolume) {
                return;
            }
            prefs.edit().putBoolean(CastingService.PREF_NOTIFICATION_VOLUME, checked).apply();
            updateNotificationAllVisibility(checked);
            updateLockscreenVolumeVisibility(checked);
            CastingService.refreshVolumeNotification();
            if (checked && !notificationsAllowed()) {
                GlassToast.show(activity,
                        "已开启；投送时请允许通知权限，通知栏才会显示音量控制", true);
            } else {
                GlassToast.show(activity, checked
                        ? "已开启：投送时可在通知中心调节音量"
                        : "已关闭通知中心音量控制", false);
            }
        });

        if (notificationAllVolume == null) {
            return;
        }
        boolean allEnabled = prefs.getBoolean(
                CastingService.PREF_NOTIFICATION_VOLUME_ALL, false);
        syncingNotificationAllVolume = true;
        notificationAllVolume.setChecked(allEnabled);
        syncingNotificationAllVolume = false;
        notificationAllVolume.setOnCheckedChangeListener((button, checked) -> {
            if (syncingNotificationAllVolume) {
                return;
            }
            prefs.edit()
                    .putBoolean(CastingService.PREF_NOTIFICATION_VOLUME_ALL, checked)
                    .apply();
            CastingService.refreshVolumeNotification();
            GlassToast.show(activity, checked
                    ? "已开启：通知中心会显示每台设备的音量条"
                    : "已关闭：通知中心只显示总音量", false);
        });
    }

    private void updateNotificationAllVisibility(boolean visible) {
        if (notificationAllVolume != null) {
            notificationAllVolume.setVisibility(visible ? View.VISIBLE : View.GONE);
        }
    }

    private void updateLockscreenVolumeVisibility(boolean visible) {
        if (lockscreenVolume != null) {
            lockscreenVolume.setVisibility(visible ? View.VISIBLE : View.GONE);
            I18n.translateTree(lockscreenVolume);
        }
    }

    private void requestLockscreenAuthorization() {
        if (activity instanceof MainActivity) {
            ((MainActivity) activity).requestNotificationPermission(
                    this::showLockscreenPermissionGuide,
                    this::revertLockscreenSwitch);
        } else if (!notificationsAllowed()) {
            GlassToast.show(activity, "需要允许通知权限，锁屏音量控制才能使用", true);
            revertLockscreenSwitch();
        } else {
            showLockscreenPermissionGuide();
        }
    }

    private void showLockscreenPermissionGuide() {
        if (prefs.getBoolean(PREF_LOCKSCREEN_PROMPTED, false)) {
            enableLockscreenVolume();
            return;
        }
        new GlassDialog.Builder(activity,
                (ViewGroup) activity.findViewById(R.id.glass_backdrop))
                .title("授权锁屏通知")
                .message("锁屏音量控制需要允许响投的锁屏通知。\n\n"
                        + "请进入系统通知设置，打开「锁屏通知」；否则锁屏可能不会显示音量按钮。")
                .positive("去设置", () -> {
                    prefs.edit()
                            .putBoolean(PREF_LOCKSCREEN_PROMPTED, true)
                            .putBoolean(CastingService.PREF_LOCKSCREEN_VOLUME, true)
                            .apply();
                    syncLockscreenSwitch(true);
                    CastingService.refreshVolumeNotification();
                    openNotificationSettings();
                    GlassToast.show(activity, "已开启：请允许响投的锁屏通知", false);
                })
                .negative("取消", this::revertLockscreenSwitch)
                .show();
    }

    private void enableLockscreenVolume() {
        prefs.edit().putBoolean(CastingService.PREF_LOCKSCREEN_VOLUME, true).apply();
        syncLockscreenSwitch(true);
        CastingService.refreshVolumeNotification();
        GlassToast.show(activity, "已开启：锁屏会显示音量控制", false);
    }

    private void revertLockscreenSwitch() {
        prefs.edit().putBoolean(CastingService.PREF_LOCKSCREEN_VOLUME, false).apply();
        syncLockscreenSwitch(false);
        CastingService.refreshVolumeNotification();
    }

    private void syncLockscreenSwitch(boolean checked) {
        if (lockscreenVolume == null) {
            return;
        }
        syncingLockscreenVolume = true;
        lockscreenVolume.setChecked(checked);
        syncingLockscreenVolume = false;
    }

    private void openNotificationSettings() {
        Intent intent = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, activity.getPackageName());
        try {
            activity.startActivity(intent);
        } catch (Exception e) {
            try {
                activity.startActivity(new Intent(Settings.ACTION_SETTINGS));
            } catch (Exception ignored) {
            }
        }
    }

    private void wireVolumeKeyControl() {
        if (volumeKeyControl == null) {
            return;
        }
        boolean enabled = prefs.getBoolean(CastingService.PREF_VOLUME_KEY_CONTROL, true);
        syncingVolumeKeyControl = true;
        volumeKeyControl.setChecked(enabled);
        syncingVolumeKeyControl = false;
        volumeKeyControl.setOnCheckedChangeListener((button, checked) -> {
            if (syncingVolumeKeyControl) {
                return;
            }
            if (checked) {
                prefs.edit()
                        .putBoolean(CastingService.PREF_VOLUME_KEY_CONTROL, true)
                        .putBoolean(CastingService.PREF_VOLUME_HUD, true)
                        .apply();
            } else {
                prefs.edit()
                        .putBoolean(CastingService.PREF_VOLUME_KEY_CONTROL, false)
                        .apply();
            }
            syncVolumeHudRow();
            if (checked) {
                requestOverlayPermission(activity);
                requestAccessibility(activity);
                VolumeHud.get().show(activity, CastCoordinator.get().volumePercent());
            }
            GlassToast.show(activity, checked
                    ? "已开启：音量键由响投接管"
                    : "已关闭：音量键恢复调节本机音量", false);
        });
    }

    private static void requestAccessibility(Activity activity) {
        if (activity == null || AutoCastAccessibilityService.isEnabled(activity)) {
            return;
        }
        GlassToast.show(activity, "后台接管音量键需要在无障碍中启用「响投」", false);
        try {
            activity.startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
        } catch (Exception ignored) {
        }
    }

    private static void requestOverlayPermission(Activity activity) {
        if (activity == null || Settings.canDrawOverlays(activity)) {
            return;
        }
        try {
            Intent intent = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    android.net.Uri.parse("package:" + activity.getPackageName()));
            activity.startActivity(intent);
        } catch (Exception e) {
            try {
                activity.startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION));
            } catch (Exception ignored) {
            }
        }
    }

    private void wireVolumeHud() {
        syncVolumeHudRow();
        if (volumeHudControl == null) {
            return;
        }
        volumeHudControl.setOnCheckedChangeListener((button, checked) -> {
            if (syncingVolumeHud) {
                return;
            }
            prefs.edit().putBoolean(CastingService.PREF_VOLUME_HUD, checked).apply();
            if (checked) {
                VolumeHud.get().show(activity, CastCoordinator.get().volumePercent());
            } else {
                VolumeHud.get().dismiss();
            }
        });
    }

    private void syncVolumeHudRow() {
        boolean keyEnabled = prefs.getBoolean(CastingService.PREF_VOLUME_KEY_CONTROL, true);
        boolean hudEnabled = prefs.getBoolean(CastingService.PREF_VOLUME_HUD, true);
        if (volumeHudControl != null) {
            syncingVolumeHud = true;
            volumeHudControl.setChecked(hudEnabled);
            syncingVolumeHud = false;
            volumeHudControl.setVisibility(keyEnabled ? View.VISIBLE : View.GONE);
        }
        if (volumeHudDivider != null) {
            volumeHudDivider.setVisibility(keyEnabled ? View.VISIBLE : View.GONE);
        }
    }

    private void wireVolumeMemory() {
        if (volumeMemory == null) {
            return;
        }
        boolean enabled = prefs.getBoolean(CastCoordinator.PREF_VOLUME_MEMORY, false);
        syncingVolumeMemory = true;
        volumeMemory.setChecked(enabled);
        syncingVolumeMemory = false;
        volumeMemory.setOnCheckedChangeListener((button, checked) -> {
            if (syncingVolumeMemory) {
                return;
            }
            prefs.edit().putBoolean(CastCoordinator.PREF_VOLUME_MEMORY, checked).apply();
            if (checked) {
                saveChannels();
                CastCoordinator.get().saveVolumeMemory();
            }
            GlassToast.show(activity, checked
                    ? "已开启：连接后恢复上次各设备的音量"
                    : "已关闭：连接时使用默认音量", true);
        });
    }

    private void wireAlacCompression() {
        if (alacCompression == null) {
            return;
        }
        boolean enabled = prefs.getBoolean(CastingService.PREF_ALAC_COMPRESSION, true);
        syncingAlacCompression = true;
        alacCompression.setChecked(enabled);
        syncingAlacCompression = false;
        alacCompression.setOnCheckedChangeListener((button, checked) -> {
            if (syncingAlacCompression) {
                return;
            }
            prefs.edit().putBoolean(CastingService.PREF_ALAC_COMPRESSION, checked).apply();
            CastCoordinator.get().setAlacCompressionEnabled(checked);
            GlassToast.show(activity, checked
                    ? "已开启 ALAC 极致压缩（无损，最大压缩率）"
                    : "已关闭 ALAC 压缩，改用未压缩 PCM", false);
        });
    }

    private void wireCastModes() {
        if (castMode == null) {
            return;
        }
        boolean hasAnyModePref = prefs.contains(CastCoordinator.PREF_NATIVE_MODE)
                || prefs.contains(CastCoordinator.PREF_WEAK_NETWORK)
                || prefs.contains(CastCoordinator.PREF_PERFORMANCE_MODE)
                || prefs.contains(CastCoordinator.PREF_ULTRA_MODE);
        boolean ultra = prefs.getBoolean(
                CastCoordinator.PREF_ULTRA_MODE, false);
        boolean perf = prefs.getBoolean(
                CastCoordinator.PREF_PERFORMANCE_MODE, false);
        boolean weak = prefs.getBoolean(CastCoordinator.PREF_WEAK_NETWORK, false);
        boolean natural = prefs.getBoolean(
                CastCoordinator.PREF_NATIVE_MODE, !perf && !weak && !ultra);
        if (!hasAnyModePref) {

            perf = false;
            weak = false;
            ultra = false;
            natural = true;
        } else if (ultra) {
            perf = false;
            weak = false;
            natural = false;
        } else if (perf) {
            ultra = false;
            weak = false;
            natural = false;
        } else if (weak) {
            ultra = false;
            perf = false;
            natural = false;
        } else {
            ultra = false;
            natural = true;
            weak = false;
            perf = false;
        }
        castModeIndex = ultra ? CastCoordinator.CAST_MODE_ULTRA
                : (perf ? CastCoordinator.CAST_MODE_PERFORMANCE
                : (weak ? CastCoordinator.CAST_MODE_WEAK : CastCoordinator.CAST_MODE_NATIVE));
        if (!hasAnyModePref) {
            castModeIndex = CastCoordinator.DEFAULT_CAST_MODE;
        }
        castMode.setItems("原生", "弱网", "性能", "极致");
        castMode.setSelected(castModeIndex, false);
        castMode.post(castMode::refreshSelection);
        prefs.edit()
                .putBoolean(CastCoordinator.PREF_NATIVE_MODE, natural)
                .putBoolean(CastCoordinator.PREF_WEAK_NETWORK, weak)
                .putBoolean(CastCoordinator.PREF_PERFORMANCE_MODE, perf)
                .putBoolean(CastCoordinator.PREF_ULTRA_MODE, ultra)
                .apply();
        CastCoordinator.get().setCastMode(castModeIndex);
        castMode.setOnSegmentSelectedListener(index -> {
            applyCastMode(index);
            String name = index == CastCoordinator.CAST_MODE_NATIVE ? "原生模式"
                    : (index == CastCoordinator.CAST_MODE_WEAK ? "弱网模式"
                    : (index == CastCoordinator.CAST_MODE_ULTRA ? "极致模式" : "性能模式"));
            GlassToast.show(activity, "已切换到" + name, false);
        });
    }

    private void applyCastMode(int index) {
        int mode = Math.max(CastCoordinator.CAST_MODE_NATIVE,
                Math.min(CastCoordinator.CAST_MODE_ULTRA, index));
        castModeIndex = mode;
        boolean natural = mode == CastCoordinator.CAST_MODE_NATIVE;
        boolean weak = mode == CastCoordinator.CAST_MODE_WEAK;
        boolean perf = mode == CastCoordinator.CAST_MODE_PERFORMANCE;
        boolean ultra = mode == CastCoordinator.CAST_MODE_ULTRA;
        castMode.setSelected(mode, true);
        prefs.edit()
                .putBoolean(CastCoordinator.PREF_NATIVE_MODE, natural)
                .putBoolean(CastCoordinator.PREF_WEAK_NETWORK, weak)
                .putBoolean(CastCoordinator.PREF_PERFORMANCE_MODE, perf)
                .putBoolean(CastCoordinator.PREF_ULTRA_MODE, ultra)
                .putInt("playback_delay_ms", 0)
                .apply();
        CastCoordinator coordinator = CastCoordinator.get();
        coordinator.setCastMode(mode);
        if (delaySeek != null) {
            delaySeek.setProgress(0);
            renderDelay(0);
        }
        updateExtraBufferVisibility();
        boolean live = coordinator.isActive();
        if (live) {
            coordinator.setPlaybackDelayMs(0);
            if (!coordinator.restartNow()) {
                activity.getWindow().getDecorView().postDelayed(() -> {
                    if (coordinator.isActive()) {
                        coordinator.restartNow();
                    }
                }, 800L);
            }
        }
    }

    private void updateExtraBufferVisibility() {
        if (extraBufferGroup != null) {
            extraBufferGroup.setVisibility(
                    isLeanCastMode() ? View.GONE : View.VISIBLE);
        }
    }

    private void wireAutoSync() {
        if (autoSync == null) {
            return;
        }
        boolean enabled = prefs.getBoolean(
                CastCoordinator.PREF_AUTO_SYNC_COMPENSATION, false);
        syncingAutoSync = true;
        autoSync.setChecked(enabled);
        syncingAutoSync = false;
        autoSync.setOnCheckedChangeListener((button, checked) -> {
            if (syncingAutoSync) {
                return;
            }
            prefs.edit().putBoolean(
                    CastCoordinator.PREF_AUTO_SYNC_COMPENSATION, checked).apply();
            CastCoordinator.get().setAutoSyncCompensationEnabled(checked);
            if (latencyStats != null) {
                latencyStats.setText(CastCoordinator.get().syncStatus());
            }
            GlassToast.show(activity, checked
                    ? (CastCoordinator.get().isActive()
                    ? "已开启自动同步补偿，正在对齐设备时延"
                    : "已开启多设备自动同步补偿")
                    : "已关闭自动同步补偿，仅保留手动延迟", false);
        });
    }

    private boolean notificationsAllowed() {
        return Build.VERSION.SDK_INT < 33
                || activity.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                == PackageManager.PERMISSION_GRANTED;
    }

    private void wireRedundantPackets() {
        if (redundantPackets == null) {
            return;
        }
        if (!prefs.getBoolean("redundant_default_off_applied", false)) {
            prefs.edit()
                    .putBoolean(CastCoordinator.PREF_REDUNDANT_PACKETS, false)
                    .putBoolean("redundant_default_off_applied", true)
                    .apply();
        }
        boolean enabled = prefs.getBoolean(
                CastCoordinator.PREF_REDUNDANT_PACKETS, false);
        syncingRedundantPackets = true;
        redundantPackets.setChecked(enabled);
        syncingRedundantPackets = false;
        redundantPackets.setOnCheckedChangeListener((button, checked) -> {
            if (syncingRedundantPackets) {
                return;
            }
            if (!checked) {
                setRedundantPackets(false);
                return;
            }
            new GlassDialog.Builder(activity,
                    (ViewGroup) activity.findViewById(R.id.glass_backdrop))
                    .title("开启自适应冗余？")
                    .message("自适应冗余仅建议在网络较差时使用。\n\n"
                            + "开启后会在检测到丢包时补发音频包，用来减少断音；"
                            + "代价是带宽翻倍。\n\n"
                            + "网络良好时开启，反而可能造成音频卡顿、杂音或延迟波动。")
                    .positive("仍然打开", () -> setRedundantPackets(true))
                    .negative("取消", () -> setRedundantPackets(false))
                    .show();
        });
    }

    private void setRedundantPackets(boolean enabled) {
        syncingRedundantPackets = true;
        redundantPackets.setChecked(enabled);
        syncingRedundantPackets = false;
        prefs.edit().putBoolean(
                CastCoordinator.PREF_REDUNDANT_PACKETS, enabled).apply();
        CastCoordinator.get().setRedundantPacketsEnabled(enabled);
    }

    private void applyRedundantVisibility(int selectedCount) {
        if (redundantPackets == null) {
            return;
        }
        boolean single = selectedCount == 1;
        redundantPackets.setVisibility(single ? View.VISIBLE : View.GONE);
        if (single) {
            boolean enabled = prefs.getBoolean(
                    CastCoordinator.PREF_REDUNDANT_PACKETS, false);
            redundantPackets.setChecked(enabled);
            CastCoordinator.get().setRedundantPacketsEnabled(enabled);
        } else {
            CastCoordinator.get().setRedundantPacketsEnabled(false);
        }
    }

    private void wirePlaybackDelay() {

        if (!prefs.getBoolean("playback_extra_delay_migrated", false)) {
            prefs.edit()
                    .putInt("playback_delay_ms", 0)
                    .putBoolean("playback_extra_delay_migrated", true)
                    .apply();
        }
        delaySeek.setMax(20);
        int extra = Math.max(0, Math.min(10000,
                prefs.getInt("playback_delay_ms", 0)));
        int step = Math.max(0, Math.min(20, Math.round(extra / 500f)));
        delaySeek.setProgress(step);
        renderDelay(step * 500);
        updateExtraBufferVisibility();
        delaySeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (!fromUser || isLeanCastMode()) {
                    return;
                }
                renderDelay(progress * 500);
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
                if (!isLeanCastMode()) {
                    Haptics.press(seekBar);
                }
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
                if (isLeanCastMode()) {
                    return;
                }
                int value = seekBar.getProgress() * 500;
                prefs.edit().putInt("playback_delay_ms", value).apply();
                renderDelay(value);
                boolean active = CastCoordinator.get().isActive();
                if (active) {
                    CastCoordinator.get().setPlaybackDelayMs(value);
                }
                String amount = formatDelay(modeProtocolLatencyMs() + value);
                String note = active
                        ? "播放延迟已设为 " + amount + "，已立即生效"
                        : "播放延迟已设为 " + amount + "，下次投送生效";
                GlassToast.show(activity, note, false);
            }
        });
    }

    private boolean isLeanCastMode() {
        return castModeIndex == CastCoordinator.CAST_MODE_PERFORMANCE
                || castModeIndex == CastCoordinator.CAST_MODE_ULTRA;
    }

    private int modeProtocolLatencyMs() {
        switch (castModeIndex) {
            case CastCoordinator.CAST_MODE_WEAK:
                return 800;
            case CastCoordinator.CAST_MODE_PERFORMANCE:
                return 250;
            case CastCoordinator.CAST_MODE_ULTRA:
                return 200;
            case CastCoordinator.CAST_MODE_NATIVE:
            default:
                return 2000;
        }
    }

    private void renderDelay(int extraMs) {
        if (castModeIndex == CastCoordinator.CAST_MODE_ULTRA) {
            delayValue.setText("极致 · 基于当前网络");
        } else if (castModeIndex == CastCoordinator.CAST_MODE_PERFORMANCE) {
            delayValue.setText("基于当前网络性能");
        } else {
            int total = modeProtocolLatencyMs() + Math.max(0, extraMs);
            delayValue.setText(total <= 0 ? "0 秒" : formatDelay(total));
        }
        updateCurrentLatency();
    }

    private void updateCurrentLatency() {
        if (currentLatency == null) {
            return;
        }
        int ms = CastCoordinator.get().currentLatencyMs();
        if (ms < 0) {
            currentLatency.setText(CastCoordinator.get().isActive()
                    ? "连接中" : "未投送");
            return;
        }
        ms = Math.max(0, ms / 2);
        currentLatency.setText("约 " + formatDelay(ms));
    }

    private void wireChannelDelay() {
        if (channelDelaySeek == null || channelDelayValue == null) {
            return;
        }
        channelDelaySeek.setMax(2000);
        int ms = Math.max(-1000, Math.min(1000,
                prefs.getInt(ChannelLayout.PREF_STEREO_DELAY_MS, 0)));
        channelDelaySeek.setProgress(ms + 1000);
        renderChannelDelay(ms);
        channelDelaySeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (!fromUser) {
                    return;
                }
                renderChannelDelay(progress - 1000);
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
                Haptics.press(seekBar);
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
                int value = Math.max(-1000, Math.min(1000,
                        seekBar.getProgress() - 1000));
                prefs.edit().putInt(ChannelLayout.PREF_STEREO_DELAY_MS, value).apply();
                renderChannelDelay(value);
                boolean active = CastCoordinator.get().isActive();
                if (active) {
                    CastCoordinator.get().setChannelDelayMs(value);
                }
                String note = active
                        ? "左右声道时延已设为 " + formatChannelDelay(value)
                        + "，已立即生效"
                        : "左右声道时延已设为 " + formatChannelDelay(value)
                        + "，下次投送生效";
                GlassToast.show(activity, note, false);
            }
        });
    }

    private void renderChannelDelay(int ms) {
        channelDelayValue.setText(formatChannelDelay(ms));
    }

    private String formatChannelDelay(int ms) {
        if (ms == 0) {
            return "0.000 秒";
        }
        String side = ms > 0 ? "右 +" : "左 +";
        return String.format(Locale.CHINA, "%s%.3f 秒", side, Math.abs(ms) / 1000f);
    }

    private String formatDelay(int ms) {
        return String.format(Locale.CHINA, "%.2f 秒", Math.max(0, ms) / 1000f);
    }

    private void addSingleDeviceVolume(DeviceScanner.Device device) {
        LinearLayout block = new LinearLayout(activity);
        block.setOrientation(LinearLayout.VERTICAL);
        block.setPadding(0, dp(7), 0, dp(3));

        TextView name = new TextView(activity);
        name.setText(device.name + I18n.t(activity, " · 音量"));
        name.setTextColor(activity.getColor(R.color.text_secondary));
        name.setTextSize(12);
        name.setMaxLines(1);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        try {
            name.setTypeface(activity.getResources().getFont(R.font.noto_sans_sc_bold));
        } catch (Throwable ignored) {
        }
        block.addView(name, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));

        LinearLayout sliderRow = new LinearLayout(activity);
        sliderRow.setOrientation(LinearLayout.HORIZONTAL);
        sliderRow.setGravity(Gravity.CENTER_VERTICAL);
        sliderRow.setPadding(0, dp(1), 0, 0);

        LiquidGlassSeekBar seek = new LiquidGlassSeekBar(activity);
        seek.setMax(100);
        seek.setStepSize(5);
        seek.setProgress(displayDeviceVolume(device));
        sliderRow.addView(seek, new LinearLayout.LayoutParams(0, dp(30), 1f));

        TextView pct = new TextView(activity);
        pct.setText(seek.getProgress() + "%");
        pct.setTextColor(activity.getColor(R.color.muted));
        pct.setTextSize(10);
        pct.setGravity(Gravity.END);
        LinearLayout.LayoutParams pctLp = new LinearLayout.LayoutParams(dp(40),
                LinearLayout.LayoutParams.WRAP_CONTENT);
        pctLp.leftMargin = dp(6);
        sliderRow.addView(pct, pctLp);
        block.addView(sliderRow, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));

        DeviceVolumeRow volumeRow = new DeviceVolumeRow(device, seek, pct);
        deviceVolumeRows.add(volumeRow);
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                if (fromUser) {
                    pct.setText(progress + "%");
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar bar) {
                Haptics.press(bar);
            }

            @Override
            public void onStopTrackingTouch(SeekBar bar) {
                int value = bar.getProgress();
                CastCoordinator.get().setDeviceVolume(device.host, value);
                pct.setText(value + "%");
            }
        });
        deviceVolumeContainer.addView(block);
    }

    private void rebuildDeviceVolumes() {
        if (deviceVolumeContainer == null) {
            return;
        }
        deviceVolumeContainer.removeAllViews();
        deviceVolumeRows.clear();
        List<DeviceScanner.Device> selected = host.selectedDevices();
        if (selected == null || selected.isEmpty()) {
            TextView empty = new TextView(activity);
            empty.setText("未选择设备");
            empty.setTextColor(activity.getColor(R.color.muted));
            empty.setTextSize(11);
            empty.setPadding(0, dp(10), 0, dp(6));
            deviceVolumeContainer.addView(empty);
            return;
        }
        if (selected.size() == 1) {
            int initialSingle = displayMasterVolume();
            masterVolume.setProgress(initialSingle);
            masterPercent.setText(initialSingle + "%");
            DeviceScanner.Device only = selected.get(0);
            if (only != null && (only.isAppleTVReceiver() || only.isMacReceiver())) {
                addSingleDeviceVolume(only);
            }
            return;
        }
        if (stereoPairActive && selected.size() == 2) {
            DeviceScanner.Device left = null;
            DeviceScanner.Device right = null;
            for (DeviceScanner.Device device : selected) {
                if (device.host == null) {
                    continue;
                }
                if (device.host.equals(leftHost)) {
                    left = device;
                } else if (device.host.equals(rightHost)) {
                    right = device;
                }
            }
            if (left != null && right != null) {
                List<DeviceScanner.Device> ordered = new ArrayList<>(2);
                ordered.add(left);
                ordered.add(right);
                selected = ordered;
            }
        }

        int layout = ChannelLayout.fromPref(prefs.getString(ChannelLayout.PREF_KEY, "multi"));
        for (int i = 0; i < selected.size(); i++) {
            DeviceScanner.Device device = selected.get(i);
            int route = ChannelLayout.customModeFor(prefs, device.host);
            String role = volumeRole(layout, selected.size(), i, device.host);

            LinearLayout block = new LinearLayout(activity);
            block.setOrientation(LinearLayout.VERTICAL);
            block.setPadding(0, dp(7), 0, dp(3));

            LinearLayout titleRow = new LinearLayout(activity);
            titleRow.setOrientation(LinearLayout.HORIZONTAL);
            titleRow.setGravity(Gravity.CENTER_VERTICAL);

            TextView name = new TextView(activity);
            name.setText(device.name);
            name.setTextColor(activity.getColor(R.color.text_secondary));
            name.setTextSize(12);
            name.setMaxLines(1);
            name.setEllipsize(android.text.TextUtils.TruncateAt.END);
            try {
                name.setTypeface(activity.getResources().getFont(R.font.noto_sans_sc_bold));
            } catch (Throwable ignored) {
            }
            LinearLayout.LayoutParams nameLp = new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            nameLp.rightMargin = dp(8);
            titleRow.addView(name, nameLp);

            TextView routeChip = new TextView(activity);
            routeChip.setText(role);
            routeChip.setTextColor(0xFFFFFFFF);
            routeChip.setTextSize(12);
            routeChip.setTypeface(Typeface.DEFAULT_BOLD);
            routeChip.setIncludeFontPadding(false);
            routeChip.setMaxLines(1);
            routeChip.setGravity(Gravity.CENTER);
            routeChip.setMinWidth(dp(44));
            routeChip.setBackgroundResource(R.drawable.bg_pill_glass);
            routeChip.setPadding(dp(9), 0, dp(9), 0);
            routeChip.setOnClickListener(v -> {
                int next = route == ChannelLayout.ROUTE_STEREO
                        ? ChannelLayout.ROUTE_LEFT
                        : route == ChannelLayout.ROUTE_LEFT
                        ? ChannelLayout.ROUTE_RIGHT : ChannelLayout.ROUTE_STEREO;
                ChannelLayout.setCustomMode(prefs, device.host, next);
                prefs.edit().putString(ChannelLayout.PREF_KEY,
                        ChannelLayout.toPref(ChannelLayout.CUSTOM)).apply();
                rebuildDeviceVolumes();
                GlassToast.show(activity,
                        device.name + " → " + ChannelLayout.routeName(next)
                                + (CastCoordinator.get().isActive()
                                ? "，正在重新分配声道" : "，开始投送后生效"), false);
                if (CastCoordinator.get().isActive()) {
                    CastCoordinator.get().restartNow();
                }
            });
            LinearLayout.LayoutParams chipLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, dp(26));
            titleRow.addView(routeChip, chipLp);
            block.addView(titleRow, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT));

            LinearLayout sliderRow = new LinearLayout(activity);
            sliderRow.setOrientation(LinearLayout.HORIZONTAL);
            sliderRow.setGravity(Gravity.CENTER_VERTICAL);
            sliderRow.setPadding(0, dp(1), 0, 0);

            LiquidGlassSeekBar seek = new LiquidGlassSeekBar(activity);
            seek.setMax(100);
            seek.setStepSize(5);
            seek.setProgress(displayDeviceVolume(device));
            sliderRow.addView(seek, new LinearLayout.LayoutParams(0, dp(30), 1f));

            TextView pct = new TextView(activity);
            pct.setText(seek.getProgress() + "%");
            pct.setTextColor(activity.getColor(R.color.muted));
            pct.setTextSize(10);
            pct.setGravity(Gravity.END);
            LinearLayout.LayoutParams pctLp = new LinearLayout.LayoutParams(dp(40),
                    LinearLayout.LayoutParams.WRAP_CONTENT);
            pctLp.leftMargin = dp(6);
            sliderRow.addView(pct, pctLp);
            block.addView(sliderRow, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT));

            DeviceVolumeRow volumeRow = new DeviceVolumeRow(device, seek, pct);
            deviceVolumeRows.add(volumeRow);
            seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override
                public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                    if (!fromUser) {
                        return;
                    }
                    pct.setText(progress + "%");
                    CastCoordinator.get().setDeviceVolumeFromUi(device.host, progress);
                    syncLinkedRows(device.host);
                }

                @Override
                public void onStartTrackingTouch(SeekBar bar) {
                    Haptics.press(bar);
                    maybeShowPairVolumeNotice();
                }

                @Override
                public void onStopTrackingTouch(SeekBar bar) {
                    int value = bar.getProgress();
                    CastCoordinator.get().setDeviceVolumeFromUi(device.host, value);
                    pct.setText(value + "%");
                    syncLinkedRows(device.host);
                }
            });
            deviceVolumeContainer.addView(block);

            if (i < selected.size() - 1) {
                View divider = new View(activity);
                divider.setBackgroundColor(activity.getColor(R.color.divider));
                LinearLayout.LayoutParams dividerLp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, dp(1));
                dividerLp.leftMargin = dp(2);
                dividerLp.rightMargin = dp(2);
                deviceVolumeContainer.addView(divider, dividerLp);
            }
        }
        int initialMaster = displayMasterVolume();
        masterVolume.setProgress(initialMaster);
        masterPercent.setText(initialMaster + "%");
    }

    public void updateVolumeFromReceiver() {
        CastCoordinator c = CastCoordinator.get();
        int master = c.volumePercent();
        if (masterVolume != null && !masterVolume.isPressed()) {
            masterVolume.setProgress(master);
        }
        if (masterPercent != null) {
            masterPercent.setText(master + "%");
        }
        for (DeviceVolumeRow row : deviceVolumeRows) {
            if (row.seek == null || row.seek.isPressed()) {
                continue;
            }
            int value = c.deviceVolumePercent(row.device.host);
            row.seek.setProgress(value);
            row.percent.setText(value + "%");
        }
    }

    public void onShown() {
        if (castMode != null) {
            castMode.post(castMode::refreshSelection);
        }
        if (latencyStats == null && currentLatency == null) {
            return;
        }
        latencyHandler.removeCallbacks(latencyTicker);
        latencyTicker.run();
    }

    public void onHidden() {
        latencyHandler.removeCallbacks(latencyTicker);
    }

    public void refresh(DeviceScanner.Device[] pair) {
        if (autoSync != null) {
            syncingAutoSync = true;
            autoSync.setChecked(prefs.getBoolean(
                    CastCoordinator.PREF_AUTO_SYNC_COMPENSATION, false));
            syncingAutoSync = false;
        }
        if (latencyStats != null) {
            latencyStats.setText(CastCoordinator.get().syncStatus());
        }
        boolean notificationVolume = prefs.getBoolean(
                CastingService.PREF_NOTIFICATION_VOLUME, true);
        updateNotificationAllVisibility(notificationVolume);
        updateLockscreenVolumeVisibility(notificationVolume);
        updateCurrentLatency();
        List<DeviceScanner.Device> selected = host.selectedDevices();
        int selectedCount = selected == null ? 0 : selected.size();
        applyRedundantVisibility(selectedCount);
        stereoPairActive = pair != null && pair.length >= 2
                && selectedCount == 2 && host.isStereoPairActive();
        if (stereoPairActive) {
            leftHost = pair[0].host;
            rightHost = pair[1].host;
        }
        rebuildDeviceVolumes();
        updateVolumeLinkUi();
        volumeLink.setVisibility(selectedCount >= 2 ? View.VISIBLE : View.GONE);
        int layout = ChannelLayout.fromPref(prefs.getString(ChannelLayout.PREF_KEY, "multi"));
        boolean channelSplit = stereoPairActive
                || (layout == ChannelLayout.PANORAMA && selectedCount == 4)
                || (layout == ChannelLayout.CUSTOM && selectedCount >= 2);
        if (channelDelayCard != null) {
            channelDelayCard.setVisibility(channelSplit ? View.VISIBLE : View.GONE);
        }
        boolean stereoLayout = stereoPairActive;
        boolean hasPair = stereoPairActive;
        routeCard.setVisibility(hasPair ? View.VISIBLE : View.GONE);
        if (!hasPair) {
            leftHost = null;
            rightHost = null;
            leftMini = false;
            rightMini = false;
            leftName.setText("HomePod");
            rightName.setText("HomePod");
            applyModel(leftIcon, leftModel, false);
            applyModel(rightIcon, rightModel, false);
            swap.setEnabled(false);
            swap.setAlpha(0.4f);
            int count = selectedCount;
            if (count == 0) {
                status.setText("未选择 HomePod");
            } else if (count == 1) {
                String singleRole = layout == ChannelLayout.CUSTOM
                        ? ChannelLayout.routeName(
                        ChannelLayout.customModeFor(prefs, selected.get(0).host))
                        : "立体声";
                status.setText("已选择 1 台 · " + singleRole);
            } else if (layout == ChannelLayout.CUSTOM) {
                status.setText(count + " 台 · 自定义声道分配");
            } else if (count == 2 && !stereoLayout) {
                status.setText("2 台 · 独立投送 · 每台立体声");
            } else if (stereoLayout) {
                status.setText(count + " 台 · 左右分离已保留");
            } else {
                if (layout == ChannelLayout.PANORAMA && count == 4) {
                    status.setText("4 台 · 全景声");
                } else if (count == 4) {
                    status.setText("4 台 · 全景声未启用");
                } else {
                    status.setText(count + " 台 · 独立投送 · 每台立体声");
                }
            }
            return;
        }

        leftHost = pair[0].host;
        rightHost = pair[1].host;
        leftMini = pair[0].isHomePodMini();
        rightMini = pair[1].isHomePodMini();
        leftName.setText(pair[0].name);
        rightName.setText(pair[1].name);
        applyModel(leftIcon, leftModel, leftMini);
        applyModel(rightIcon, rightModel, rightMini);
        swap.setEnabled(true);
        swap.setAlpha(1f);
        status.setText("当前分配：左声道 = " + pair[0].name + "；右声道 = " + pair[1].name);
        saveChannels();
    }

    private void applyModel(ImageView icon, TextView label, boolean mini) {
        icon.setImageResource(mini
                ? R.drawable.homepod_mini_glyph : R.drawable.homepod_glyph);
        icon.setImageTintList(ColorStateList.valueOf(
                icon.getContext().getResources().getColor(
                        R.color.text, icon.getContext().getTheme())));
        label.setText(mini ? "HomePod mini" : "HomePod");
    }

    private void identify(String channel, String name) {
        GlassToast.show(activity, channel + "：" + name, false);
        View target = "左声道".equals(channel)
                ? activity.findViewById(R.id.audio_left_column)
                : activity.findViewById(R.id.audio_right_column);
        target.animate().scaleX(1.06f).scaleY(1.06f).setDuration(110)
                .withEndAction(() -> target.animate().scaleX(1f).scaleY(1f)
                        .setDuration(130).start())
                .start();
    }

    private void swapChannels() {
        if (leftHost == null || rightHost == null
                || leftHost.isEmpty() || rightHost.isEmpty()) {
            GlassToast.show(activity, "请先在首页选择两台 HomePod", false);
            return;
        }
        String oldLeftHost = leftHost;
        leftHost = rightHost;
        rightHost = oldLeftHost;

        String oldLeftName = leftName.getText().toString();
        leftName.setText(rightName.getText());
        rightName.setText(oldLeftName);

        boolean oldLeftMini = leftMini;
        leftMini = rightMini;
        rightMini = oldLeftMini;
        applyModel(leftIcon, leftModel, leftMini);
        applyModel(rightIcon, rightModel, rightMini);

        saveChannels();
        rebuildDeviceVolumes();
        swap.animate().rotationBy(180f).setDuration(260)
                .setInterpolator(new com.shengqiong.glow.glass.SpringInterpolator(0.5f, 2.4f))
                .start();
        status.setText("当前分配：左声道 = " + leftName.getText() + "；右声道 = " + rightName.getText());
        String note = CastCoordinator.get().isActive()
                ? "左右声道已交换。正在投送的会话需停止后重新开始，方可按新声道生效。"
                : "左右声道已交换。启用「左右声道分离」并开始投送后生效。";
        GlassToast.show(activity, note, true);
    }

    private void saveChannels() {
        if (leftHost == null || rightHost == null) {
            return;
        }
        prefs.edit()
                .putString("stereo_left_host", leftHost)
                .putString("stereo_right_host", rightHost)
                .putString("stereo_left_name", leftName.getText().toString())
                .putString("stereo_right_name", rightName.getText().toString())
                .putBoolean("stereo_left_mini", leftMini)
                .putBoolean("stereo_right_mini", rightMini)
                .apply();
        ChannelLayout.setCustomMode(prefs, leftHost, ChannelLayout.ROUTE_LEFT);
        ChannelLayout.setCustomMode(prefs, rightHost, ChannelLayout.ROUTE_RIGHT);
    }

    private String volumeRole(int layout, int count, int index, String host) {
        if (layout == ChannelLayout.CUSTOM) {
            return ChannelLayout.routeName(ChannelLayout.customModeFor(prefs, host));
        }
        if (stereoPairActive && count == 2) {
            if (host != null && host.equals(leftHost)) {
                return "左";
            }
            if (host != null && host.equals(rightHost)) {
                return "右";
            }
            return index == 0 ? "左" : "右";
        }
        if (layout == ChannelLayout.PANORAMA && count == 4) {
            switch (index) {
                case 0:
                    return "前左";
                case 1:
                    return "前右";
                case 2:
                    return "后左";
                default:
                    return "后右";
            }
        }
        return "立体声";
    }

    private int dp(float value) {
        return Math.round(value * activity.getResources().getDisplayMetrics().density);
    }
}
