package com.shengqiong.glow;

import android.app.Activity;
import android.app.ActivityManager;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.content.SharedPreferences;
import android.os.PowerManager;
import android.provider.Settings;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import com.shengqiong.glow.airplay.ProtocolLog;
import com.shengqiong.glow.glass.GlassDialog;
import com.shengqiong.glow.glass.GlassSwitch;
import com.shengqiong.glow.glass.GlassToast;
import com.shengqiong.glow.glass.JellyPress;

public final class SettingsPage {

    public static final String PREF_HIDE_BACKGROUND = "hide_background_process";
    public static final String PREF_KEEP_ALIVE = "background_keep_alive";

    public interface Host {
        void showManualDialog();

        void rescanDevices();

        void showHelp();

        void showLogDialog();

        void exportLogs();

        String versionName();

        void checkForUpdates();
    }

    private final Activity activity;
    private final ViewGroup backdrop;
    private final Host host;
    private final SharedPreferences prefs;
    private final TextView appearanceValue;
    private final TextView languageValue;
    private final TextView updateValue;
    private final GlassSwitch logSwitch;
    private final GlassSwitch hideBackgroundSwitch;
    private final GlassSwitch keepAliveSwitch;
    private final TextView batteryValue;
    private boolean syncingLog;
    private boolean syncingHideBackground;
    private boolean syncingKeepAlive;

    public SettingsPage(Activity activity, View root, ViewGroup backdrop, Host host) {
        this.activity = activity;
        this.backdrop = backdrop;
        this.host = host;

        prefs = activity.getSharedPreferences("shengqiong", Activity.MODE_PRIVATE);
        appearanceValue = root.findViewById(R.id.settings_appearance_value);
        languageValue = root.findViewById(R.id.settings_language_value);
        updateValue = root.findViewById(R.id.settings_update_value);
        TextView version = root.findViewById(R.id.settings_version);
        version.setText("Android AirPlay 2 发送端 · " + host.versionName());
        refreshUpdateStatus();

        logSwitch = root.findViewById(R.id.settings_log_switch);
        boolean logEnabled = ComplianceConfig.hasPrivacyConsent(activity)
                && prefs.getBoolean("runtime_log_enabled", false);
        Diag.setEnabled(logEnabled);
        ProtocolLog.setEnabled(logEnabled);
        syncingLog = true;
        logSwitch.setChecked(logEnabled);
        syncingLog = false;
        logSwitch.setOnCheckedChangeListener((button, checked) -> {
            if (syncingLog || !ComplianceConfig.hasPrivacyConsent(activity)) {
                return;
            }
            prefs.edit().putBoolean("runtime_log_enabled", checked).apply();
            Diag.setEnabled(checked);
            ProtocolLog.setEnabled(checked);
            if (checked) {
                Diag.log("ui", "运行日志已开启");
                GlassToast.show(activity, "运行日志已开启", false);
            } else {
                GlassToast.show(activity, "运行日志已关闭", false);
            }
        });

        hideBackgroundSwitch = root.findViewById(R.id.settings_hide_background_switch);
        boolean hideBackground = prefs.getBoolean(PREF_HIDE_BACKGROUND, false);
        syncingHideBackground = true;
        hideBackgroundSwitch.setChecked(hideBackground);
        syncingHideBackground = false;
        hideBackgroundSwitch.setOnCheckedChangeListener((button, checked) -> {
            if (syncingHideBackground) {
                return;
            }
            prefs.edit().putBoolean(PREF_HIDE_BACKGROUND, checked).apply();
            applyHideBackground(activity, checked);
            Diag.log("ui", "隐藏后台进程: " + (checked ? "开" : "关"));
            GlassToast.show(activity, checked
                    ? "已从最近任务列表隐藏响投，后台投送不受影响"
                    : "已恢复显示在最近任务列表", false);
        });
        root.findViewById(R.id.settings_hide_background).setOnClickListener(
                v -> hideBackgroundSwitch.toggle());

        keepAliveSwitch = root.findViewById(R.id.settings_keep_alive_switch);
        batteryValue = root.findViewById(R.id.settings_battery_value);
        boolean keepAlive = prefs.getBoolean(PREF_KEEP_ALIVE, false);
        syncingKeepAlive = true;
        keepAliveSwitch.setChecked(keepAlive);
        syncingKeepAlive = false;
        keepAliveSwitch.setOnCheckedChangeListener((button, checked) -> {
            if (syncingKeepAlive) {
                return;
            }
            prefs.edit().putBoolean(PREF_KEEP_ALIVE, checked).apply();
            applyKeepAlive(activity, checked);
            Diag.log("ui", "后台保活: " + (checked ? "开" : "关"));
            GlassToast.show(activity, checked
                    ? "后台保活已开启；建议同时加入电池白名单"
                    : "后台保活已关闭", false);
        });
        root.findViewById(R.id.settings_keep_alive).setOnClickListener(
                v -> keepAliveSwitch.toggle());
        root.findViewById(R.id.settings_battery_whitelist).setOnClickListener(
                v -> showBatteryWhitelistGuide());

        root.findViewById(R.id.settings_add_ip).setOnClickListener(v -> host.showManualDialog());
        root.findViewById(R.id.settings_rescan).setOnClickListener(v -> {
            host.rescanDevices();
            GlassToast.show(activity, "正在重新扫描设备…", false);
        });
        root.findViewById(R.id.settings_appearance).setOnClickListener(v -> showAppearance());
        root.findViewById(R.id.settings_language).setOnClickListener(v -> showLanguage());
        root.findViewById(R.id.settings_log).setOnClickListener(v -> host.showLogDialog());
        root.findViewById(R.id.settings_export_logs).setOnClickListener(v -> host.exportLogs());
        root.findViewById(R.id.settings_help).setOnClickListener(v -> host.showHelp());
        root.findViewById(R.id.settings_check_update).setOnClickListener(
                v -> host.checkForUpdates());
        root.findViewById(R.id.settings_about).setOnClickListener(v -> showAbout());
        root.findViewById(R.id.settings_notices).setOnClickListener(v ->
                activity.startActivity(new Intent(activity, NoticesActivity.class)));
        root.findViewById(R.id.settings_privacy).setOnClickListener(v ->
                activity.startActivity(LegalTextActivity.intent(activity,
                        "隐私政策", ComplianceConfig.PRIVACY_ASSET)));
        root.findViewById(R.id.settings_data).setOnClickListener(v ->
                activity.startActivity(LegalTextActivity.intent(activity,
                        "个人信息清单", ComplianceConfig.DATA_ASSET)));
        root.findViewById(R.id.settings_terms).setOnClickListener(v ->
                activity.startActivity(LegalTextActivity.intent(activity,
                        "用户协议", ComplianceConfig.TERMS_ASSET)));

        for (int id : new int[]{R.id.settings_add_ip, R.id.settings_rescan,
                R.id.settings_appearance, R.id.settings_language, R.id.settings_keep_alive,
                R.id.settings_battery_whitelist, R.id.settings_hide_background,
                R.id.settings_log, R.id.settings_export_logs, R.id.settings_help,
                R.id.settings_check_update, R.id.settings_about,
                R.id.settings_notices, R.id.settings_privacy, R.id.settings_data,
                R.id.settings_terms}) {
            JellyPress.attach(root.findViewById(id));
        }

    }

