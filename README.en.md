<p align="center">
  <img src="app/src/main/res/mipmap-xxxhdpi/ic_launcher.png" width="112" height="112" alt="XiangTou">
</p>

<h1 align="center">XiangTou</h1>

<p align="center"><a href="README.md">简体中文</a> | <a href="README.en.md">English</a></p>

<p align="center"><strong>No more ecosystem walls between Android and Apple HomePod.</strong></p>

Stream audio from an Android phone to HomePod and HomePod mini on the same Wi-Fi network.  
**Free · No ads · No account · Local network audio streaming.**  
**Sound Glow · Full Siri control · Albums, tracks, and artwork synced with Apple.**

[Download 1.4.0](https://github.com/luowodeshijie/XiangTou/releases/tag/v1.4.0) · [Features](#features) · [Build from source](#build)

> This repository is the Apache-2.0 source release of XiangTou 1.4.0. It contains the complete business logic, AirPlay 2 protocol implementation, resources, and local build scripts. The open-source build uses the package name `com.shengqiong.glow.oss` and the display name “XiangTou”; it will not overwrite other builds using the package name `com.shengqiong.glow`.

## Core experience

### Sound Glow

On supported HomePod models, album artwork colors and rhythm are mapped to an on-screen glow in real time: music is not only heard, but seen. When the glow is turned off, the track title and artist are still sent to HomePod.

### Full Siri control

XiangTou connects playback state and remote-control channels to the Apple ecosystem. On supported Apple devices and OS versions, you can use Siri / “Hey Siri”, Apple Watch, and the Home app to control play, pause, previous/next track, and playback progress without picking up your phone.

### Albums, tracks, and artwork synced with Apple

Album, track title, artist, artwork, and playback progress are read from the system media session and synced to the in-app player, Sound Glow, and HomePod Now Playing. What Apple devices see is the track currently playing on your phone.

## Why XiangTou

- **Cross-ecosystem streaming**: Android sends audio directly to HomePod / HomePod mini without an Apple device in between.
- **Local-first**: Audio travels only between the phone and HomePod on the local network; nothing is uploaded to a server.
- **No barriers**: Free, no ads, no account; source code is open under Apache-2.0 and can be built and modified.

## Cast modes

In the Playback Delay card on the Audio page, choose one of three mutually exclusive modes for the current network:

- **Native (default)**: 2.0 s protocol buffer, standard NTP/RAOP timeline, tuned for compatibility and long-session stability; selected on first launch.
- **Performance**: 0.25 s buffer, a low queue and startup PCM discard for the lowest latency; best on strong networks at short range.
- **Weak network**: 0.8 s buffer, sync0 bursts and a larger retransmission cache for Wi-Fi jitter, router queues, or walls; the trade-off is higher latency.

Extra buffer adds delay on top of the mode baseline (default 0); the slider is disabled in Performance mode.

## Features

### One phone controls a whole HomePod group

- Automatically discovers HomePod / HomePod mini on the same LAN; manual IP entry is also supported.
- Single-device streaming, two-device stereo, four-device spatial audio, and arbitrary channel assignment across 1–4 devices (stereo / left / right).
- Independent multi-device streaming: every HomePod receives full stereo.
- Creates two-device stereo directly in the app, with no need to pair in Apple’s Home app.

### Now Playing goes along for the ride

- Reads title, artist, album, artwork, and playback state from the system media session for the in-app player, Sound Glow, and Now Playing information sent to HomePod.
- On supported Apple devices and OS versions, Siri / “Hey Siri”, Apple Watch, and the Home app can display artwork and track title and control playback.
- Sound Glow follows album artwork colors and rhythm; when the glow is off, title and artist are still sent.
- The progress bar on the player page is draggable and moves smoothly.
- Master volume, per-device volume, notification volume, and phone volume keys are all supported.
- Master–device volume linking supports synchronized, fixed-offset, and proportional modes.

### Built for long listening sessions

- Background keep-alive toggle, battery optimization allowlist guidance, and hiding the app from Recents.
- Runtime logs, protocol logs, and diagnostics ZIP export; logging is off by default and stored only on the device.
- Dark / light mode; selected devices are preserved after switching.
- Liquid Glass UI; supports a ColorOS Control Center tile for one-tap connection.

### Audio pipeline

- Internal audio, microphone, and Root system audio capture.
- ALAC encoding with 352 frames per packet, 44.1 kHz / 16-bit stereo; compression can be disabled on the audio page to use uncompressed ALAC instead.
- Playback delay and left/right channel delay adjustment; changes apply as soon as you release the slider.
- Automatic multi-device sync compensation: generates smooth timing offsets from each device’s RTT and jitter, and can be toggled.
- Works with audio from any music app; DRM-protected audio is not guaranteed.

## Installation

The Git repository does not contain a signed APK; the 1.4.0 installer is published as a [GitHub Release](https://github.com/luowodeshijie/XiangTou/releases/tag/v1.4.0) asset. See the next section to build from source.

The open-source build uses the package name `com.shengqiong.glow.oss` and is signed with the project release JKS; it will not overwrite other builds using the package name `com.shengqiong.glow`. APKs with the same package name but different signatures cannot be installed over each other.

## Notes

- Sound Glow is supported only on some HomePod models; the first-generation HomePod is not supported, and system version and Apple Home app configuration requirements apply.
- A few music apps may not expose artwork or track title; protected audio is not guaranteed.
- Multi-device sync depends on the router and network; automatic compensation is included, and playback/channel delays can still be used for manual fine-tuning.
- Root capture is experimental and requires a rooted device whose ROM supports `REMOTE_SUBMIX`.
- For local audio streaming only; no Apple Music decoding, DRM decryption, or copyrighted content downloading.
- ALAC encoding is fixed at 44.1 kHz / 16-bit / stereo; other sample rates are resampled by the system.
- The APK is self-signed; installation may show an unknown-source or security warning.
- HomePod must be on the same LAN; devices across VLANs, guest networks, or AP isolation are usually not discoverable.
- Not exhaustively tested on every HomePod firmware or Android vendor build; real-device results prevail.

## Requirements

- Android 10 (API 29) or later
- JDK 17
- Android SDK Platform 36, Build-Tools 36.0.0
- Android NDK 27.2.12479018 (only needed to rebuild the ALAC native library)
- Kotlin compiler 2.1.0 (`kotlinc`)

## Build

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

The output is `XiangTou.apk` in the repository root. The build script uses aapt2 + kotlinc + javac + d8 and does not require Gradle; `app/build.gradle` is for IDE import reference only.

`tools/build_native.sh` builds `libalac.so` for `arm64-v8a`, `armeabi-v7a`, and `x86_64`, and outputs it to `app/src/main/jniLibs/`. Prebuilt libraries are included; rerun after modifying C/C++.

The signing key is not included in the repository. Use your own JKS. The open-source build uses the package name `com.shengqiong.glow.oss` and will not overwrite other builds using the package name `com.shengqiong.glow`; the same package name with a different signature cannot be installed over an existing build.

Protocol smoke tests do not require an Android device:

```bash
KOTLINC=/path/to/kotlinc ./tools/test/run_protocol_smoke.sh
```

Tests cover `StartGate`, `AudioRtp`, audio encryption/decryption, bplist, RTSP response parsing, and cross-frame packet assembly; HAP pairing and real UDP weak-network fault injection still require device/emulator testing.

## Repository layout

```
app/src/main/java/com/shengqiong/glow/          app logic, UI, device discovery, audio pipeline
app/src/main/java/com/shengqiong/glow/airplay/  AirPlay 2 sessions, pairing, encryption, RTP/ALAC
app/src/main/cpp/                               ALAC JNI and Apple ALAC encoder
app/src/main/res/                               layouts, icons, fonts, legal texts
licenses/NotoSansSC-OFL.txt                     Noto Sans SC font license
NOTICE                                          standard Apache-2.0 NOTICE text
NOTICE.md                                       GitHub Markdown version of the same content
TRADEMARK.md                                    name, icon, and downstream attribution policy
tools/build_apk.sh                              Gradle-free APK build
tools/build_native.sh                           NDK native library build
tools/test/                                     local protocol and audio test scripts
```

## Protocol implementation notes

- Business logic, UI, device discovery, the audio pipeline, and the Sound Glow publisher are implemented in this project.
- AirPlay 2 HAP pairing, SRP, encrypted RTSP, and RAOP session flows reference pyatv’s public implementation and are rewritten in Kotlin to integrate with the project’s own session model.
- MRP message encoding and send orchestration are implemented independently by this project.
- The ALAC encoder comes from Apple’s open-source ALAC reference implementation and is called via JNI; input is 352 frames of interleaved stereo PCM, output is standard ALAC frames.
- This project does not include DRM decryption, does not bypass Apple media copyright protection, and does not capture encrypted content from third-party apps.

## Privacy

- Audio is transmitted only over the local network and is not uploaded to a server.
- Does not collect account, contacts, precise location, photos, IMEI, OAID, or advertising identifiers.
- With Notification Access granted, only the current player’s title, artist, album, artwork, and playback state are read through the system media session, for the player page, Sound Glow, and sending title/artist to HomePod; chats, SMS, and other notification content are not read.
- Runtime logging is off by default; when enabled, logs stay on the device and can be exported as a ZIP or cleared by the user.
- Diagnostics ZIP includes device model, OS version, app version, connection and protocol logs; it does not include audio content.

## Accessibility service configuration

XiangTou includes an optional accessibility service, `AutoCastAccessibilityService`, used only when the user starts internal audio casting: it selects “Entire screen” in the Android system cast dialog and confirms the system prompt. The service is off by default and must be enabled manually in system settings. Without it, casting still works with manual range selection.

- Service class: `com.shengqiong.glow.AutoCastAccessibilityService`
- System permission: `android.permission.BIND_ACCESSIBILITY_SERVICE`
- Configuration: `app/src/main/res/xml/accessibility_service_config.xml`
- Events: `typeWindowStateChanged`, `typeWindowContentChanged`
- Capabilities: `canRetrieveWindowContent`, `flagRetrieveInteractiveWindows`, and `flagReportViewIds` are enabled to read the node tree of the active and interactive windows and locate buttons such as “Entire screen”, “Next”, and “Start”.
- Activation window: events are handled only within 30 seconds after internal audio casting starts and only when a system cast-range dialog is detected; events received outside this window are ignored.
- Data boundary: it does not read screen pixels, collect input, or save/upload window content; disabling the switch or revoking accessibility permission stops it immediately.
- To disable: Settings → Accessibility → Downloaded apps → XiangTou → turn off “XiangTou Auto Cast”.

**Service declaration in AndroidManifest.xml**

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

## Version

Current source version: `1.4.0` (`versionCode 37`).

## License

Original code in this repository is released under [Apache License 2.0](LICENSE).

Third-party components:

- AndroidLiquidGlassView — MIT, Copyright (c) 2025-2026 Donny Yang
- pyatv — MIT, Copyright (c) 2020 Pierre Ståhl
- Apple ALAC — Apache License 2.0, Copyright (c) 2011 Apple Inc.
- LLVM libc++ — Apache License 2.0 WITH LLVM-exception, Copyright (c) The LLVM Project contributors
- Kotlin standard library — Apache License 2.0, Copyright JetBrains s.r.o.
- Noto Sans SC — SIL Open Font License 1.1, Copyright © 2014-2021 Adobe

Full notices and license texts are in [NOTICE](NOTICE) (standard Apache-2.0 filename; [NOTICE.md](NOTICE.md) is also provided for GitHub preview) and in the app under Settings → Notices & Licenses.

The “XiangTou” name, app icon, and author identity are not part of the trademark or branding grant of Apache License 2.0; redistributed modified versions must use a different app name and icon and retain the attribution in NOTICE. See [TRADEMARK.md](TRADEMARK.md) for details.

Apple, HomePod, and AirPlay are trademarks of Apple Inc.; this project mentions them only to describe compatibility and is not authorized, sponsored, or endorsed by Apple.

Downstream modified versions must retain one of the following attributions in the README, about page, or release notes (copy as-is):

**Chinese**

> 本软件或其衍生版本基于 [响投（XiangTou）](https://github.com/luowodeshijie/XiangTou) 开源项目构建（Apache-2.0）。

**English**

> Powered by [XiangTou](https://github.com/luowodeshijie/XiangTou) (Apache-2.0).

Also state that it is “not an official XiangTou release and is not endorsed or backed by the XiangTou author.”

## Contributing

See [CONTRIBUTING.md](CONTRIBUTING.md) for the contribution process and [SECURITY.md](SECURITY.md) for private security reports.

Before submitting, make sure:

1. Do not commit signing keys, `local.properties`, APKs, logs, or device privacy data.
2. When adding third-party code, update `NOTICE`, `NOTICE.md`, and `app/src/main/res/raw/third_party_licenses.txt`.
3. When changing ALAC or the protocol layer, run at least the local tests under `tools/test/` and describe real-device verification.
