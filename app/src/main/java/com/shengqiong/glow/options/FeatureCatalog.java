package com.shengqiong.glow.options;

import android.content.Context;

import com.shengqiong.glow.AppLanguage;
import com.shengqiong.glow.CastCoordinator;
import com.shengqiong.glow.CastingService;
import com.shengqiong.glow.SourceMode;
import com.shengqiong.glow.ThemeMode;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class FeatureCatalog {

    public static final int SCHEMA = 1;

    private static final List<FeatureOption> OPTIONS;

    static {
        List<FeatureOption> options = new ArrayList<>();
        options.add(FeatureOption.enumInt("source.mode", "last_source_mode",
                FeatureOption.CATEGORY_SOURCE, 0,
                new String[]{"internal", "mic", "shizuku", "root", "direct"},
                "播放源", "Audio source",
                "选择系统内录、麦克风、Shizuku、Root 或第三方直通。",
                "Choose internal capture, microphone, Shizuku, Root, or third-party direct input.",
                true, true));
        options.add(FeatureOption.bool("source.dlna", "dlna_mode_enabled",
                FeatureOption.CATEGORY_SOURCE, false,
                "DLNA 投送", "DLNA casting",
                "开启标准 DLNA 接收端，让音乐 App 直接投送。",
                "Enable the standard DLNA receiver for direct casting from music apps.",
                true, true));
        options.add(FeatureOption.bool("audio.glow", "glow_enabled",
                FeatureOption.CATEGORY_AUDIO, true,
                "声音光晕", "Sound Glow",
                "把封面色彩与音频能量映射到 HomePod 屏幕光晕。",
                "Map artwork colors and audio energy to the HomePod display glow.",
                true, false));
        options.add(FeatureOption.bool("audio.alac", "alac_compression_enabled",
                FeatureOption.CATEGORY_AUDIO, true,
                "ALAC 压缩", "ALAC compression",
                "使用 ALAC 压缩音频，关闭后发送未压缩 ALAC。",
                "Use ALAC compression; disable to send uncompressed ALAC.",
                true, false));
        options.add(FeatureOption.stringEnum("audio.channel_layout", "channel_layout",
                FeatureOption.CATEGORY_AUDIO, "multi",
                new String[]{"multi", "stereo", "panorama", "custom"},
                "声道布局", "Channel layout",
                "多台独立、双台左右分离、四台全景声或自定义声道。",
                "Independent multi-room, two-device stereo, four-device panorama, or custom channels.",
                true, true));
        options.add(FeatureOption.integer("audio.channel_delay_ms", "channel_delay_ms",
                FeatureOption.CATEGORY_AUDIO, 0, -1000, 1000,
                "左右声道时延", "Left/right delay",
                "为左右声道增加或减少时延，单位毫秒。",
                "Adjust left/right channel delay in milliseconds.",
                true, false));
        options.add(FeatureOption.integer("audio.extra_delay_ms", "playback_delay_ms",
                FeatureOption.CATEGORY_AUDIO, 0, 0, 10000,
                "额外缓冲", "Extra buffer",
                "在延迟模式之外叠加的播放缓冲，单位毫秒。",
                "Additional playback buffer on top of the latency mode, in milliseconds.",
                true, false));
        options.add(FeatureOption.enumInt("audio.latency_mode", "native_mode",
                FeatureOption.CATEGORY_AUDIO, 0,
                new String[]{"native", "performance", "weak", "ultra"},
                "延迟模式", "Latency mode",
                "原生、性能、弱网或极致；四者互斥。",
                "Native, performance, weak-network, or ultra; mutually exclusive.",
                true, true));
        options.add(FeatureOption.bool("audio.auto_sync", "auto_sync_compensation",
                FeatureOption.CATEGORY_AUDIO, true,
                "自动同步补偿", "Auto sync compensation",
                "按每台设备 RTT 与抖动生成平滑时间偏移。",
                "Generate smooth timing offsets from each device RTT and jitter.",
                true, false));
        options.add(FeatureOption.enumInt("audio.volume_link", "volume_link_mode",
                FeatureOption.CATEGORY_AUDIO, CastCoordinator.DEFAULT_VOLUME_LINK,
                new String[]{"sync", "offset", "ratio", "native", "independent"},
                "主从音量", "Master/device volume",
                "原生、同步、固定差值、按比例或完全独立。",
                "Native, synchronized, fixed offset, proportional, or fully independent.",
                true, false));
        options.add(FeatureOption.bool("audio.volume_memory", "volume_memory_enabled",
                FeatureOption.CATEGORY_AUDIO, false,
                "音量记忆", "Volume memory",
                "记住总音量、每台设备音量与左右声道音量。",
                "Remember group volume, per-device volume, and channel volume.",
                true, false));
        options.add(FeatureOption.bool("audio.volume_key_control",
                "volume_key_control_enabled", FeatureOption.CATEGORY_AUDIO, true,
                "音量键控制", "Volume key control",
                "投送时用手机音量键调整目标设备音量。",
                "Use phone volume keys to control target volume while casting.",
                true, false));
        options.add(FeatureOption.bool("audio.redundant_packets", "redundant_packets",
                FeatureOption.CATEGORY_AUDIO, false,
                "冗余发包", "Redundant packets",
                "单设备投送时增加冗余音频包，提升弱网稳定性。",
                "Send redundant audio packets for single-device casting on weak networks.",
                true, false));
        options.add(FeatureOption.bool("casting.independent", "independent_cast_enabled",
                FeatureOption.CATEGORY_CAST, false,
                "独立投送", "Independent casting",
                "两台或以上设备时，每台保持完整立体声，不自动组成立体声对。",
                "Keep every device on full stereo instead of forming a stereo pair.",
                true, true));
        options.add(FeatureOption.bool("casting.stereo_keep", "stereo_auto_keep",
                FeatureOption.CATEGORY_CAST, false,
                "记住立体声对", "Remember stereo pair",
                "再次选择同一对设备时自动恢复左右声道分离。",
                "Restore left/right separation when the same pair is selected again.",
                true, true));
        options.add(FeatureOption.integer("volume.master", "volume_memory_master",
                FeatureOption.CATEGORY_AUDIO, 70, 0, 100,
                "总音量", "Group volume",
                "跟随最高那台设备的音量，其余按同一比例缩放。",
                "Follows the loudest device; the others scale by the same ratio.",
                true, false));
        options.add(FeatureOption.bool("notification.volume", "notification_volume_enabled",
                FeatureOption.CATEGORY_NOTIFICATION, true,
                "通知栏音量", "Notification volume",
                "在投送通知中显示音量控制。",
                "Show volume controls in the casting notification.",
                true, false));
        options.add(FeatureOption.bool("notification.volume_all",
                "notification_volume_all_enabled", FeatureOption.CATEGORY_NOTIFICATION, false,
                "通知栏逐台音量", "Per-device notification volume",
                "展开通知后分别调节每台设备音量。",
                "Expand the notification to adjust each device volume separately.",
                true, false));
        options.add(FeatureOption.bool("system.media_output", "system_media_output",
                FeatureOption.CATEGORY_SYSTEM, false,
                "系统媒体输出", "System media output",
                "实验性系统路由，把 HomePod 暴露给 Android 媒体输出选择器。",
                "Experimental system route exposing HomePod to the Android media output picker.",
                true, true));
        options.add(FeatureOption.enumInt("app.language", "app_language",
                FeatureOption.CATEGORY_APP, 0,
                new String[]{"system", "zh", "en"},
                "应用语言", "App language",
                "跟随系统、简体中文或 English。",
                "Follow system, Simplified Chinese, or English.",
                true, true));
        options.add(FeatureOption.enumInt("app.theme", "theme_mode",
                FeatureOption.CATEGORY_APP, 0,
                new String[]{"system", "light", "dark"},
                "外观", "Appearance",
                "跟随系统、浅色或深色。",
                "Follow system, light, or dark.",
                true, true));
        options.add(FeatureOption.bool("app.runtime_logs", "runtime_log_enabled",
                FeatureOption.CATEGORY_APP, false,
                "运行日志", "Runtime logs",
                "记录本机运行与协议日志，默认关闭。",
                "Record local runtime and protocol logs; off by default.",
                true, false));
        options.add(FeatureOption.bool("background.keep_alive", "background_keep_alive",
                FeatureOption.CATEGORY_BACKGROUND, false,
                "后台保活", "Background keep-alive",
                "用前台服务维持长时间投送。",
                "Use a foreground service for long casting sessions.",
                true, true));
        options.add(FeatureOption.bool("background.hide_recents", "hide_background_process",
                FeatureOption.CATEGORY_BACKGROUND, false,
                "隐藏后台进程", "Hide from Recents",
                "从最近任务列表隐藏响投，后台投送继续。",
                "Hide XiangTou from Recents while background casting continues.",
                true, false));
        options.add(FeatureOption.bool("accessibility.auto_cast", "auto_cast_accessibility",
                FeatureOption.CATEGORY_SYSTEM, false,
                "自动选择投屏范围", "Auto-select cast range",
                "内部音频投送时自动选择整个屏幕并确认系统弹窗。",
                "Automatically select the entire screen and confirm the system dialog for internal audio.",
                true, false));
        OPTIONS = Collections.unmodifiableList(options);
    }

    private FeatureCatalog() {
    }

    public static List<FeatureOption> all() {
        return OPTIONS;
    }

    public static FeatureOption find(String id) {
        for (FeatureOption option : OPTIONS) {
            if (option.id().equals(id)) {
                return option;
            }
        }
        return null;
    }

    public static FeatureOption byKey(String key) {
        for (FeatureOption option : OPTIONS) {
            if (option.prefKey().equals(key)) {
                return option;
            }
        }
        return null;
    }

    public static Object value(Context context, String id) {
        FeatureOption option = find(id);
        return option == null ? null : option.publicValue(context);
    }

    public static JSONObject toJson(Context context, boolean includeValues) {
        JSONObject root = new JSONObject();
        JSONArray array = new JSONArray();
        for (FeatureOption option : OPTIONS) {
            array.put(option.toJson(context, includeValues));
        }
        try {
            root.put("schema", SCHEMA);
            root.put("options", array);
        } catch (Exception ignored) {
        }
        return root;
    }

    public static JSONObject values(Context context) {
        JSONObject root = new JSONObject();
        for (FeatureOption option : OPTIONS) {
            try {
                root.put(option.id(), option.publicValue(context));
            } catch (Exception ignored) {
            }
        }
        return root;
    }

    public static boolean apply(Context context, String id, Object value) {
        FeatureOption option = find(id);
        if (option == null || !option.write(context, value)) {
            return false;
        }
        Object stored = option.read(context);
        int number = stored instanceof Number ? ((Number) stored).intValue() : 0;
        boolean flag = stored instanceof Boolean && (Boolean) stored;
        CastCoordinator coordinator = CastCoordinator.get();
        if ("source.mode".equals(id)) {
            SourceMode.save(context, number);
        } else if ("audio.glow".equals(id)) {
            coordinator.setGlowEnabled(flag);
        } else if ("audio.alac".equals(id)) {
            coordinator.setAlacCompressionEnabled(flag);
        } else if ("audio.auto_sync".equals(id)) {
            coordinator.setAutoSyncCompensationEnabled(flag);
        } else if ("audio.redundant_packets".equals(id)) {
            coordinator.setRedundantPacketsEnabled(flag);
        } else if ("audio.volume_link".equals(id)) {
            coordinator.setVolumeLinkMode(number);
        } else if ("audio.volume_key_control".equals(id)) {
            CastingService.refreshVolumeKeyControl();
        } else if ("volume.master".equals(id)) {
            coordinator.setVolume(number);
        } else if ("audio.extra_delay_ms".equals(id)) {
            coordinator.setPlaybackDelayMs(number);
        } else if ("audio.channel_delay_ms".equals(id)) {
            coordinator.setChannelDelayMs(number);
        } else if ("audio.latency_mode".equals(id)) {
            coordinator.setCastMode(number);
        } else if ("app.language".equals(id)) {
            AppLanguage.set(context, number);
        } else if ("app.theme".equals(id)) {
            ThemeMode.set(context, number);
        } else if (id.startsWith("notification.")) {
            CastingService.refreshVolumeNotification();
        }
        return true;
    }
}