    public void refresh() {
        appearanceValue.setText(ThemeMode.label(activity));
        languageValue.setText(AppLanguage.label(activity));
        refreshUpdateStatus();
        boolean logEnabled = ComplianceConfig.hasPrivacyConsent(activity)
                && prefs.getBoolean("runtime_log_enabled", false);
        Diag.setEnabled(logEnabled);
        ProtocolLog.setEnabled(logEnabled);
        if (logSwitch.isChecked() != logEnabled) {
            syncingLog = true;
            logSwitch.setChecked(logEnabled);
            syncingLog = false;
        }
        boolean hideBackground = prefs.getBoolean(PREF_HIDE_BACKGROUND, false);
        if (hideBackgroundSwitch.isChecked() != hideBackground) {
            syncingHideBackground = true;
            hideBackgroundSwitch.setChecked(hideBackground);
            syncingHideBackground = false;
        }
        applyHideBackground(activity, hideBackground);
        boolean keepAlive = prefs.getBoolean(PREF_KEEP_ALIVE, false);
        if (keepAliveSwitch.isChecked() != keepAlive) {
            syncingKeepAlive = true;
            keepAliveSwitch.setChecked(keepAlive);
            syncingKeepAlive = false;
        }
        applyKeepAlive(activity, keepAlive);
        batteryValue.setText(isBatteryWhitelisted(activity) ? "已加入" : "未加入");
    }

    public void refreshUpdateStatus() {
        if (updateValue != null) {
            updateValue.setText(UpdateChecker.statusLabel(activity));
        }
    }

    public static void applyKeepAlive(Context context, boolean enabled) {
        if (enabled) {
            KeepAliveService.start(context);
        } else {
            KeepAliveService.stop(context);
        }
    }

    private boolean isBatteryWhitelisted(Activity activity) {
        if (activity == null) {
            return false;
        }
        try {
            PowerManager pm = (PowerManager) activity.getSystemService(Context.POWER_SERVICE);
            return pm != null && pm.isIgnoringBatteryOptimizations(activity.getPackageName());
        } catch (Throwable ignored) {
            return false;
        }
    }

    private void showBatteryWhitelistGuide() {
        boolean whitelisted = isBatteryWhitelisted(activity);
        new GlassDialog.Builder(activity, backdrop)
                .title("电池白名单")
                .message("把响投加入电池优化白名单后，锁屏或切到后台时，系统更不容易限制投送连接。\n\n"
                        + "当前状态：" + (whitelisted ? "已加入" : "未加入") + "\n\n"
                        + "不同品牌路径略有差异：\n"
                        + "· 设置 → 电池 → 电池优化 → 响投 → 不限制\n"
                        + "· 或 设置 → 应用 → 响投 → 电池 → 允许后台活动\n\n"
                        + "点「去设置」会打开系统的电池优化页面；"
                        + "如果系统没有直接弹窗，请在列表里找到响投并设为不限制。")
                .positive("去设置", this::openBatteryWhitelistSettings)
                .negative("取消", null)
                .show();
    }

