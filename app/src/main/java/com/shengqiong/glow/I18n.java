package com.shengqiong.glow;

import android.content.Context;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.EditText;
import android.widget.TextView;

import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class I18n {

    private static final Map<String, String> EN = new HashMap<>();
    private static final Map<String, Pattern> PATTERNS = new HashMap<>();
    private static final Pattern HAN = Pattern.compile("[\\u4e00-\\u9fff]");
    private static final Map<View, Boolean> ATTACHED = new WeakHashMap<>();

    private I18n() {
    }

    static {
        add("设置", "Settings");
        add("设备", "Devices");
        add("外观", "Appearance");
        add("选择语言", "Choose language");
        add("首次使用请选择应用语言，之后可在「设置」→「语言」中修改。\n\nChoose your language. You can change it later in Settings.",
                "Choose your language. You can change it later in Settings.");
        add("语言", "Language");
        add("后台", "Background");
        add("播放", "Play");
        add("音频", "Audio");
        add("声音", "Sound");
        add("投送", "Cast");
        add("开始投送", "Start casting");
        add("上次投送", "Last cast");
        add("打开响投开始投送", "Open XiangTou to start casting");
        add("选择 HomePod 后即可投送", "Select a HomePod to start casting");
        add("点击开始，继续投送上次设备", "Tap Start to cast to your last devices");
        add("打开响投", "Open XiangTou");
        add("停止投送", "Stop casting");
        add("连接", "Connect");
        add("取消", "Cancel");
        add("确定", "OK");
        add("关闭", "Close");
        add("知道了", "Got it");
        add("我知道了", "Got it");
        add("下一步", "Next");
        add("允许", "Allow");
        add("重试", "Retry");
        add("下载更新", "Download update");
        add("去设置", "Open settings");
        add("去授权", "Authorize");
        add("暂不", "Not now");
        add("稍后", "Later");
        add("复制", "Copy");
        add("清除", "Clear");
        add("收起", "Collapse");
        add("重新扫描", "Rescan");
        add("继续", "Continue");
        add("开始", "Start");
        add("停止", "Stop");
        add("开", "On");
        add("关", "Off");
        add("已开启", "On");
        add("已关闭", "Off");
        add("未加入", "Not added");
        add("已加入", "Added");
        add("未获取", "Not granted");
        add("已获取", "Granted");
        add("获取权限", "Grant permission");
        add("获取 Root 权限", "Grant Root permission");
        add("重新检测", "Check again");
        add("检测中…", "Checking…");
        add("准备就绪", "Ready");
        add("正在连接", "Connecting");
        add("正在投送", "Casting");
        add("未投送", "Not casting");
        add("已暂停", "Paused");
        add("已停止", "Stopped");
        add("播放中", "Playing");
        add("投送后显示", "Shown while casting");
        add("连接中", "Connecting");
        add("等待连接…", "Waiting for connection…");
        add("正在查找设备…", "Searching for devices…");
        add("正在查找 HomePod…", "Searching for HomePod…");
        add("重新扫描中…", "Rescanning…");
        add("未选择设备", "No device selected");
        add("未选择 HomePod", "No HomePod selected");

        add("跟随系统", "Follow system");
        add("浅色", "Light");
        add("深色", "Dark");
        add("简体中文", "Simplified Chinese");
        add("手动添加 HomePod", "Add HomePod manually");
        add("重新扫描同一 Wi-Fi", "Rescan same Wi-Fi");
        add("后台保活", "Background keep-alive");
        add("电池白名单", "Battery whitelist");
        add("隐藏后台进程", "Hide from Recents");
        add("运行日志", "Runtime logs");
        add("导出诊断日志", "Export diagnostic logs");
        add("使用说明", "Help");
        add("检查更新", "Check for updates");
        add("当前版本 · 点按检查", "Current version · Tap to check");
        add("关于响投", "About XiangTou");
        add("声明与许可", "Notices and licenses");
        add("隐私政策", "Privacy Policy");
        add("个人信息清单", "Personal Data List");
        add("用户协议", "Terms of Service");
        add("更多", "More");
        add("扬声器", "Speaker");
        add("播放源", "Audio source");
        add("内部音频", "Internal audio");
        add("麦克风", "Microphone");
        add("系统媒体输出 · 实验性", "System media output · Experimental");
        add("实验性功能", "Experimental features");
        add("实验功能", "Experimental feature");
        add("权限", "Permissions");
        add("Root 权限", "Root permission");
        add("DLNA 投送", "DLNA casting");
        add("直通", "Direct");
        add("第三方直通", "Third-party direct");
        add("正在连接（第三方直通）", "Connecting (third-party direct)");
        add("等待第三方直通", "Waiting for third-party direct input");
        add("第三方直通已选择：开始投送后，音乐 App 连接 http://127.0.0.1:47830 /v1/stream",
                "Third-party direct selected: after casting starts, connect the music app to http://127.0.0.1:47830/v1/stream");
        add("诊断日志", "Diagnostic logs");
        add("日志", "Logs");
        add("收起", "Collapse");
        add("添加 HomePod", "Add HomePod");
        add("添加到控制中心", "Add to Control Center");
        add("添加响投投送到控制中心", "Add XiangTou Cast to Control Center");
        add("启用无障碍功能", "Enable accessibility");
        add("断开 DLNA 连接", "Disconnect DLNA");
        add("ZIP · 设备信息与最近协议记录", "ZIP · Device info and recent protocol logs");
        add("返回音频页", "Back to audio");
        add("返回设置", "Back to settings");
        add("查看《隐私政策》", "View Privacy Policy");
        add("查看《个人信息清单》", "View Personal Data List");
        add("查看《用户协议》", "View Terms of Service");
        add("同意并继续", "Agree and continue");
        add("不同意并退出", "Disagree and exit");
        add("文本读取失败。", "Unable to read text.");
        add("声明文本读取失败。", "Unable to read the notices.");
        add("声音光晕", "Sound Glow");
        add("声音光晕 · 等待歌曲信息", "Sound Glow · Waiting for track info");
        add("在通知中心控制音量", "Notification Center volume");
        add("在通知中心分别调节每台设备音量", "Per-device volume");
        add("投送时使用音量键调节音量", "Volume keys while casting");
        add("音量", "Volume");
        add("显示音量浮窗", "Show volume overlay");
        add("ALAC 极致压缩", "ALAC compression");
        add("左右声道分离", "Left/right channel split");
        add("保持立体声对投送", "Keep stereo pair casting");
        add("已保持立体声对投送：两台作为同一组立体声对同步播放",
                "Stereo pair casting kept: both play in sync as one stereo pair");
        add("已关闭立体声对投送：两台各自独立会话",
                "Stereo pair casting off: both play as independent sessions");
        add("全景声 · 前左 / 前右 / 后左 / 后右（4 台）", "Spatial · Front L / Front R / Rear L / Rear R (4)");
        add("音量控制", "Volume control");
        add("全部", "All");
        add("同步", "Sync");
        add("固定差值", "Fixed offset");
        add("按比例", "Proportional");
        add("播放延迟", "Playback delay");
        add("额外缓冲", "Extra buffer");
        add("自动同步补偿（多设备）", "Auto sync (multi-device)");
        add("自适应冗余（抗丢包）", "Adaptive redundancy");
        add("当前时延（估算）", "Current latency");
        add("同步状态", "Sync status");
        add("左右声道时延", "Channel delay");
        add("交换左右声道", "Swap channels");
        add("投送模式：原生、弱网、性能、极致，四选一", "Cast mode: Native / Weak / Performance / Ultra");
        add("额外播放延迟，每档 0.5 秒", "Extra delay, 0.5 s/step");
        add("左右声道时延", "Channel delay");
        add("画面", "Display");
        add("播放控制说明", "Playback control help");
        add("专辑封面屏幕", "Album artwork screen");
        add("音量减", "Volume down");
        add("音量加", "Volume up");
        add("播放进度，可拖动跳转", "Playback progress, drag to seek");
        add("上一首（控制当前播放器）", "Previous (control current player)");
        add("播放或暂停当前播放器", "Play or pause current player");
        add("下一首（控制当前播放器）", "Next (control current player)");
        add("等待封面", "Waiting for artwork");

        add("原生", "Native");
        add("弱网", "Weak");
        add("性能", "Performance");
        add("极致", "Ultra");
        add("原生模式", "Native mode");
        add("弱网模式", "Weak network mode");
        add("性能模式", "Performance mode");
        add("极致模式", "Ultra mode");
        add("立体声", "Stereo");
        add("全景声", "Spatial");
        add("自定义声道", "Custom channels");
        add("独立投送", "Independent casting");
        add("左", "Left");
        add("右", "Right");
        add("左声道", "Left channel");
        add("右声道", "Right channel");
        add("前左", "Front left");
        add("前右", "Front right");
        add("后左", "Rear left");
        add("后右", "Rear right");

        add("响投", "XiangTou");
        add("响投投送", "XiangTou Cast");
        add("响投投送中", "Casting with XiangTou");
        add("响投正在投送", "XiangTou is casting");
        add("响投后台保活", "XiangTou background keep-alive");
        add("响投日志", "XiangTou logs");
        add("响投诊断日志", "XiangTou diagnostic logs");
        add("响投自动投屏", "XiangTou Auto Cast");
        add("响投 · DLNA", "XiangTou · DLNA");
        add("响投 (HomePod)", "XiangTou (HomePod)");
        add("响投读取当前播放封面", "XiangTou Read Current Artwork");
        add("AirPlay 音频输出", "AirPlay audio output");
        add("AirPlay 设备", "AirPlay device");
        add("AirPlay 接收器", "AirPlay receiver");
        add("HomePod 立体声对", "HomePod pair");
        add("长按拆散", "Long-press to split");
        add("未找到设备", "No devices found");
        add("配对失败", "Pairing failed");
        add("需要密码", "Password required");
        add("密码", "Password");
        add("输入验证码", "Enter verification code");
        add("显示密码", "Show password");
        add("请输入验证码", "Enter the verification code");
        add("请输入密码", "Enter password");
        add("请输入 AirPlay 密码", "Enter AirPlay password");
        add("请输入 4 位验证码", "Enter the 4-digit code");
        add("AirPlay 密码错误", "Incorrect AirPlay password");
        add("需要 AirPlay 密码", "AirPlay password required");
        add("已断开 DLNA 连接", "DLNA disconnected");
        add("DLNA 播放失败", "DLNA playback failed");
        add("DLNA 运行中", "DLNA running");
        add("DLNA 未启动", "DLNA not started");
        add("DLNA 接收中", "DLNA receiving");
        add("DLNA 接收 · ", "DLNA receive · ");
        add("来自音乐 App 的投送", "Cast from music app");
        add("正在接收音乐 App 的投送 · 如需停止请点下方「断开 DLNA 连接」",
                "Receiving a cast from a music app · Tap “Disconnect DLNA” below to stop");
        add("在音乐 App 里选择「响投 (HomePod)」", "Choose “XiangTou (HomePod)” in your music app");
        add("DLNA 投送", "DLNA casting");
        add("DLNA 待机与投送状态", "DLNA standby and casting status");
        add("已收到投送 · 点此返回响投，把声音投送至 HomePod",
                "Cast received · Tap to return to XiangTou and cast audio to HomePod");
        add("响投 · DLNA", "XiangTou · DLNA");
        add("保持响投进程存活，不参与音频投送", "Keep XiangTou running; not used for audio casting");
        add("保持投送连接稳定", "Keep the casting connection stable");
        add("后台保活", "Background keep-alive");
        add("响投后台保活", "XiangTou background keep-alive");

        add("系统媒体输出已开启", "System media output enabled");
        add("系统媒体输出已关闭", "System media output disabled");
        add("已开启；开始投送后生效", "Enabled; takes effect after casting starts");
        add("已开启，投送后生效", "Enabled; takes effect after casting");
        add("系统媒体输出需要 Root 权限", "System media output requires Root");
        add("系统媒体输出需要 Android 11 及以上", "System media output requires Android 11+");
        add("正在请求 Root 权限，请在 root 管理器中允许",
                "Requesting Root permission; allow it in your root manager");
        add("Root 权限已获取", "Root permission granted");
        add("Root 权限已授予", "Root permission granted");
        add("Root 授权失败：", "Root authorization failed: ");
        add("正在请求 root 权限，请在 root 管理器中允许",
                "Requesting root permission; allow it in your root manager");
        add("正在检测 Root…", "Checking Root…");
        add("需要 Root 权限", "Root permission required");
        add("需要 Android 11 及以上", "Android 11 or later required");
        add("开启后生效", "Takes effect when enabled");
        add("Shizuku 已授权", "Shizuku authorized");
        add("Shizuku 权限已授予", "Shizuku permission granted");
        add("正在请求 Shizuku 权限，请允许「响投」", "Requesting Shizuku permission; allow XiangTou");
        add("请先在响投中授权 Shizuku", "Authorize Shizuku in XiangTou first");
        add("当前系统不支持内录授权", "This system does not support internal audio authorization");
        add("未授予麦克风权限，已取消投送", "Microphone permission not granted; casting canceled");
        add("已取消录屏授权", "Screen recording permission canceled");
        add("无法打开录屏授权：", "Unable to open screen recording authorization: ");
        add("需要录音权限才能采集音频", "Recording permission is required to capture audio");
        add("已取消录屏授权，无法捕获内部音频",
                "Screen recording permission canceled; internal audio cannot be captured");
        add("无法打开无障碍设置，请到系统设置中手动开启",
                "Unable to open accessibility settings; enable it manually in system settings");
        add("请在无障碍设置中开启「响投自动投屏」",
                "Enable “XiangTou Auto Cast” in accessibility settings");
        add("尚未授权，请到系统无障碍设置中开启「响投自动投屏」",
                "Not authorized; enable “XiangTou Auto Cast” in system accessibility settings");
        add("已授权，启动内部音频时会自动选择「整个屏幕」",
                "Authorized; “Entire screen” will be selected automatically for internal audio");
        add("自动选择已关闭；系统无障碍服务仍开启，可到系统设置中关闭",
                "Auto-select is off; the system accessibility service is still enabled and can be turned off in system settings");
        add("授权后自动选择「整个屏幕」并确认系统投屏，无需停留在响投界面",
                "After authorizing, automatically select “Entire screen” and confirm system casting; no need to stay in XiangTou");
        add("请求 Shizuku 权限失败：", "Failed to request Shizuku permission: ");
        add("Shizuku 权限已被拒绝，请到 Shizuku 中允许「响投」后再试。",
                "Shizuku permission denied. Allow XiangTou in Shizuku and try again.");
        add("Shizuku 授权被拒绝。请在 Shizuku 中允许「响投」再选择该音源。",
                "Shizuku authorization denied. Allow XiangTou in Shizuku before selecting this source.");
        add("正在重新扫描设备…", "Rescanning devices…");
        add("正在查找设备…", "Searching for devices…");

        add("播放源", "Audio source");
        add("DLNA 投送", "DLNA casting");
        add("开启后可由音乐 App 直接把音频投到 HomePod",
                "Allows a music app to cast audio directly to HomePod");
        add("DLNA 功能已开启，请前往音乐 App 的投送功能选择「响投 (HomePod)」",
                "DLNA is on. Choose “XiangTou (HomePod)” from the cast menu in your music app");
        add("DLNA 正在启动，请稍候…", "DLNA is starting…");
        add("DLNA 尚未启动：先选择 HomePod 并点开始投送",
                "DLNA is not running: select a HomePod and tap Start casting");
        add("已连接 DLNA 投送", "DLNA casting connected");
        add("检测到音乐 App 正在通过 DLNA 投送音频。",
                "A music app is casting audio over DLNA.");
        add("点击「去投送」回到 HomePod 页面，选择音箱并点「开始投送」，",
                "Tap “Cast now” to return to the HomePod page, select a speaker, and tap “Start casting”,");
        add("音频就会从 HomePod 播放。", "and audio will play from the HomePod.");
        add("去投送", "Cast now");
        add("暂无日志。开始投送、重新扫描或切换播放源后，这里会显示运行信息。",
                "No logs yet. Casting, rescanning, or switching audio sources will show runtime information here.");
        add("日志已清除", "Logs cleared");
        add("日志已复制", "Logs copied");
        add("日志导出失败：", "Log export failed: ");
        add("运行日志当前已关闭。", "Runtime logs are currently off.");
        add("请在「设置」→「运行日志」中打开开关后再查看；",
                "Turn on “Settings” → “Runtime logs” and try again;");
        add("开启后会记录连接、协议与错误信息，默认关闭。",
                "When enabled, connection, protocol, and error information is recorded; off by default.");
        add("导出 ZIP", "Export ZIP");
        add("运行日志", "Runtime logs");

        add("未发现设备。请检查 Wi-Fi，或手动添加 IP。",
                "No devices found. Check Wi-Fi or add an IP manually.");
        add("正在查找设备…", "Searching for devices…");
        add("正在投送，先停止再改设备", "Stop casting before changing devices");
        add("先点下面的设备卡片选中它", "Tap a device card below to select it");
        add("已选", "Selected");
        add("未选 · 点按选择", "Not selected · Tap to select");
        add("已选 · 点按取消", "Selected · Tap to deselect");
        add("· 立体声成员", "· Stereo member");
        add("· 需要密码", "· Password required");
        add("已取消选择立体声对", "Stereo pair deselected");
        add("已选择立体声对", "Stereo pair selected");
        add("组合投送", "Cast as pair");
        add("分别投送", "Cast separately");
        add("分别投送提示", "Separate casting notice");
        add("开启独立投送？", "Enable Independent Casting?");
        add("仍要启用", "Enable anyway");
        add("已开启独立投送：每台设备保持完整立体声", "Independent casting on: full stereo on every device");
        add("已关闭独立投送：可重新组合立体声对", "Independent casting off: stereo pairing is available again");
        add("仍要分别投送", "Cast separately anyway");
        add("启用左右声道分离？", "Enable left/right channel split?");
        add("启用左右声道分离", "Enable left/right channel split");
        add("保持独立投送", "Keep separate casting");
        add("左右声道分离需要正好两台 HomePod", "Left/right channel split requires exactly two HomePods");
        add("全景声需要正好选中四台 HomePod", "Spatial audio requires exactly four HomePods");
        add("当前分配：左声道 = ", "Current routing: Left = ");
        add("；右声道 = ", "; Right = ");
        add("左右声道已交换。正在投送的会话需停止后重新开始，方可按新声道生效。",
                "Channels swapped. Stop and restart casting for the new routing to take effect.");
        add("左右声道已交换。启用「左右声道分离」并开始投送后生效。",
                "Channels swapped. Takes effect after enabling channel split and starting casting.");
        add("请先在首页选择两台 HomePod", "Select two HomePods on the home page first");
        add("切换模式会以当前各台音量为基准重新建立关系。",
                "Switching modes rebuilds the relationship based on current device volumes.");

        add("停止投送 · ", "Stop casting · ");
        add("投送到 ", "Cast to ");
        add(" 台", " devices");
        add("台", "devices");
        add("已选择 ", "Selected ");
        add(" 台 · ", " devices · ");
        add("当前 ", "Current ");
        add("发现 ", "Found ");
        add(" · 点按更新", " · Tap to update");
        add(" · 点按检查", " · Tap to check");
        add(" · 已是最新", " · Up to date");
        add(" · 检查失败", " · Check failed");
        add("未添加，可下拉控制中心点编辑手动添加",
                "Not added. Pull down Control Center, tap Edit, and add it manually.");
        add("添加失败，请下拉控制中心手动编辑",
                "Add failed. Pull down Control Center and edit manually.");
        add("已添加到控制中心", "Added to Control Center");
        add("当前系统不支持直接添加，请下拉控制中心手动编辑",
                "This system does not support direct add. Edit Control Center manually.");
        add("请下拉控制中心，点编辑添加“响投投送”",
                "Pull down Control Center, tap Edit, and add “XiangTou Cast”");
        add("无法打开电池设置，请手动前往",
                "Unable to open battery settings; open them manually");
        add("无法打开更新服务器，请手动访问 GitHub Releases",
                "Unable to open the download page; visit GitHub Releases manually");
        add("无法打开下载页面，请手动访问 GitHub Releases",
                "Unable to open the download page; visit GitHub Releases manually");
        add("无法打开酷安主页", "Unable to open the Coolapk profile");
        add("无法打开系统电池设置，请手动前往设置",
                "Unable to open system battery settings; open Settings manually");
        add("请在系统设置里手动打开通知使用权",
                "Turn on notification access manually in system settings");
        add("请在系统设置里手动打开通知使用权", "Turn on notification access manually in system settings");
        add("暂无日志。", "No logs yet.");
        add("当前版本：", "Current version: ");
        add("线上版本：", "Latest version: ");
        add("未知", "Unknown");
        add("重试", "Retry");
        add("已是最新版本", "You're up to date");
        add("发现新版本", "New version available");
        add("检查更新", "Check for updates");
        add("正在检查更新，请稍候", "Checking for updates…");
        add("正在检查更新…", "Checking for updates…");
        add("更新信息过大", "Update information is too large");
        add("更新源没有返回版本条目", "The update source returned no version entry");
        add("更新源没有返回发布页地址", "The update source returned no release URL");
        add("无法识别线上版本号", "Unable to read the latest version");
        add("无法连接更新服务器，请检查网络", "Unable to connect to the update server. Check your network.");
        add("连接更新服务器超时", "Timed out connecting to the update server");
        add("检查更新失败", "Update check failed");
        add("正在检查更新，请稍候再试", "Checking for updates; try again shortly");
        add("当前 ", "Current ");
        add("发现 ", "Found ");
        add("已是最新", "Up to date");

        add("费用说明", "Cost");
        add("使用步骤", "How to use");
        add("HomePod 访问权限", "HomePod access");
        add("常见问题", "FAQ");
        add("说明", "Notes");
        add("开始使用", "Get started");
        add("仍然打开", "Turn on anyway");
        add("开启自适应冗余？", "Enable adaptive redundancy?");
        add("自适应冗余仅建议在网络较差时使用。", "Adaptive redundancy is recommended only on poor networks.");
        add("开启后会在检测到丢包时补发音频包，用来减少断音；",
                "When enabled, lost packets are retransmitted to reduce audio dropouts;");
        add("代价是带宽翻倍。", "the cost is double bandwidth.");
        add("网络良好时开启，反而可能造成音频卡顿、杂音或延迟波动。",
                "On a good network it may cause stutter, noise, or delay variation.");
        add("已开启多设备自动同步补偿", "Multi-device auto sync compensation enabled");
        add("已关闭自动同步补偿，仅保留手动延迟",
                "Auto sync compensation disabled; manual delay remains");
        add("已开启；投送时请允许通知权限，通知栏才会显示音量控制",
                "Enabled. Allow notification permission while casting to show volume controls.");
        add("已开启：投送时可在通知中心调节音量",
                "Enabled: adjust volume from notification center while casting");
        add("已关闭通知中心音量控制", "Notification-center volume control disabled");
        add("已开启：通知中心会显示每台设备的音量条",
                "Enabled: each device's volume bar will appear in notification center");
        add("已关闭：通知中心只显示总音量",
                "Disabled: notification center shows group volume only");
        add("先分别拖好每台 HomePod 的音量，再选跟随方式。", "Set each HomePod's volume first, then choose a linking mode.");
        add("· 原生：总音量取最高的那台设备，拖动时其余设备按同一比例缩放。",
                "· Native: group volume follows the loudest device; the others scale by the same ratio.");
        add("· 同步：总音量把所有设备设成同一数值。", "· Sync: the group volume sets all devices to the same value.");
        add("· 固定差值：保留每台与总音量的差值，总音量变化时一起移动。", "· Fixed offset: keep each device's offset from the group volume.");
        add("· 按比例：保留每台与总音量的比例，总音量变化时按比例缩放。", "· Proportional: keep each device's ratio to the group volume.");
        add("· 单独调整：总音量不再联动，每台设备独立调节。", "· Independent: group volume no longer links devices; adjust each one separately.");
        add("切换模式会以当前各台音量为基准重新建立关系。", "Switching modes rebuilds the relationship from current device volumes.");
        add("已开启：音量键由响投接管",
                "Enabled: volume keys are handled by XiangTou");
        add("后台接管音量键需要在无障碍中启用「响投」",
                "Enable XiangTou in accessibility to take over volume keys in the background");
        add("已关闭：音量键恢复调节本机音量",
                "Disabled: volume keys control this device again");
        add("已开启 ALAC 极致压缩（无损，最大压缩率）",
                "ALAC maximum compression enabled (lossless)");
        add("已关闭 ALAC 压缩，改用未压缩 PCM",
                "ALAC disabled; using uncompressed PCM");
        add("已切换到", "Switched to ");
        add("播放延迟已设为 ", "Playback delay set to ");
        add("左右声道时延已设为 ", "Channel delay set to ");
        add("，已立即生效", ", effective immediately");
        add("，下次投送生效", ", effective on next cast");
        add("约 ", "About ");
        add(" 秒", " s");
        add("0 秒", "0 s");
        add("10 秒", "10 s");
        add("2.0 秒", "2.0 s");
        add("0.000 秒", "0.000 s");
        add("左 +1.0 秒", "Left +1.0 s");
        add("右 +1.0 秒", "Right +1.0 s");
        add("左 +", "Left +");
        add("右 +", "Right +");
        add(" 台", " devices");
        add(" 次", " times");
        add(" 帧", " frames");
        add("当前分配：左声道 = ", "Current routing: Left = ");
        add("；右声道 = ", "; Right = ");
        add("未找到可控制的系统播放器，请先在音乐 App 播放一首歌",
                "No controllable system player found. Play a song in a music app first.");
        add("控制播放需要「通知使用权」，请先授权再播放",
                "Playback control requires notification access. Authorize it first.");
        add("播放页", "Now Playing");
        add("歌名、歌手和封面来自 Android 当前播放器；播放控制直接发送给当前播放器。",
                "Title, artist, and artwork come from the current Android player; controls are sent directly to it.");
        add("读取系统播放器封面", "Read system player artwork");
        add("播放器页需要「通知使用权」才能读取 Android 原生播放器的",
                "The Now Playing page needs notification access to read the Android player's");
        add("当前歌曲、歌手和专辑封面。", "current song, artist, and album artwork.");
        add("不会保存或上传通知内容；不授权时只显示占位文字。",
                "Notification content is not saved or uploaded; placeholders are shown without authorization.");
        add("打开「响投读取当前播放封面」后再回到播放页",
                "Enable “XiangTou Read Current Artwork”, then return to Now Playing");
        add("关闭", "Close");
        add("声音光晕已关闭，歌名与作者仍会发送",
                "Sound Glow is off; title and artist are still sent");
        add("声音光晕使用条件", "Sound Glow requirements");
        add("我知道了", "Got it");

        add("音量记忆", "Volume memory");
        add("已开启：连接后恢复上次各设备的音量", "On: restores last device volumes after connecting");
        add("已关闭：连接时使用默认音量", "Off: use default volume when connecting");
        add("主从音量", "Volume linking");
        add("立体声对与独立音量", "Stereo pair and per-device volume");
        add("如果两台 HomePod 在家庭 App 里仍然是立体声对，系统会强制它们音量一致，"
                + "这时即便响投分开发送，实际声音也可能被接收端同步。",
                "If two HomePods are still a stereo pair in the Home app, the system forces their "
                        + "volumes to match, so the receiver may sync them even when XiangTou sends "
                        + "separate values.");
        add("遇到这种情况，需要先在家庭 App 取消立体声。",
                "In that case, unpair the stereo pair in the Home app first.");

        add("在锁屏控制音量", "Volume on Lock Screen");
        add("授权锁屏通知", "Allow lock-screen notifications");
        add("锁屏音量控制需要允许响投的锁屏通知。",
                "Lock-screen volume needs XiangTou lock-screen notifications.");
        add("请进入系统通知设置，打开「锁屏通知」；否则锁屏可能不会显示音量按钮。",
                "Open notification settings and turn on Lock Screen Notifications, "
                        + "otherwise the volume buttons may not appear on the lock screen.");
        add("已开启：请允许响投的锁屏通知",
                "On: allow XiangTou lock-screen notifications");
        add("已开启：锁屏会显示音量控制",
                "On: volume control appears on the lock screen");
        add("已关闭：锁屏不显示音量控制",
                "Off: no volume control on the lock screen");
        add("需要允许通知权限，锁屏音量控制才能使用",
                "Notification permission is required for lock-screen volume");

        add("上一首", "Previous");
        add("下一首", "Next");
        add("暂停", "Pause");
        add("播放", "Play");
        add("通知中心音量: ", "Notification volume: ");
        add("通知栏总音量: ", "Group volume: ");
        add("通知栏设备音量: ", "Device volume: ");
        add("系统媒体输出: ", "System media output: ");
        add("主从音量：", "Volume linking: ");
        add("单独调整", "Independent");
        add("总音量", "Group volume");
        add("原生", "Native");
        add("设备音量", "Device volume");
        add("暂无可调设备", "No adjustable devices");
        add("减小音量", "Decrease volume");
        add("增大音量", "Increase volume");
        add("切回本机", "Use this device");
        add("通知中心 · 所有设备音量", "Notification center · All device volumes");
        add("通知中心音量控制", "Notification-center volume control");
        add("通知中心 · 多设备音量", "Notification center · Multi-device volume");
        add(" · 全部音量 ", " · All volume ");
        add(" · 音量 ", " · Volume ");
        add("全部音量 −", "All volume −");
        add("全部音量 +", "All volume +");
        add("音量 −", "Volume −");
        add("音量 +", "Volume +");
        add("展开后分别调节每台设备音量", "Expand to adjust each device");
        add("AirPlay 投送", "AirPlay casting");
        add("投送进行中的常驻通知", "Persistent notification while casting");
        add("AirPlay 音频输出", "AirPlay audio output");
        add("目标：", "Target: ");
        add("响投正在投送", "XiangTou is casting");
        add("服务停止", "Service stopped");
        add("先在响投里选择并连接一次 HomePod",
                "Select and connect a HomePod in XiangTou first");
        add("正在投送", "Casting");
        add("未投送", "Not casting");
        add("响投投送中", "Casting with XiangTou");
        add("响投投送", "XiangTou Cast");
        add("设备 ×", "Devices ×");
        add("1 台 · ", "1 device · ");
        add(" 台 · ", " devices · ");
        add("启动失败：", "Start failed: ");
        add("DLNA 播放失败", "DLNA playback failed");
        add("已暂停", "Paused");
        add("已暂停 · ", "Paused · ");
        add("DLNA 投送", "DLNA casting");
        add("正在投送", "Casting");
        add("正在投送 · ", "Casting · ");
        add("DLNA 接收", "DLNA receive");
        add("DLNA 运行中", "DLNA running");
        add("DLNA 未启动", "DLNA not started");
        add(" · 收到搜索 ", " · Searches ");
        add(" · 描述请求 ", " · Description requests ");
        add("，来自 ", ", from ");
        add("，标题=", ", title=");
        add("左声道", "Left channel");
        add("右声道", "Right channel");
        add("实验性功能：不保证成功。部分系统或厂商 ROM 可能拒绝系统媒体路由；极端情况下可能造成系统不可逆损伤，需刷机或恢复系统。请先备份数据，并自行承担相关风险。", "Experimental feature: success is not guaranteed. Some systems or vendor ROMs may reject system media routing; in extreme cases this can cause irreversible system damage and require reflashing or recovery. Back up your data and accept the risk.");
        add("Android AirPlay 2 发送端 · ", "Android AirPlay 2 sender · ");
        add("选择应用语言。当前界面文案以简体中文为主，其他语言的界面文案会随翻译资源逐步补齐。", "Choose the app language. The interface is primarily Simplified Chinese; other languages will be completed as translations are added.");
        add("已切换为 ", "Switched to ");
        add("已从最近任务列表隐藏响投，后台投送不受影响", "XiangTou is hidden from Recents; background casting continues.");
        add("已恢复显示在最近任务列表", "XiangTou is shown in Recents again");
        add("后台保活已开启；建议同时加入电池白名单", "Background keep-alive is on; adding the battery whitelist is recommended");
        add("后台保活已关闭", "Background keep-alive is off");
        add("隐藏最近任务失败：", "Failed to hide from Recents: ");
        add("运行日志已开启", "Runtime logs enabled");
        add("运行日志已关闭", "Runtime logs disabled");
        add("组播锁获取失败：", "Failed to acquire multicast lock: ");
        add("极致 · 基于当前网络", "Auto · Current network");
        add("基于当前网络性能", "Based on network");
        add("，正在重新分配声道", ", reassigning channels");
        add("，开始投送后生效", ", effective after casting starts");
        add(" 台 · 自定义声道分配", " devices · Custom channel routing");
        add("2 台 · 独立投送 · 每台立体声", "2 devices · Separate casting · Full stereo each");
        add(" 台 · 左右分离已保留", " devices · Channel split retained");
        add("4 台 · 全景声", "4 devices · Spatial audio");
        add("4 台 · 全景声未启用", "4 devices · Spatial audio not enabled");
        add(" 台 · 独立投送 · 每台立体声", " devices · Separate casting · Full stereo each");
        add("通知栏切回本机音频", "Switch back to this device");
        add("系统输出选择手机扬声器", "System output: phone speaker");
        add("开始录制", "Start recording");
        add("开始投屏", "Start casting");
        add("立即开始", "Start now");
        add("开始投放", "Start casting");
        add("开始录制或投放", "Start recording or casting");
        add("开始录制或投射", "Start recording or casting");
        add("投放", "Cast");
        add("全部音频仅在家中局域网内传输，不会上传至任何服务器。", "All audio stays on your local network and is never uploaded to any server.");
        add("App 不加入「家庭」App 的整组或组 leader 投送，也不会改动家庭中的组合设置。", "The app does not join the Home app's group or group leader casting and does not change Home app pairing settings.");
        add("组合后长按 HomePod 页的组合卡片可拆散。", "Long-press the pair card on the HomePod page to split it.");
        add("选择「分别投送」时，响投会为每台发送完整立体声；", "With “Cast separately”, XiangTou sends full stereo to each device;");
        add("若它们仍在「家庭」App 中组合，接收端可能按左右成员分声。", "if they are still paired in the Home app, the receiver may split audio by left/right membership.");
        add("选择两台时可组合为一对 App 内立体声扬声器，分别发送左右声道。", "Selecting two can combine them into an in-app stereo pair with separate left and right channels.");
        add("本 App 使用 AirPlay 2，可同时选择多台 HomePod，每台均为独立投送；", "XiangTou uses AirPlay 2 and can cast to multiple HomePods independently;");
        add("说明", "Notes");
        add("常见问题", "FAQ");
        add("HomePod 访问权限", "HomePod access");
        add("使用步骤", "How to use");
        add("费用说明", "Cost");
        add("本版本响投免费使用，无任何收费功能，也不含订阅、内购或付费解锁。", "This version of XiangTou is free. There are no paid features, subscriptions, in-app purchases, or paid unlocks.");
        add("若你是通过付费方式获得本应用，请直接联系卖家退款；作者未授权任何渠道销售本应用。", "If you paid someone for this app, contact the seller for a refund. The author did not authorize any channel to sell it.");
        add("请先在「家庭」App 中长按 HomePod，进入「设置」→「扬声器访问权限」，", "In the Home app, touch and hold the HomePod, open Settings → Speaker Access,");
        add("选择「同一网络中的任何人」或「所有人」。否则第三方设备将无法连接。", "and choose “Anyone on the Same Network” or “Everyone”. Otherwise third-party devices cannot connect.");
        add("· 无法搜索到设备：通常由路由器的 AP 隔离或访客网络所致。可尝试使用「手动添加」输入 IP 地址。", "· No devices found: usually caused by router AP isolation or a guest network. Try “Add manually” with the IP address.");
        add("· 提示 ANNOUNCE 被拒绝：设备可能要求密码，或仅接受 AirPlay 2 加密连接；请查看日志中的 et 字段。", "· ANNOUNCE rejected: the device may require a password or accept only encrypted AirPlay 2 connections; check the et field in the log.");
        add("· 已连接但无声音：请检查手机媒体音量、播放 App 是否允许多媒体采集，以及播放源是否正确。", "· Connected but no sound: check media volume, whether the playing app allows media capture, and the selected source.");
        add("· 有声音但断续：请在「音频」页打开「弱网模式」；仍断续再调高播放延迟。", "· Audio stutters: enable “Weak network” on the Audio page; if it still stutters, increase playback delay.");
        add("· 每次均需授权录屏：此为 Android 系统限制，无法绕过。", "· Screen-recording permission is requested every time: this is an Android limitation and cannot be bypassed.");
        add("完整说明可在「设置」→「使用说明」中查看。", "See Settings → Help for the full guide.");
        add("1. 手机与 HomePod 连接同一 Wi-Fi。", "1. Connect your phone and HomePod to the same Wi-Fi.");
        add("2. 在「家庭」App 中为 HomePod 开启扬声器访问权限。", "2. Enable speaker access for the HomePod in the Home app.");
        add("3. 在首页选择 HomePod，点「开始投送」。", "3. Select a HomePod on the home page and tap Start casting.");
        add("4. 首次使用「内部音频」需授权录屏。", "4. Internal audio requires screen-recording authorization the first time.");
        add("1. 将手机与 HomePod 连接至同一 Wi-Fi 网络。", "1. Connect your phone and HomePod to the same Wi-Fi network.");
        add("2. 选择「内部音频」，然后在设备列表中选择 HomePod。", "2. Select Internal audio, then choose a HomePod from the device list.");
        add("3. 系统请求录屏授权时，选择「立即开始」。该权限仅用于采集音频。", "3. When Android asks for screen-recording permission, choose Start now. It is used only to capture audio.");
        add("4. 打开任意音乐或视频 App 播放，声音将由 HomePod 输出。", "4. Play any music or video app; audio will output through the HomePod.");
        add("1. 打开支持 DLNA 投送功能的音乐 App。", "1. Open a music app that supports DLNA casting.");
        add("2. 在播放页点「投送 / 连接设备」。", "2. On the player page, tap Cast / Connect device.");
        add("3. 选择「响投 (HomePod)」。", "3. Choose “XiangTou (HomePod)”.");
        add("4. 回到响投的 HomePod 页面，点「开始投送」，声音就会投送至 HomePod。", "4. Return to XiangTou's HomePod page and tap Start casting; audio will play from the HomePod.");
        add("检测到音乐 App 正在通过 DLNA 投送音频。", "A music app is casting audio over DLNA.");
        add("正在连接（DLNA）", "Connecting (DLNA)");
        add("DLNA 投送已开启", "DLNA casting enabled");
        add("在音乐 App 里选择「响投 (HomePod)」", "Choose “XiangTou (HomePod)” in your music app");
        add("正在查找 HomePod…", "Searching for HomePod…");
        add("等待连接…", "Waiting for connection…");
        add("添加响投投送到控制中心", "Add XiangTou Cast to Control Center");
        add("当前系统不支持直接添加，请下拉控制中心手动编辑", "This system does not support direct add. Edit Control Center manually.");
        add("请下拉控制中心，点编辑添加“响投投送”", "Pull down Control Center, tap Edit, and add “XiangTou Cast”");
        add("已添加到控制中心", "Added to Control Center");
        add("添加失败，请下拉控制中心手动编辑", "Add failed. Pull down Control Center and edit manually.");
        add("未添加，可下拉控制中心点编辑手动添加", "Not added. Pull down Control Center, tap Edit, and add it manually.");
        add("无法打开电池设置，请手动前往", "Unable to open battery settings; open them manually");
        add("无法打开下载页面，请手动访问 GitHub Releases", "Unable to open the download page; visit GitHub Releases manually");
        add("无法打开酷安主页", "Unable to open the Coolapk profile");
        add("无法打开系统电池设置，请手动前往设置", "Unable to open system battery settings; open Settings manually");
        add("已是最新版本", "You're up to date");
        add("发现新版本", "New version available");
        add("正在检查更新，请稍候", "Checking for updates…");
        add("正在检查更新…", "Checking for updates…");
        add("更新信息过大", "Update information is too large");
        add("更新源没有返回版本条目", "The update source returned no version entry");
        add("更新源没有返回发布页地址", "The update source returned no release URL");
        add("无法识别线上版本号", "Unable to read the latest version");
        add("无法连接更新服务器，请检查网络", "Unable to connect to the update server. Check your network.");
        add("连接更新服务器超时", "Timed out connecting to the update server");
        add("检查更新失败", "Update check failed");
        add("正在检查更新，请稍候再试", "Checking for updates; try again shortly");
        add("费用说明\n", "Cost\n");
        add("使用步骤\n", "How to use\n");
        add("HomePod 访问权限\n", "HomePod access\n");
        add("常见问题\n", "FAQ\n");
        add("说明\n", "Notes\n");
        add("左右声道时延: ", "Channel delay: ");
        add("右声道延迟", "Right channel delay");
        add("左声道延迟", "Left channel delay");
        add("左声道持续静音，临时用右声道复制给两台", "Left channel silent; temporarily copying right to both devices");
        add("右声道持续静音，临时用左声道复制给两台", "Right channel silent; temporarily copying left to both devices");
        add("左右声道都恢复，恢复左右分路", "Both channels recovered; restoring channel split");
        add("已请求恢复本机音频路由", "Requested local audio route recovery");
        add("内部音频需要录屏授权", "Internal audio requires screen-recording permission");
        add("单个应用", "Single app");
        add("仅此应用", "This app only");
        add("仅这个应用", "This app only");
        add("此应用", "This app");
        add("整个屏幕", "Entire screen");
        add("全屏", "Full screen");
        add("完整屏幕", "Entire screen");
        add("录制或投放", "Record or cast");
        add("录制或投射", "Record or cast");
        add("录制屏幕", "Record screen");
        add("屏幕录制", "Screen recording");
        add("录屏", "Screen recording");
        add("投射屏幕", "Cast screen");
        add("投射", "Cast");
        add("屏幕共享", "Screen share");
        add("共享屏幕", "Share screen");
        add("屏幕内容", "Screen content");
        add("共享", "Share");
        add("拒绝", "Deny");
        add("不允许", "Don't allow");
        add("已准备自动选择整个屏幕并确认投屏", "Ready to auto-select Entire screen and confirm casting");
        add("无障碍自动投屏服务已连接", "Accessibility auto-cast service connected");
        add("无障碍自动投屏服务已断开", "Accessibility auto-cast service disconnected");
        add("已选择投屏范围：整个屏幕", "Cast range selected: Entire screen");
        add("展开投屏范围选择", "Expand cast range selection");
        add("已点击系统投屏下一步", "Tapped the system cast Next button");
        add("设备请求密码 ", "Device requests password ");
        add("设备请求验证码 ", "Device requests verification code ");
        add(" 正在等待配对。", " is waiting for pairing.");
        add("请查看 Apple TV / Mac 屏幕上显示的 4 位验证码并输入。", "Enter the 4-digit code shown on the Apple TV / Mac screen.");
        add("验证码只用于本次连接，不会保存。", "The code is used only for this connection and is not saved.");
        add("请重新输入密码", "Enter the password again");
        add("显示或设置的密码，不是 iPhone 锁屏密码。", "the password shown or set there, not the iPhone lock-screen password.");
        add("密码会保存在本机，下次连接同一设备时自动使用。", "The password is saved on this device and reused for the same device.");
        add(" 配对没有通过，请重新输入密码后再连接。", " pairing failed. Enter the password again before connecting.");
        add(" 拒绝了上次输入的密码，请重新输入。", " rejected the last password. Enter it again.");
        add(" 需要密码才能连接。", " requires a password to connect.");
        add("\n\n两台设备会使用同一个密码，只需输入一次。", "\n\nBoth devices use the same password; enter it once.");
        add("已保存密码 ", "Password saved ");
        add("，长度=", ", length=");
        add("密码已保存，正在重连；设备可能需约 30 秒解除配对限制", "Password saved; reconnecting. The device may need about 30 seconds to clear pairing limits.");
        add("已选择两台 HomePod。启用「左右声道分离」后，", "Two HomePods selected. With channel split enabled,");
        add("本 App 将通过两条独立 AirPlay 会话分别发送左、右声道，", "the app sends left and right channels over two independent AirPlay sessions,");
        add("在 App 内组成立体声，无需在 Apple「家庭」App 中配对。", "forming a stereo pair in the app without pairing in the Home app.");
        add("确认后会记住这对设备；再次选择同一对时会继续左右分离。", "This pair will be remembered; selecting it again keeps channel split.");
        add("也可随时在「音频」页手动关闭。", "You can turn it off on the Audio page at any time.");
        add("仅在你开启「启用无障碍功能」并开始内部音频投送时，自动把投屏范围切换为「整个屏幕」并点击系统的确认按钮。不会读取、保存或上传屏幕内容。", "Only when you enable “Enable accessibility” and start internal-audio casting, automatically switch the cast range to “Entire screen” and tap the system confirm button. Screen content is never read, saved, or uploaded.");
        add("开启后可由音乐 App 直接投送到 HomePod，不占用麦克风，也不影响手机其他声音", "Allows a music app to cast directly to HomePod without using the microphone or affecting other phone audio");
        add(" · 立体声成员", " · Stereo member");
        add(" · 需要密码", " · Password required");
        add("（左）", " (L)");
        add("（右）", " (R)");
        add(" · 音量", " · Volume");
        add(" · 展开后分别调节每台设备音量", " · Expand to adjust each device");
        add("HomePod mini（第 2 代）", "HomePod mini (2nd gen)");
        add("HomePod mini（第 1 代）", "HomePod mini (1st gen)");
        add("HomePod mini (第 2 代)", "HomePod mini (2nd gen)");
        add("HomePod（第 2 代）", "HomePod (2nd gen)");
        add("HomePod（第 1 代）", "HomePod (1st gen)");
        add("mini（第 2 代）", "mini (2nd gen)");
        add("mini (第 2 代)", "mini (2nd gen)");
        add("第 2 代", "2nd gen");
        add("第 1 代", "1st gen");
        add("设备当前建议等待约 ", "Device recommends waiting about ");
        add(" 分钟", " min");
        add("HomePod 正在限制配对", "HomePod is rate-limiting pairing");
        add("我已重启，重试", "I restarted it; retry");
        add("关注作者酷安", "Follow on Coolapk");
    }

    private static Pattern p(String regex) {
        synchronized (PATTERNS) {
            Pattern pattern = PATTERNS.get(regex);
            if (pattern == null) {
                pattern = Pattern.compile(regex);
                PATTERNS.put(regex, pattern);
            }
            return pattern;
        }
    }

    private static boolean hasHan(String text) {
        return HAN.matcher(text).find();
    }

    private static void add(String zh, String en) {
        EN.put(zh, en);
    }

    public static boolean isEnglish(Context context) {
        if (context == null) {
            return false;
        }
        int language = AppLanguage.get(context);
        if (language == AppLanguage.ENGLISH) {
            return true;
        }
        if (language == AppLanguage.CHINESE) {
            return false;
        }
        return "en".equals(context.getResources().getConfiguration()
                .getLocales().get(0).getLanguage());
    }

    public static String t(Context context, CharSequence value) {
        if (value == null) {
            return "";
        }
        String text = value.toString();
        if (text.isEmpty() || !hasHan(text) || !isEnglish(context)) {
            return text;
        }
        String exact = EN.get(text);
        if (exact != null) {
            return exact;
        }
        return dynamic(context, text);
    }

    private static String dynamic(Context context, String text) {
        Matcher m;
        if ((m = p("^正在连接 · (.*)$").matcher(text)).find()) {
            return "Connecting · " + m.group(1);
        }
        if ((m = p("^已选择 (\\d+) 台 · (.+)$").matcher(text)).find()) {
            return "Selected " + m.group(1) + " devices · " + t(context, m.group(2));
        }
        if ((m = p("^(\\d+) 台 · (.+)$").matcher(text)).find()) {
            return m.group(1) + " devices · " + t(context, m.group(2));
        }
        if ((m = p("^停止投送 · (\\d+) 台$").matcher(text)).find()) {
            return "Stop casting · " + m.group(1) + " devices";
        }
        if ((m = p("^投送到 (\\d+) 台$").matcher(text)).find()) {
            return "Cast to " + m.group(1) + " devices";
        }
        if ((m = p("^目标：(.*)$").matcher(text)).find()) {
            return "Target: " + m.group(1);
        }
        if ((m = p("^当前分配：左声道 = (.*)；右声道 = (.*)$").matcher(text)).find()) {
            return "Current routing: Left = " + m.group(1) + "; Right = " + m.group(2);
        }
        if ((m = p("^(.+)已设为 (.*)（(已立即生效|下次投送生效)）$").matcher(text)).find()) {
            return m.group(1) + "set to " + m.group(2) + " (" + t(context, m.group(3)) + ")";
        }
        if ((m = p("^(.+)已设为 (.*)，(已立即生效|下次投送生效)$").matcher(text)).find()) {
            return m.group(1) + "set to " + m.group(2) + ", " + t(context, m.group(3));
        }
        if ((m = p("^([0-9.]+) 秒$").matcher(text)).find()) {
            return m.group(1) + " s";
        }
        if ((m = p("^约 ([0-9.]+) 秒$").matcher(text)).find()) {
            return "About " + m.group(1) + " s";
        }
        if ((m = p("^左 \\+([0-9.]+) 秒$").matcher(text)).find()) {
            return "Left +" + m.group(1) + " s";
        }
        if ((m = p("^右 \\+([0-9.]+) 秒$").matcher(text)).find()) {
            return "Right +" + m.group(1) + " s";
        }
        if ((m = p("^发现 (.*) · 点按更新$").matcher(text)).find()) {
            return "Found " + m.group(1) + " · Tap to update";
        }
        if ((m = p("^当前 (.*) · (.*)$").matcher(text)).find()) {
            return "Current " + m.group(1) + " · " + t(context, m.group(2));
        }
        if ((m = p("^已切换为 (.*)$").matcher(text)).find()) {
            return "Switched to " + m.group(1);
        }
        if ((m = p("^(.+) · 点按检查$").matcher(text)).find()) {
            return t(context, m.group(1)) + " · Tap to check";
        }
        if ((m = p("^(.+) · 已是最新$").matcher(text)).find()) {
            return t(context, m.group(1)) + " · Up to date";
        }
        if ((m = p("^(.+) · 检查失败$").matcher(text)).find()) {
            return t(context, m.group(1)) + " · Check failed";
        }
        if ((m = p("^当前版本：(.*)$").matcher(text)).find()) {
            return "Current version: " + m.group(1);
        }
        if ((m = p("^线上版本：(.*)$").matcher(text)).find()) {
            return "Latest version: " + m.group(1);
        }
        if ((m = p("^版本 (.*)$").matcher(text)).find()) {
            return "Version " + m.group(1);
        }
        if ((m = p("^当前 (.*)$").matcher(text)).find()) {
            return "Current " + t(context, m.group(1));
        }
        if ((m = p("^已暂停 · (.*)$").matcher(text)).find()) {
            return "Paused · " + m.group(1);
        }
        if ((m = p("^正在投送 · (.*)$").matcher(text)).find()) {
            return "Casting · " + m.group(1);
        }
        if ((m = p("^DLNA 接收 · (.*)$").matcher(text)).find()) {
            return "DLNA receive · " + m.group(1);
        }
        if ((m = p("^设备 ×(\\d+)$").matcher(text)).find()) {
            return "Devices ×" + m.group(1);
        }
        if ((m = p("^(\\d+) 台 · (.+)$").matcher(text)).find()) {
            return m.group(1) + " devices · " + t(context, m.group(2));
        }
        if ((m = p("^已切换为 (.*)$").matcher(text)).find()) {
            return "Switched to " + m.group(1);
        }
        return text;
    }

    public static void attach(View root) {
        if (root == null || !isEnglish(root.getContext())) {
            return;
        }
        synchronized (ATTACHED) {
            if (ATTACHED.containsKey(root)) {
                return;
            }
            ATTACHED.put(root, true);
        }
        final boolean[] dirty = {true};
        root.getViewTreeObserver().addOnGlobalLayoutListener(() -> dirty[0] = true);
        root.getViewTreeObserver().addOnPreDrawListener(
                new ViewTreeObserver.OnPreDrawListener() {
                    @Override
                    public boolean onPreDraw() {
                        if (dirty[0]) {
                            dirty[0] = false;
                            translateTree(root);
                        }
                        return true;
                    }
                });
    }

    public static void translateTree(View view) {
        if (view == null || !isEnglish(view.getContext())) {
            return;
        }
        translateTree(view, true);
    }

    private static void translateTree(View view, boolean english) {
        CharSequence description = view.getContentDescription();
        if (description != null) {
            String translatedDescription = t(view.getContext(), description);
            if (!TextUtils.equals(description, translatedDescription)) {
                view.setContentDescription(translatedDescription);
            }
        }
        if (view instanceof TextView) {
            TextView textView = (TextView) view;
            if (!(view instanceof EditText)) {
                CharSequence current = textView.getText();
                String translated = t(textView.getContext(), current);
                if (!TextUtils.equals(current, translated)) {
                    textView.setText(translated);
                    fitSegmentedLabel(textView);
                }
                if (!hasHan(translated.toString())) {
                    fitEnglishText(textView);
                }
            }
            CharSequence hint = textView.getHint();
            if (hint != null) {
                String translatedHint = t(textView.getContext(), hint);
                if (!TextUtils.equals(hint, translatedHint)) {
                    textView.setHint(translatedHint);
                }
            }
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                translateTree(group.getChildAt(i), english);
            }
        }
    }

    private static void fitSegmentedLabel(TextView textView) {
        android.view.ViewParent parent = textView.getParent();
        if (parent instanceof View) {
            android.view.ViewParent grand = ((View) parent).getParent();
            if (grand instanceof com.shengqiong.glow.glass.LiquidSegmentedControl) {
                ((com.shengqiong.glow.glass.LiquidSegmentedControl) grand).fitLabelSizes();
            }
        }
    }

    private static void fitEnglishText(TextView textView) {
        if (textView instanceof EditText || textView.getMaxLines() != 1) {
            return;
        }
        if ("no-auto-size".equals(textView.getTag())) {
            return;
        }
        if (textView.getAutoSizeTextType() != TextView.AUTO_SIZE_TEXT_TYPE_NONE) {
            return;
        }
        float density = textView.getResources().getDisplayMetrics().scaledDensity;
        if (density <= 0f) {
            return;
        }
        float maxSp = textView.getTextSize() / density;
        if (maxSp <= 8f) {
            return;
        }
        int minSp = (int) Math.max(7f, Math.floor(maxSp * 0.7f));
        textView.setAutoSizeTextTypeUniformWithConfiguration(
                minSp, (int) Math.ceil(maxSp), 1, TypedValue.COMPLEX_UNIT_SP);
    }

    public static String longMessage(Context context, String text) {
        if (!isEnglish(context) || text == null) {
            return text;
        }
        String translated = longPrefix(text);
        return translated != null ? translated : t(context, text);
    }

    private static String longPrefix(String text) {
        if (text.startsWith("开启后，响投不会再将两台 HomePod 自动组成 App 内的立体声对")) {
            return "When enabled, XiangTou will no longer combine two HomePods into a stereo pair inside the app. Each device will stay independent and output full stereo.\n\n"
                    + "Note: if the two HomePods are still paired as a stereo pair in the Apple Home app, the receiver may still split audio by left and right channels, so this option may not work as expected. "
                    + "To enable it anyway, unpair the stereo pair in the Home app first.";
        }
        if (text.contains("已在「家庭」App 中组成立体声对。")) {
            return "The two HomePods are paired as a stereo pair in the Home app.\n\n"
                    + "Do you also want to combine them as one speaker pair in XiangTou? "
                    + "If you confirm, the app sends left and right channels separately and shows them as one card on the HomePod page. "
                    + "Long-press the card to split them at any time.\n\n"
                    + "Choose “Cast separately” to keep the two devices independent. The next step explains how the Home app pair affects channels.";
        }
        if (text.contains("正在等待配对。") && text.contains("4 位验证码")) {
            return text.substring(0, text.indexOf(" 正在等待配对。")) + " is waiting for pairing.\n\n"
                    + "Enter the 4-digit code shown on the Apple TV / Mac screen.\n"
                    + "The code is used only for this connection and is not saved.";
        }
        if (text.contains(" 拒绝了上次输入的密码，请重新输入。")) {
            return text.substring(0, text.indexOf(" 拒绝了上次输入的密码")) + " rejected the last password. Enter it again.";
        }
        if (text.contains(" 需要密码才能连接。")) {
            return text.substring(0, text.indexOf(" 需要密码才能连接")) + " requires a password to connect.";
        }
        if (text.contains(" 配对没有通过，请重新输入密码后再连接。")) {
            return text.substring(0, text.indexOf(" 配对没有通过")) + " pairing failed. Enter the password again before connecting.";
        }
        if (text.startsWith("运行日志当前已关闭。")) {
            return "Runtime logs are currently off.\n\n"
                    + "Turn on Settings → Runtime logs and try again. "
                    + "When enabled, connection, protocol, and error information is recorded; off by default.";
        }
        if (text.startsWith("1. 打开支持 DLNA 投送功能的音乐 App。")) {
            return "1. Open a music app that supports DLNA casting.\n"
                    + "2. On the player page, tap Cast / Connect device.\n"
                    + "3. Choose “XiangTou (HomePod)”.\n"
                    + "4. Return to XiangTou's HomePod page and tap Start casting; audio will play from the HomePod.";
        }
        if (text.startsWith("检测到音乐 App 正在通过 DLNA 投送音频。")) {
            return "A music app is casting audio over DLNA.\n\n"
                    + "Tap “Cast now” to return to the HomePod page, select a speaker, and tap “Start casting”; "
                    + "audio will play from the HomePod.";
        }
        if (text.startsWith("HomePod 的 IP 地址可在")) {
            return "You can find the HomePod IP address in the Home app or your router's admin page; the default port is 7000.";
        }
        if (text.startsWith("声音光晕会显示与正在播放内容的色彩和节奏相呼应的环境光。")) {
            return "Sound Glow shows ambient light that follows the colors and rhythm of the playing content.\n\n"
                    + "Before use, make sure:\n"
                    + "• Supported models: HomePod mini (1st gen), HomePod mini (2nd gen), HomePod (2nd gen), and later; HomePod (1st gen) is not supported.\n"
                    + "• OS version: HomePod tvOS must be 27.2.1 or later.\n"
                    + "• Feature switch: enable Sound Glow for each HomePod in the Home app on iPhone or iPad.\n\n"
                    + "When all conditions are met, play music with artwork; the glow usually appears within seconds. Video content does not trigger Sound Glow.\n\n"
                    + "When Sound Glow is off, artwork is no longer sent, but title and artist still appear on HomePod.";
        }
        if (text.startsWith("App 需要「通知使用权」才能读取")) {
            return "The app needs notification access to read the current title, artist, and album artwork from Android's native player and show real artwork on the Now Playing page.\n\n"
                    + "The app does not save or upload notification content. Without authorization, the Now Playing page shows only a device icon and placeholder text.";
        }
        if (text.startsWith("先分别拖好每台 HomePod 的音量")) {
            return "Set each HomePod's volume first, then choose a linking mode.\n\n"
                    + "· Sync: the master sets all devices to the same value.\n"
                    + "· Fixed offset: keep each device's offset from the master.\n"
                    + "· Proportional: keep each device's ratio to the master.\n"
                    + "· Independent: the master no longer links devices; adjust each one separately.";
        }
        if (text.startsWith("自适应冗余仅建议在网络较差时使用。")) {
            return "Adaptive redundancy is recommended only on poor networks.\n\n"
                    + "When enabled, lost packets are retransmitted to reduce audio dropouts; the cost is double bandwidth.\n\n"
                    + "On a good network it may cause stutter, noise, or delay variation.";
        }
        if (text.startsWith("播放器页需要「通知使用权」")) {
            return "The Now Playing page needs notification access to read the Android player's current song, artist, and album artwork.\n\n"
                    + "Notification content is not saved or uploaded; placeholders are shown without authorization.";
        }
        if (text.startsWith("歌名、歌手和封面来自 Android 当前播放器")) {
            return "Title, artist, and artwork come from the current Android player; playback controls are sent directly to it.";
        }
        if (text.startsWith("版本 ") && text.contains("响投是一款 Android")) {
            int split = text.indexOf("\n\n");
            if (split > 0) {
                return "Version " + text.substring(4, split).trim() + "\n\n"
                        + longPrefix(text.substring(split + 2));
            }
        }
        if (text.startsWith("响投是本地局域网音频投送工具。")) {
            return "XiangTou is a local-network audio casting tool.\n\n"
                    + "To discover devices, cast audio, and show Sound Glow, the app processes Wi-Fi and local device information, "
                    + "audio, and current media information when you use those features. Audio is not uploaded to any server, "
                    + "and runtime logs are off by default.\n\n"
                    + "The update check in Settings contacts GitHub for public release information and sends your IP address "
                    + "and current app version.\n\n"
                    + "Please read the Privacy Policy and Terms of Service, then continue if you agree.";
        }
        if (text.startsWith("响投是一款 Android 平台的 AirPlay 2 音频发送端")) {
            return "XiangTou is an AirPlay 2 audio sender for Android. It casts audio from your phone "
                    + "over your local network to HomePods and other compatible devices on the same Wi-Fi. "
                    + "The app uses a liquid-glass visual style.\n\n"
                    + "Main features\n"
                    + "· Automatically discovers HomePods on the local network; you can also add an IP manually.\n"
                    + "· Casts to multiple HomePods independently; select two to enable left/right channel split.\n"
                    + "· Supports internal audio, microphone, Shizuku (ADB), and Root system capture.\n"
                    + "· Internal audio can use accessibility to select “Entire screen” and confirm system casting automatically.\n"
                    + "· The Now Playing page provides Sound Glow, album artwork, and playback controls.\n"
                    + "· Audio stays on your local network. No server uploads or account required.\n\n"
                    + "The source code is released under the Apache License 2.0 and can be viewed, modified, and distributed in the project repository.\n\n"
                    + "This version is free to use, with no subscription, in-app purchase, or paid unlock.\n\n"
                    + "XiangTou is an unofficial app. HomePod, AirPlay, and related names and trademarks belong to Apple Inc.\n\n"
                    + "Liquid-glass visuals reference QmDeve/AndroidLiquidGlassView (MIT).";
        }
        if (text.startsWith("费用说明")) {
            return "Cost\n"
                    + "This version of XiangTou is free. There are no paid features, subscriptions, in-app purchases, or paid unlocks.\n"
                    + "If you paid someone for this app, contact the seller for a refund. The author did not authorize any channel to sell it.\n\n"
                    + "How to use\n"
                    + "1. Connect your phone and HomePod to the same Wi-Fi.\n"
                    + "2. Select “Internal audio”, then choose a HomePod from the device list.\n"
                    + "3. When Android asks for screen-recording permission, choose “Start now”. It is used only to capture audio.\n"
                    + "4. Play any music or video app; audio will output through the HomePod.\n\n"
                    + "HomePod access\n"
                    + "In the Home app, touch and hold the HomePod, open Settings → Speaker Access, and choose “Anyone on the Same Network” or “Everyone”. Otherwise third-party devices cannot connect.\n\n"
                    + "FAQ\n"
                    + "· No devices found: usually caused by router AP isolation or a guest network. Try “Add manually” with the IP address.\n"
                    + "· ANNOUNCE rejected: the device may require a password or accept only encrypted AirPlay 2 connections; check the et field in the log.\n"
                    + "· Connected but no sound: check media volume, whether the playing app allows media capture, and the selected source.\n"
                    + "· Audio stutters: enable “Weak network” on the Audio page; if it still stutters, increase playback delay.\n"
                    + "· Screen-recording permission is requested every time: this is an Android limitation and cannot be bypassed.\n\n"
                    + "Notes\n"
                    + "XiangTou uses AirPlay 2 and can cast to multiple HomePods independently. Selecting two can combine them into an in-app stereo pair with separate left and right channels. With “Cast separately”, XiangTou sends full stereo to each device; if they are still paired in the Home app, the receiver may split them by left/right membership. Long-press the pair card on the HomePod page to split it. The app does not join the Home app's group or group leader and does not change Home app pairing settings. All audio stays on your local network and is never uploaded to a server.";
        }
        if (text.startsWith("把响投加入电池优化白名单")) {
            return "Adding XiangTou to the battery optimization whitelist makes it less likely that the system "
                    + "restricts the casting connection when the screen is locked or the app is in the background.\n\n"
                    + "Current status: " + (text.contains("已加入") ? "Added" : "Not added") + "\n\n"
                    + "Paths vary by manufacturer:\n"
                    + "· Settings → Battery → Battery optimization → XiangTou → Don't optimize\n"
                    + "· Or Settings → Apps → XiangTou → Battery → Allow background activity\n\n"
                    + "Tap “Open settings” to open the system battery optimization page. "
                    + "If no dialog appears, find XiangTou in the list and set it to Don't optimize.";
        }
        if (text.startsWith("若两台 HomePod 还在「家庭」App 里保持立体声组合")) {
            return "If the two HomePods are still paired as a stereo pair in the Home app, "
                    + "the HomePod receivers may still split audio by left/right membership; the app cannot override that.\n\n"
                    + "For the best chance of full stereo on each device, unpair them in the Home app first, "
                    + "then return to XiangTou and choose “Cast separately”.";
        }
        if (text.startsWith("系统可能在锁屏或切到后台后限制响投的投送连接")) {
            return "Android may restrict XiangTou's casting connection after the screen is locked or the app is backgrounded.\n\n"
                    + "Add XiangTou to the battery optimization whitelist and enable “Background keep-alive” in Settings.\n\n"
                    + "Path: Settings → Battery → Battery optimization → XiangTou → Don't optimize.";
        }
        if (text.startsWith("若两台 HomePod 还在")) {
            return null;
        }
        return null;
    }
}
