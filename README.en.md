<p align="center">
  <img src="app/src/main/res/mipmap-xxxhdpi/ic_launcher.png" width="112" height="112" alt="XiangTou">
</p>

<h1 align="center">XiangTou</h1>

<p align="center"><a href="README.md">简体中文</a> | <a href="README.en.md">English</a></p>

<p align="center"><strong>No more ecosystem walls between Android and Apple AirPlay 2 receivers.</strong></p>

Stream audio from an Android phone to HomePod, HomePod mini, Apple TV, and Mac on the same Wi-Fi network.  
**Free · No ads · No account · Local network audio streaming.**  
**Sound Glow · Full Siri control · Albums, tracks, and artwork synced with Apple.**

[Download latest](https://github.com/luowodeshijie/XiangTou/releases/latest) · [Features](#features) · [Build from source](#build)

> This repository is the Apache-2.0 source release of XiangTou 1.9.0. It contains the complete business logic, AirPlay 2 and standard DLNA receiver implementation, resources, and local build scripts. The open-source build uses the package name `com.shengqiong.glow.oss` and the display name “XiangTou”; it will not overwrite other builds using the package name `com.shengqiong.glow`.

## Core experience

### Sound Glow

On supported HomePod models, album artwork colors and rhythm are mapped to an on-screen glow in real time: music is not only heard, but seen. When the glow is turned off, the track title and artist are still sent to HomePod.

### Full Siri control

XiangTou connects playback state and remote-control channels to the Apple ecosystem. On supported Apple devices and OS versions, you can use Siri / “Hey Siri”, Apple Watch, and the Home app to control play, pause, previous/next track, and playback progress without picking up your phone.

### Albums, tracks, and artwork synced with Apple

Album, track title, artist, artwork, and playback progress are read from the system media session and synced to the in-app player, Sound Glow, and HomePod Now Playing. What Apple devices see is the track currently playing on your phone.

## Why XiangTou

- **Cross-ecosystem streaming**: Android sends audio directly to HomePod, HomePod mini, Apple TV, and Mac built-in AirPlay 2 receivers without an Apple device in between.
- **Local-first**: Audio travels only between the phone and HomePod on the local network; nothing is uploaded to a server.
- **No barriers**: Free, no ads, no account; source code is open under Apache-2.0 and can be built and modified.

## Cast modes

In the Playback Delay card on the Audio page, choose one of four mutually exclusive modes for the current network:

- **Native (default)**: 2.0 s protocol buffer, standard NTP/RAOP timeline, tuned for compatibility and long-session stability; selected on first launch.
- **Performance**: 0.25 s fixed protocol buffer, a low queue and startup PCM discard; best on strong networks at short range.
- **Weak network**: 0.8 s buffer, sync0 bursts and a larger retransmission cache for Wi-Fi jitter, router queues, or walls; the trade-off is higher latency.
- **Ultra**: requests 0.2 s for one device and 0.225 s for two, then follows the latency returned by HomePod in SETUP; the shortest startup lead and the smallest jitter margin, intended for strong networks only.

Extra buffer adds delay on top of the mode baseline (default 0); the slider is hidden in Performance and Ultra modes.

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
- Group volume defaults to the mean of actual device volumes; synchronized, fixed-offset, proportional, and independent linking are also available.
- Per-device volume, notification volume, and phone volume keys are all supported.

### Built for long listening sessions

- Background keep-alive toggle, battery optimization allowlist guidance, and hiding the app from Recents.
- Runtime logs, protocol logs, and diagnostics ZIP export; logging is off by default and stored only on the device.
- Dark / light mode; selected devices are preserved after switching.
- Liquid Glass UI; supports a ColorOS Control Center tile for one-tap connection.
- 4×2 home-screen widget: shows casting state, devices, and volume, with controls to start the last cast, stop, or adjust volume.
- Third-party direct input: a music app can feed PCM straight into the casting pipeline over a local HTTP API, with no microphone or screen-capture permission.

### Developer API

- One option catalog and read/write interface: `GET/POST /v1/options`; stable IDs are listed in [docs/FEATURES.md](docs/FEATURES.md).
- Direct audio, metadata, state, and remote-control events are specified in [docs/THIRD_PARTY_AUDIO_API.md](docs/THIRD_PARTY_AUDIO_API.md).

### DLNA casting

Turn on “DLNA casting” on the HomePod page and music apps can discover “响投 (HomePod)” as a standard DLNA renderer:

- XiangTou is a receiver only; audio goes from the music app to the HomePod, and the phone itself stays silent.
- Supports MP3, AAC, FLAC, WAV and OGG; HLS is not supported.
- A four-step guide appears when enabled, and the cast can be disconnected from the DLNA card.
- The accessibility capture entry is hidden while DLNA mode is on.
- A system media session is created only for DLNA casting, with artwork, title, play/pause, seek and previous/next controls.
- Standard UPnP/DLNA only; no vendor-private extensions such as QPlay.

### Audio pipeline

- Internal audio, microphone, and Root system audio capture.
- ALAC encoding with 352 frames per packet, 44.1 kHz / 16-bit stereo; compression can be disabled on the audio page to use uncompressed ALAC instead.
- Playback delay and left/right channel delay adjustment; changes apply as soon as you release the slider.
- Automatic multi-device sync compensation: generates smooth timing offsets from each device’s RTT and jitter, and can be toggled.
- Works with audio from any music app; DRM-protected audio is not guaranteed.

## Installation

The Git repository does not contain a signed APK; the installer is published as a [GitHub Release](https://github.com/luowodeshijie/XiangTou/releases/latest) asset. See the next section to build from source.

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
app/src/main/java/com/shengqiong/glow/direct/   third-party direct HTTP API and PCM bridge
app/src/main/java/com/shengqiong/glow/options/  feature option catalog and unified read/write
app/src/main/cpp/                               ALAC JNI and Apple ALAC encoder
app/src/main/res/                               layouts, icons, fonts, legal texts
licenses/NotoSansSC-OFL.txt                     Noto Sans SC font license
NOTICE                                          standard Apache-2.0 NOTICE text
NOTICE.md                                       GitHub Markdown version of the same content
TRADEMARK.md                                    name, icon, and downstream attribution policy
tools/build_apk.sh                              Gradle-free APK build
tools/build_native.sh                           NDK native library build
tools/test/                                     local protocol and audio test scripts
docs/FEATURES.md                                feature and option catalog
docs/THIRD_PARTY_AUDIO_API.md                   third-party direct audio API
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

## Current version

Current source version: `1.9.0` (`versionCode 190`).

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