    private void openBatteryWhitelistSettings() {
        try {
            Intent request = new Intent(
                    Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    Uri.parse("package:" + activity.getPackageName()));
            activity.startActivity(request);
            return;
        } catch (Throwable ignored) {
        }
        try {
            activity.startActivity(new Intent(
                    Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
            return;
        } catch (Throwable ignored) {
        }
        try {
            activity.startActivity(new Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:" + activity.getPackageName())));
        } catch (Throwable e) {
            GlassToast.show(activity, "无法打开系统电池设置，请手动前往设置", true);
        }
    }

    public static void applyHideBackground(Activity activity, boolean hide) {
        if (activity == null) {
            return;
        }
        try {
            ActivityManager am = (ActivityManager) activity.getSystemService(
                    Activity.ACTIVITY_SERVICE);
            if (am == null) {
                return;
            }
            int taskId = activity.getTaskId();
            for (ActivityManager.AppTask task : am.getAppTasks()) {
                ActivityManager.RecentTaskInfo info = task.getTaskInfo();
                if (info != null && info.id == taskId) {
                    task.setExcludeFromRecents(hide);
                }
            }
        } catch (Throwable e) {
            Diag.log("ui", "隐藏最近任务失败: " + e);
        }
    }

    private void showAppearance() {
        int current = ThemeMode.get(activity);
        new GlassDialog.Builder(activity, backdrop)
                .title("外观")
                .items(new String[]{"跟随系统", "浅色", "深色"}, which -> {
                    if (which != current) {
                        ThemeMode.set(activity, which);
                        activity.getSharedPreferences("shengqiong", Activity.MODE_PRIVATE)
                                .edit().putInt("restore_tab", 3).apply();

                        activity.getWindow().getDecorView().postDelayed(
                                activity::recreate, 230);
                    }
                })
                .negative("取消", null)
                .show();
    }

    private void showLanguage() {
        int current = AppLanguage.get(activity);
        new GlassDialog.Builder(activity, backdrop)
                .title("语言")
                .message("选择应用语言。当前界面文案以简体中文为主，"
                        + "其他语言的界面文案会随翻译资源逐步补齐。")
                .items(new String[]{"跟随系统", "简体中文", "English"}, which -> {
                    if (which != current) {
                        AppLanguage.set(activity, which);
                        CastWidgetProvider.refresh(activity);
                        activity.getSharedPreferences("shengqiong", Activity.MODE_PRIVATE)
                                .edit().putInt("restore_tab", 3).apply();
                        GlassToast.show(activity,
                                "已切换为 " + AppLanguage.label(activity), false);
                        activity.getWindow().getDecorView().postDelayed(
                                activity::recreate, 230);
                    }
                })
                .negative("取消", null)
                .show();
    }

    private void openAuthorPage() {
        try {
            activity.startActivity(new Intent(Intent.ACTION_VIEW,
                    Uri.parse("https://www.coolapk.com/u/16263625")));
        } catch (Exception e) {
            GlassToast.show(activity, "无法打开酷安主页", true);
        }
    }

    private void showAbout() {
        new GlassDialog.Builder(activity, backdrop)
                .title("关于响投")
                .message("版本 " + host.versionName() + "\n\n"
                        + "响投是一款 Android 平台的 AirPlay 2 音频发送端，可将手机中的音频通过本地局域网投送至同一 Wi-Fi 下的 HomePod、HomePod mini 等兼容设备。应用采用液态玻璃视觉风格。\n\n"
                        + "主要功能\n"
                        + "· 自动发现局域网内的 HomePod，也可手动输入 IP 添加。\n"
                        + "· 支持多台 HomePod 同时独立投送；选择两台时可启用左右声道分离。\n"
                        + "· 支持内部音频、麦克风、Shizuku（ADB）和 Root 系统采集。\n"
                        + "· 内部音频可开启无障碍自动选择「整个屏幕」并确认系统投屏，从控制中心启动时不显示应用界面。\n"
                        + "· 播放页提供声音光晕、专辑封面和播放控制。\n"
                        + "· 音频仅在家中局域网内传输，不上传服务器，也不需要注册账号。\n\n"
                        + "本应用的源代码以 Apache License 2.0 发布，可在项目仓库查看、修改和分发。\n\n"
                        + "当前版本免费使用，无订阅、内购或付费解锁。\n\n"
                        + "响投是非 Apple 官方应用，HomePod、AirPlay 等名称和商标归 Apple Inc. 所有。\n\n"
                        + "液态玻璃视觉参考 QmDeve/AndroidLiquidGlassView（MIT）。")
                .negative("关注作者酷安", this::openAuthorPage)
                .positive("知道了", null)
                .show();
    }
}
