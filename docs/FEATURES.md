# 响投功能与选项清单

本文件是响投 1.9.1 的功能地图与可选项索引。运行时可通过 `GET /v1/options` 读取同一份清单和当前值，通过 `POST /v1/options` 写入支持的选项。

## 功能地图

| 模块 | 能力 |
|---|---|
| 设备发现 | 局域网 mDNS 自动发现 HomePod / HomePod mini，手动 IP 添加 |
| 投送拓扑 | 单台、双台左右声道分离、四台全景声、1–4 台自定义声道、多台独立完整立体声 |
| 播放源 | 内部音频、麦克风、Shizuku/ADB、Root、DLNA、第三方直通 |
| 协议 | AirPlay 2、RAOP、标准 UPnP/DLNA MediaRenderer |
| 正在播放 | 系统媒体会话读取标题、艺术家、专辑、封面、进度；DLNA 与第三方直通由客户端上报 |
| 声音光晕 | 封面色彩与音频能量映射；支持双设备立体声同步 |
| 遥控 | Siri、Apple Watch、家庭 App、DACP；第三方直通通过事件轮询回传 |
| 音量 | 总音量（默认跟随最高设备，其余按比例缩放）、每台设备音量、通知栏逐台音量、原生/同步/差值/比例/独立五种联动 |
| 延迟 | 原生 2.0s、性能 0.25s、弱网 0.8s、极致 0.2s，另有额外缓冲和左右声道时延 |
| 稳定性 | 自动同步补偿、冗余发包、后台保活、前台服务、诊断日志 |
| 系统入口 | ColorOS 控制中心磁贴、4×2 桌面小组件、Android 媒体输出实验路由 |
| 外观 | 跟随系统/浅色/深色、液态玻璃、简体中文/English |
| 第三方接入 | 本机 HTTP API、PCM 直通、元数据、状态、事件轮询 |

## 可选项

| ID | 存储键 | 类型 | 可选值 / 范围 | 默认 | 说明 | 生效 |
|---|---|---|---|---|---|---|
| source.mode | last_source_mode | enum | internal, mic, shizuku, root, direct | internal | 播放源 | 下次投送 |
| source.dlna | dlna_mode_enabled | bool | true, false | false | DLNA 接收端 | 下次投送 |
| audio.glow | glow_enabled | bool | true, false | true | 声音光晕 | 立即 |
| audio.alac | alac_compression_enabled | bool | true, false | true | ALAC 压缩 | 立即 |
| audio.channel_layout | channel_layout | string enum | multi, stereo, panorama, custom | multi | 声道布局 | 下次投送 |
| audio.channel_delay_ms | channel_delay_ms | int | -1000–1000 | 0 | 左右声道时延 | 立即 |
| audio.extra_delay_ms | playback_delay_ms | int | 0–10000 | 0 | 额外缓冲 | 立即 |
| audio.latency_mode | native_mode / weak_network_mode / performance_mode / ultra_mode | enum | native, performance, weak, ultra | native | 延迟模式，四者互斥 | 下次投送 |
| audio.auto_sync | auto_sync_compensation | bool | true, false | true | 自动同步补偿 | 立即 |
| audio.volume_link | volume_link_mode | enum | native, sync, offset, ratio, independent | native | 主从音量联动 | 立即 |
| audio.volume_memory | volume_memory_enabled | bool | true, false | false | 音量记忆 | 立即 |
| audio.redundant_packets | redundant_packets | bool | true, false | false | 冗余发包 | 立即 |
| volume.master | volume_memory_master | int | 0–100 | 70 | 总音量 | 立即 |
| casting.independent | independent_cast_enabled | bool | true, false | false | 多设备独立投送 | 下次投送 |
| cast.raop_compat | raop_compat_enabled | bool | true, false | false | AirPlay 1（RAOP）兼容模式，供仅支持 AirPlay 1 的第三方接收器使用 | 下次投送 |
| casting.stereo_keep | stereo_auto_keep | bool | true, false | false | 记住立体声对 | 下次投送 |
| notification.volume | notification_volume_enabled | bool | true, false | true | 通知栏音量 | 立即 |
| notification.volume_all | notification_volume_all_enabled | bool | true, false | false | 通知栏逐台音量 | 立即 |
| system.media_output | system_media_output | bool | true, false | false | 系统媒体输出（实验） | 下次投送 |
| app.language | app_language | enum | system, zh, en | system | 应用语言 | 重启界面 |
| app.theme | theme_mode | enum | system, light, dark | system | 外观 | 重启界面 |
| app.runtime_logs | runtime_log_enabled | bool | true, false | false | 运行日志 | 立即 |
| background.keep_alive | background_keep_alive | bool | true, false | false | 后台保活 | 下次启动 |
| background.hide_recents | hide_background_process | bool | true, false | false | 隐藏最近任务 | 立即 |
| accessibility.auto_cast | auto_cast_accessibility | bool | true, false | false | 自动选择投屏范围 | 立即 |

## 接口约定

- 所有 ID 为稳定标识，发布后不重命名。
- 所有存储键保留现有 SharedPreferences 键，升级不迁移旧值。
- 枚举值使用英文 token，不使用序号。
- 写入需要重启界面的选项时，接口返回成功，但界面在下次创建时生效。
- 写入只影响本机配置，不改变正在运行的 AirPlay 会话，除非标注为“立即”。
