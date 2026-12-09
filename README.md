<p align="center">
  <img src="app/src/main/res/mipmap-xxxhdpi/ic_launcher.png" width="112" height="112" alt="响投 XiangTou">
</p>

<h1 align="center">响投 XiangTou</h1>

<p align="center"><a href="README.md">简体中文</a> | <a href="README.en.md">English</a></p>

<p align="center"><strong>安卓与苹果 HomePod 之间，从此再无生态壁垒。</strong></p>

把 Android 手机里的声音，投送到同一 Wi-Fi 下的 HomePod 与 HomePod mini。  
**免费 · 无广告 · 无账号 · 局域网音频传输。**  
**声音光晕 · 完整的 Siri 控制 · 专辑、歌曲与封面同 Apple 同步。**

[下载 1.4.0](https://github.com/luowodeshijie/XiangTou/releases/tag/v1.4.0) · [功能](#功能) · [从源码构建](#构建)

> 本仓库是响投 1.4.0 的 Apache-2.0 源码发行，包含完整业务代码、AirPlay 2 协议实现、资源与本地构建脚本。开源构建使用包名 `com.shengqiong.glow.oss`，应用显示名称为「响投」；它不会覆盖包名为 `com.shengqiong.glow` 的其他版本。

## 核心体验

### 声音光晕

在支持的 HomePod 机型上，封面色彩与节奏会实时映射为屏幕光晕：音乐不只听得见，也看得见。关闭光晕后，歌名与作者仍会继续发送给 HomePod。

### 完整的 Siri 控制

响投把播放状态与遥控通道接到 Apple 生态。在支持的 Apple 设备与系统版本上，可用 Siri / 嘿 Siri、Apple Watch 和「家庭」App 控制播放、暂停、上一首 / 下一首与播放进度，不必重新拿起手机。

### 专辑、歌曲与封面，和 Apple 同步

从系统媒体会话读取专辑、歌曲名、艺术家、封面与播放进度，同步到 App 播放页、声音光晕和 HomePod 的正在播放信息。Apple 端看到的，就是手机正在播放的那一首。

## 为什么是响投

- **跨生态投送**：Android 无需经过 Apple 设备，直接把音频送到 HomePod / HomePod mini。
- **本地优先**：音频只在手机与局域网内的 HomePod 之间传输，不上传服务器。
- **不设门槛**：免费、无广告、无账号；源码以 Apache-2.0 开放，可自行构建和修改。

## 投送模式

在「音频」页的「播放延迟」卡片中，可按网络环境切换三种互斥模式：

- **原生（默认）**：2.0 秒协议缓冲，标准 NTP/RAOP 时间轴，优先兼容性与长时间稳定；首次安装默认选中。
- **性能**：0.25 秒缓冲，低队列并在起播时丢弃旧 PCM，追求最低延迟，适合强网络和近距离场景。
- **弱网**：0.8 秒缓冲，sync0 连发并加强重传缓存，适合 Wi-Fi 抖动、路由器排队或隔墙环境，代价是延迟更高。

「额外缓冲」是在模式基准之外叠加的延迟，默认 0；性能模式下滑杆禁用。

## 功能

### 一台手机，控制整组 HomePod

- 自动发现同一局域网内的 HomePod / HomePod mini，也可手动输入 IP。
- 单台投送、双台立体声、四台全景声，以及 1–4 台任意声道分配（立体声 / 左 / 右）。
- 多台独立投送：每台 HomePod 都收到完整立体声。
- App 内直接组成双设备立体声，无需在 Apple「家庭」App 中配对。

### 正在播放，也一起投过去

- 通过系统媒体会话读取当前播放器的标题、艺术家、专辑、封面与播放状态，用于 App 播放页、声音光晕，以及向 HomePod 发送 Now Playing 信息。
- 在支持的 Apple 设备与系统版本上，可通过 Siri / 嘿 Siri、Apple Watch 与「家庭」App 查看封面、歌名并控制播放。
- 声音光晕随封面色彩与节奏变化；关闭光晕后仍发送歌名与作者。
- 播放页进度条可拖动，线性平滑。
- 主音量、每台独立音量、通知栏音量、手机音量键均可调节。
- 主从音量支持同步、固定差值、按比例三种模式。

### 为长时间投送准备

- 后台保活开关、电池优化白名单指引、隐藏最近任务。
- 运行日志、协议日志与诊断 ZIP 导出；日志默认关闭，仅保存在本机。
- 深色 / 浅色模式，切换后保留已选设备。
- 液态玻璃界面；支持 ColorOS 控制中心磁贴，点击即连。

### 音频链路

- 内部音频、麦克风、Root 系统音频采集。
- ALAC 压缩编码，352 帧/包，44.1 kHz / 16-bit 立体声；音频页可独立关闭压缩，改用未压缩 ALAC。
- 播放延迟与左右声道时延调整，松手立即生效。
- 多设备自动同步补偿：按每台 RTT 与抖动生成平滑时间偏移，可开关。
- 适用于任意音乐 App 的音频；受 DRM 保护的音频不保证支持。

## 安装

Git 仓库本身不存放已签名 APK；1.4.0 的安装包作为 [GitHub Release](https://github.com/luowodeshijie/XiangTou/releases/tag/v1.4.0) 附件发布。从源码构建见下一节。

开源版使用包名 `com.shengqiong.glow.oss`，签名沿用项目发布 JKS；它不会覆盖包名为 `com.shengqiong.glow` 的其他版本。同包名但不同签名的 APK 不能互相覆盖安装。

## 注意事项

- 声音光晕仅支持部分 HomePod 型号，第一代 HomePod 不支持，且需要满足系统版本及 Apple「家庭」App 的设置条件。
- 少数音乐 App 可能无法读取歌曲封面、标题；受保护音频不保证支持。
- 多设备同步效果受路由器及网络环境影响；已加入自动补偿，仍可用播放延迟与左右声道时延做手动微调。
- Root 采集仅适用于已 Root 且 ROM 支持 `REMOTE_SUBMIX` 的设备，属于实验功能。
- 仅供本地音频投送，不提供 Apple Music 解码、DRM 解密或版权内容下载。
- ALAC 编码固定为 44.1 kHz / 16-bit / 立体声；其他采样率由系统重采样。
- APK 使用自签名，安装时可能出现未知来源或安全风险提示。
- 需要与 HomePod 处于同一局域网；跨 VLAN、访客网络、AP 隔离通常无法发现设备。
- 本项目没有在全部 HomePod 固件、Android 厂商系统上做穷举测试；请以真机为准。

## 环境要求

- Android 10（API 29）及以上
- JDK 17
- Android SDK Platform 36、Build-Tools 36.0.0
- Android NDK 27.2.12479018（仅重新编译 ALAC 原生库时需要）
- Kotlin 编译器 2.1.0（`kotlinc`）

## 构建

```bash
export JAVA_HOME=/path/to/jdk-17
export ANDROID_SDK_ROOT=/path/to/android-sdk
export ANDROID_NDK_HOME=/path/to/android-sdk/ndk/27.2.12479018
export KOTLINC=/path/to/kotlinc/bin/kotlinc

bash tools/build_native.sh
SIGNING_KEY=/path/to/your.jks \
SIGNING_STORE_PASS='your-store-password' \
SIGNING_KEY_PASS='your-key-password' \
bash tools/build_apk.sh
```

产物为仓库根目录的 `XiangTou.apk`。构建脚本使用 aapt2 + kotlinc + javac + d8，不依赖 Gradle；`app/build.gradle` 仅用于 IDE 导入参考。

`tools/build_native.sh` 会为 `arm64-v8a`、`armeabi-v7a`、`x86_64` 编译 `libalac.so`，输出到 `app/src/main/jniLibs/`。仓库已包含预编译库；修改 C/C++ 后重新运行。

签名密钥不包含在仓库中。请使用你自己的 JKS。开源构建使用包名 `com.shengqiong.glow.oss`，不会覆盖包名为 `com.shengqiong.glow` 的其他版本；同包名不同签名不能覆盖安装。

协议冒烟测试不需要 Android 设备：

```bash
KOTLINC=/path/to/kotlinc ./tools/test/run_protocol_smoke.sh
```

测试覆盖 `StartGate`、`AudioRtp`、音频加解密、bplist、RTSP 响应解析与跨帧组包；HAP 配对与真实 UDP 弱网故障注入仍需真机/模拟器联调。

## 目录

```
app/src/main/java/com/shengqiong/glow/          应用业务、UI、设备发现、音频管线
app/src/main/java/com/shengqiong/glow/airplay/  AirPlay 2 会话、配对、加密、RTP/ALAC
app/src/main/cpp/                               ALAC JNI 与 Apple ALAC 编码器
app/src/main/res/                               布局、图标、字体、法律文本
licenses/NotoSansSC-OFL.txt                     Noto Sans SC 字体许可证
NOTICE                                          Apache-2.0 标准 NOTICE 文本
NOTICE.md                                       同一内容的 GitHub Markdown 版本
TRADEMARK.md                                    名称、图标与下游版本署名政策
tools/build_apk.sh                              无 Gradle APK 构建
tools/build_native.sh                           NDK 原生库构建
tools/test/                                     协议与音频的本地测试脚本
```

## 协议实现说明

- 业务层、UI、设备发现、音频管线、声音光晕发布器在本工程内实现。
- AirPlay 2 的 HAP 配对、SRP、加密 RTSP、RAOP 会话流程参考 pyatv 的公开实现，并以 Kotlin 重写接入自有会话模型。
- MRP 消息编码与发送编排为本工程独立实现。
- ALAC 编码器来自 Apple 开源的 ALAC 参考实现，通过 JNI 调用；输入为 352 帧交错立体声 PCM，输出为标准 ALAC 帧。
- 本工程不包含 DRM 解密、不绕过 Apple 媒体版权保护，也不抓取第三方 App 的加密内容。

## 隐私

- 音频只在本地局域网传输，不上传服务器。
- 不收集账号、通讯录、精确位置、相册、IMEI、OAID 或广告标识。
- 授予「通知使用权」后，仅通过系统媒体会话接口读取当前播放器的标题、艺术家、专辑、封面和播放状态，用于播放页、声音光晕和向 HomePod 发送歌名与作者；不读取聊天、短信或其他通知内容。
- 运行日志默认关闭；开启后仅保存在本机，可由用户主动导出 ZIP 或清除。
- 诊断 ZIP 包含设备型号、系统版本、应用版本、连接与协议日志，不包含音频内容。

## 无障碍服务配置声明

响投包含一个可选的无障碍服务 `AutoCastAccessibilityService`，仅用于在用户主动开始内部音频投送时，自动把 Android 系统投屏弹窗的范围切换为「整个屏幕」并点击确认按钮。该服务默认关闭，必须在系统设置中手动启用；未启用时仍可手动选择投屏范围并投送。

- 服务类：`com.shengqiong.glow.AutoCastAccessibilityService`
- 系统权限：`android.permission.BIND_ACCESSIBILITY_SERVICE`
- 配置文件：`app/src/main/res/xml/accessibility_service_config.xml`
- 监听事件：`typeWindowStateChanged`、`typeWindowContentChanged`
- 能力声明：启用 `canRetrieveWindowContent`、`flagRetrieveInteractiveWindows`、`flagReportViewIds`，用于读取当前窗口和交互窗口的控件树，定位「整个屏幕」「下一步」「开始」等按钮。
- 触发时机：仅在应用开始内部音频投送后的 30 秒内，且检测到系统投屏范围弹窗时处理事件；其他时间收到的事件会直接忽略。
- 数据边界：不读取屏幕像素，不采集输入内容，不保存或上传窗口内容；关闭开关或撤回无障碍权限后立即停止。
- 关闭方式：系统设置 → 无障碍 → 已下载的应用 → 响投 → 关闭「响投自动投屏」。

**AndroidManifest.xml 中的服务声明**

```xml
<service
    android:name="com.shengqiong.glow.AutoCastAccessibilityService"
    android:exported="true"
    android:icon="@drawable/ic_airplay"
    android:label="@string/accessibility_service_label"
    android:permission="android.permission.BIND_ACCESSIBILITY_SERVICE">
    <intent-filter>
        <action android:name="android.accessibilityservice.AccessibilityService" />
    </intent-filter>
    <meta-data
        android:name="android.accessibilityservice"
        android:resource="@xml/accessibility_service_config" />
</service>
```

**accessibility_service_config.xml**

```xml
<?xml version="1.0" encoding="utf-8"?>
<accessibility-service xmlns:android="http://schemas.android.com/apk/res/android"
    android:accessibilityEventTypes="typeWindowStateChanged|typeWindowContentChanged"
    android:accessibilityFeedbackType="feedbackGeneric"
    android:accessibilityFlags="flagDefault|flagReportViewIds|flagRetrieveInteractiveWindows"
    android:canRetrieveWindowContent="true"
    android:description="@string/accessibility_service_description"
    android:isAccessibilityTool="true"
    android:notificationTimeout="100" />
```

## 版本

当前源码版本：`1.4.0`（`versionCode 37`）。

## 许可证

本仓库自有代码以 [Apache License 2.0](LICENSE) 发布。

第三方组件：

- AndroidLiquidGlassView — MIT，Copyright (c) 2025-2026 Donny Yang
- pyatv — MIT，Copyright (c) 2020 Pierre Ståhl
- Apple ALAC — Apache License 2.0，Copyright (c) 2011 Apple Inc.
- LLVM libc++ — Apache License 2.0 WITH LLVM-exception，Copyright (c) The LLVM Project contributors
- Kotlin standard library — Apache License 2.0，Copyright JetBrains s.r.o.
- Noto Sans SC — SIL Open Font License 1.1，Copyright © 2014-2021 Adobe

完整声明与许可证文本见 [NOTICE](NOTICE)（Apache-2.0 标准文件名，另提供 [NOTICE.md](NOTICE.md) 便于 GitHub 预览）和应用内「设置」→「声明与许可」。

「响投 / XiangTou」名称、应用图标和作者身份标识不属于 Apache License 2.0 的商标或品牌授权范围；分发修改版时请使用不同的应用名称和图标，并保留 NOTICE 中的出处声明。具体见 [TRADEMARK.md](TRADEMARK.md)。

Apple、HomePod、AirPlay 是 Apple Inc. 的商标；本项目仅在说明兼容性时提及，不代表 Apple 授权、赞助或认可。

下游修改版请在 README、关于页面或发行说明中保留以下任一署名（可直接复制）：

**中文**

> 本软件或其衍生版本基于 [响投（XiangTou）](https://github.com/luowodeshijie/XiangTou) 开源项目构建（Apache-2.0）。

**English**

> Powered by [XiangTou](https://github.com/luowodeshijie/XiangTou) (Apache-2.0).

同时请注明“非响投官方版本，不代表响投作者认可或背书”。

## 贡献

贡献流程见 [CONTRIBUTING.md](CONTRIBUTING.md)，安全问题的私密报告方式见 [SECURITY.md](SECURITY.md)。

提交前请确保：

1. 不提交签名密钥、`local.properties`、APK、日志或设备隐私数据。
2. 新增第三方代码时同步更新 `NOTICE`、`NOTICE.md` 与 `app/src/main/res/raw/third_party_licenses.txt`。
3. 修改 ALAC 或协议层时，至少运行 `tools/test/` 下的本地测试，并说明真机验证情况。
