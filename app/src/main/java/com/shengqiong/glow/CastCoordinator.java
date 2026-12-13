package com.shengqiong.glow;

import android.content.Context;
import android.content.SharedPreferences;
import android.media.projection.MediaProjection;
import android.media.session.PlaybackState;
import android.os.SystemClock;

import com.shengqiong.glow.airplay.AirPlaySession;
import com.shengqiong.glow.airplay.ProtocolLog;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

public final class CastCoordinator {

    public static final int VOLUME_LINK_SYNC = 0;
    public static final int VOLUME_LINK_OFFSET = 1;
    public static final int VOLUME_LINK_RATIO = 2;
    public static final int VOLUME_LINK_INDEPENDENT = 3;
    public static final String PREF_VOLUME_LINK_MODE = "volume_link_mode";
    public static final String PREF_VOLUME_MEMORY = "volume_memory_enabled";
    private static final String PREF_VOLUME_MEMORY_MASTER = "volume_memory_master";
    private static final String PREF_VOLUME_MEMORY_PREFIX = "volume_memory_";
    public static final String PREF_AUTO_SYNC_COMPENSATION = "auto_sync_compensation";
    public static final String PREF_REDUNDANT_PACKETS = "redundant_packets";
    public static final String PREF_WEAK_NETWORK = "weak_network_mode";
    public static final String PREF_PERFORMANCE_MODE = "performance_mode";
    public static final String PREF_ULTRA_MODE = "ultra_mode";
    public static final String PREF_NATIVE_MODE = "native_mode";
    public static final int CAST_MODE_NATIVE = 0;
    public static final int CAST_MODE_WEAK = 1;
    public static final int CAST_MODE_PERFORMANCE = 2;
    public static final int CAST_MODE_ULTRA = 3;

    public static final int DEFAULT_CAST_MODE = CAST_MODE_NATIVE;

    public interface Callback {
        void onSessionState(boolean active, String title, String sub);

        void onSessionEnded(String reason);

        default void onVolumeReported(String device, int percent) {
        }

        default void onPasswordRequired(List<DeviceScanner.Device> devices,
                                        String deviceName, String host,
                                        boolean wrongPassword, boolean pairingRejected) {
        }

        default void onPairingBackoff(List<DeviceScanner.Device> devices,
                                      String deviceName, int retryAfterSeconds) {
        }

        default void onPinCodeRequired(String deviceName, String host) {
        }
    }

    private static final CastCoordinator INSTANCE = new CastCoordinator();

    public static CastCoordinator get() {
        return INSTANCE;
    }

    private final AtomicBoolean starting = new AtomicBoolean(false);
    private final AtomicInteger generation = new AtomicInteger(0);
    private final SyncCoordinator syncCoordinator = new SyncCoordinator();

    private volatile List<ReceiverSession> sessions = Collections.emptyList();
    private volatile List<AudioBuffer> rings = Collections.emptyList();
    private volatile AudioPipeline bus;
    private volatile AudioSource capture;
    private volatile DlnaRenderer dlnaRenderer;

    public boolean supplyPin(String host, String pin) {
        boolean delivered = false;
        for (ReceiverSession session : sessions) {
            if (session != null && session.device.host.equals(host)) {
                session.supplyPin(pin);
                delivered = true;
            }
        }
        return delivered;
    }

    String dlnaInfo() {
        DlnaRenderer renderer = dlnaRenderer;
        if (renderer != null) {
            return renderer.describe();
        }
        return DlnaBridge.describe();
    }
    private volatile Thread captureStopThread;
    private volatile boolean active;
    private volatile boolean suspended;
    private volatile StartRequest lastRequest;
    private volatile int livePlaybackDelayFrames;
    private volatile int liveChannelDelayMs;
    private volatile int smoothedLatencyMs = -1;
    private volatile long smoothedLatencyAtMs;
    private volatile boolean alacCompressionEnabled = true;
    private volatile boolean nativeMode = true;
    private volatile boolean weakNetworkMode;
    private volatile boolean performanceMode;
    private volatile boolean ultraMode;
    private volatile boolean channelDelayActive;
    private volatile Callback callback;
    private volatile String targetName = "";
    private volatile String focusedHost;
    private volatile List<DeviceScanner.Device> publishedDevices = Collections.emptyList();
    private volatile int initialVolume = -1;
    private volatile int volumePercent = 70;
    private final Map<String, Integer> deviceVolumes = new ConcurrentHashMap<>();
    private final Map<String, Integer> volumeOffsets = new ConcurrentHashMap<>();
    private final Map<String, Float> volumeRatios = new ConcurrentHashMap<>();
    private volatile int volumeLinkMode = 0;
    private volatile Context appContext;
    private volatile boolean glowEnabled = true;
    private volatile GlowPublisher glowController;
    private volatile DacpControlServer dacpServer;
    private volatile boolean metaReady;
    private volatile String lastMetaTitle;
    private volatile String lastMetaArtist;
    private volatile String lastMetaAlbum;
    private volatile byte[] lastMetaArtwork;
    private volatile long lastMetaDurationMs;
    private volatile long lastMetaPositionMs;
    private final Object remoteCommandLock = new Object();
    private long lastRemoteCommandAt;
    private int lastRemoteCommand = -1;
    private long lastRemoteCommandValue = Long.MIN_VALUE;

    private CastCoordinator() {
        ProtocolLog.setSink(line -> Diag.log("airplay", line));
    }

    public void setCallback(Callback callback) {
        this.callback = callback;
    }

    public boolean isActive() {
        return active;
    }

    public boolean isStarting() {
        return starting.get();
    }

    public void setAutoSyncCompensationEnabled(boolean enabled) {
        syncCoordinator.setEnabled(enabled);
        if (appContext != null) {
            appContext.getSharedPreferences("shengqiong", Context.MODE_PRIVATE)
                    .edit().putBoolean(PREF_AUTO_SYNC_COMPENSATION, enabled).apply();
        }
        applySyncOffsets();
        Diag.log("audio", "多设备自动同步补偿" + (enabled ? "已开启" : "已关闭"));
    }

    public String syncStatus() {
        return syncCoordinator.status();
    }

    public int currentLatencyMs() {
        if (!active || rings.isEmpty()) {
            smoothedLatencyMs = -1;
            return -1;
        }
        int audioFrames = 0;
        for (AudioBuffer ring : rings) {
            audioFrames = Math.max(audioFrames, ring.audioFrames());
        }
        long queuedAudioMs = audioFrames * 1000L / 44100L;
        long manualDelayMs = livePlaybackDelayFrames * 1000L / 44100L;
        long captureMs = captureLatencyMs();
        int protocolMs = ultraMode ? 200 : (performanceMode ? 250 : (weakNetworkMode ? 800 : 2000));
        long rttMs = syncCoordinator.currentRttMs();
        long oneWayMs = rttMs > 0L ? rttMs / 2L : 0L;

        long outputAllowanceMs = 25L;
        long total = queuedAudioMs + manualDelayMs + captureMs
                + protocolMs + oneWayMs + outputAllowanceMs;
        int raw = (int) Math.max(0L, Math.min(20_000L, total));
        return smoothLatency(raw);
    }

    private int captureLatencyMs() {
        AudioSource source = capture;
        if (source != null) {
            long measured = source.captureLatencyMs();
            if (measured >= 5L) {
                return (int) Math.min(400L, Math.max(20L, measured));
            }
        }
        StartRequest request = lastRequest;
        if (request != null) {
            if (request.rootAudio || request.shizukuAudio) {
                return 45;
            }
            if (request.internalAudio) {
                return 60;
            }
            return 20;
        }
        return 25;
    }

    private int smoothLatency(int raw) {
        long now = SystemClock.elapsedRealtime();
        int previous = smoothedLatencyMs;
        int result;
        if (previous < 0 || Math.abs(raw - previous) >= 400) {
            result = raw;
        } else {
            long elapsed = Math.max(1L, now - smoothedLatencyAtMs);
            double alpha = Math.min(0.45, Math.max(0.12, elapsed / 1000.0 * 0.35));
            result = (int) Math.round(previous + (raw - previous) * alpha);
        }
        smoothedLatencyMs = result;
        smoothedLatencyAtMs = now;
        return result;
    }

    private void applySyncOffsets() {
        for (ReceiverSession session : sessions) {
            session.setSyncOffsetMs(syncCoordinator.offsetFor(session.device.host));
        }
    }

    public void setPlaybackDelayMs(int delayMs) {
        if (performanceMode) {
            delayMs = 0;
        }
        int frames = Math.max(0, Math.min(44100 * 10,
                Math.max(0, delayMs) * 44100 / 1000));
        livePlaybackDelayFrames = frames;
        StartRequest request = lastRequest;
        if (request != null) {
            lastRequest = new StartRequest(request.context, request.devices,
                    request.internalAudio, request.rootAudio, request.shizukuAudio,
                    request.projection, frames, request.channelLayout,
                    request.channelDelayMs, request.swapStereo, request.dlnaAudio);
        }
        for (AudioBuffer ring : rings) {
            ring.setDelayFrames(frames);
        }
        Diag.log("audio", "播放延迟实时调整: " + (frames * 1000L / 44100L) + "ms");
    }

    public void setChannelDelayMs(int delayMs) {
        if (performanceMode) {
            delayMs = 0;
        }
        int value = Math.max(-1000, Math.min(1000, delayMs));
        liveChannelDelayMs = value;
        StartRequest request = lastRequest;
        if (request != null) {
            lastRequest = new StartRequest(request.context, request.devices,
                    request.internalAudio, request.rootAudio, request.shizukuAudio,
                    request.projection, request.latency, request.channelLayout,
                    value, request.swapStereo, request.dlnaAudio);
        }
        AudioPipeline pipeline = bus;
        if (pipeline != null) {
            pipeline.setChannelDelayMs(channelDelayActive ? value : 0);
        }
        Diag.log("audio", "左右声道时延实时调整: " + value + "ms");
    }

    public void setRedundantPacketsEnabled(boolean enabled) {
        AirPlaySession.setRedundantPacketsEnabled(enabled);
        Diag.log("audio", "冗余发包" + (enabled ? "已开启" : "已关闭"));
    }

    public void setAlacCompressionEnabled(boolean enabled) {
        alacCompressionEnabled = enabled;
        for (ReceiverSession session : sessions) {
            session.setAlacCompressionEnabled(enabled);
        }
        Diag.log("audio", "ALAC 压缩" + (enabled ? "已开启" : "已关闭"));
    }

    public void setWeakNetworkEnabled(boolean enabled) {
        if (enabled) {
            setCastMode(CAST_MODE_WEAK);
        } else if (!performanceMode && !nativeMode) {
            setCastMode(CAST_MODE_NATIVE);
        }
    }

    public void setNativeModeEnabled(boolean enabled) {
        if (enabled) {
            setCastMode(CAST_MODE_NATIVE);
        }
    }

    public void setPerformanceModeEnabled(boolean enabled) {
        if (enabled) {
            setCastMode(CAST_MODE_PERFORMANCE);
        } else if (!weakNetworkMode && !nativeMode) {
            setCastMode(CAST_MODE_NATIVE);
        }
    }

    public void setCastMode(int mode) {
        nativeMode = mode == CAST_MODE_NATIVE;
        weakNetworkMode = mode == CAST_MODE_WEAK;
        performanceMode = mode == CAST_MODE_PERFORMANCE;
        ultraMode = mode == CAST_MODE_ULTRA;
        String name = nativeMode ? "原生"
                : (weakNetworkMode ? "弱网" : (ultraMode ? "极致" : "性能"));
        Diag.log("audio", name + "模式" + "已选择，下次投送生效");
    }

    public String targetName() {
        return targetName;
    }

    public List<DeviceScanner.Device> activeDevices() {
        List<DeviceScanner.Device> value = publishedDevices;
        return value.isEmpty() ? Collections.emptyList() : new ArrayList<>(value);
    }

    private boolean dlnaSession() {
        StartRequest request = lastRequest;
        return request != null && request.dlnaAudio;
    }

    private boolean dlnaSource() {
        return DlnaBridge.hasSource() && (!active || dlnaSession());
    }

    public String metaTitle() {
        return lastMetaTitle;
    }

    public String metaArtist() {
        return lastMetaArtist;
    }

    public String metaAlbum() {
        return lastMetaAlbum;
    }

    public byte[] metaArtwork() {
        byte[] art = lastMetaArtwork;
        return art == null ? null : art.clone();
    }

    public byte[] metaArtworkRaw() {
        return lastMetaArtwork;
    }

    public long metaDurationMs() {
        if (dlnaSource()) {
            long value = DlnaBridge.duration();
            if (value > 0L) {
                return value;
            }
        }
        return lastMetaDurationMs;
    }

    public long metaPositionMs() {
        if (dlnaSource()) {
            return Math.max(0L, DlnaBridge.position());
        }
        return lastMetaPositionMs;
    }

    public boolean isSourcePlaying() {
        if (dlnaSource()) {
            return DlnaBridge.playing();
        }
        GlowPublisher c = glowController;
        return c != null && c.isPlaying();
    }

    public boolean isDlnaProgress() {
        return dlnaSource();
    }

    public boolean hasSourceController() {
        if (dlnaSource()) {
            return true;
        }
        GlowPublisher c = glowController;
        return c != null && c.hasController();
    }

    public boolean skipToPrevious() {
        GlowPublisher c = glowController;
        if (c == null || !c.skipToPrevious()) {
            return false;
        }
        flushAudioForControl();
        return true;
    }

    public boolean skipToNext() {
        GlowPublisher c = glowController;
        if (c == null || !c.skipToNext()) {
            return false;
        }
        flushAudioForControl();
        return true;
    }

    public boolean togglePlayPause() {
        if (dlnaSource()) {
            DlnaBridge.togglePause();
            pushDlnaProgress();
            return true;
        }
        GlowPublisher c = glowController;
        if (c == null || !c.togglePlayPause()) {
            return false;
        }
        if (!c.isPlaying()) {
            flushAudioForControl();
        }
        return true;
    }

    public boolean playSource() {
        if (dlnaSource()) {
            if (!DlnaBridge.playing()) {
                DlnaBridge.togglePause();
            }
            pushDlnaProgress();
            return true;
        }
        GlowPublisher c = glowController;
        if (c == null || !c.play()) {
            return false;
        }
        flushAudioForControl();
        return true;
    }

    public boolean pauseSource() {
        if (dlnaSource()) {
            if (DlnaBridge.playing()) {
                DlnaBridge.togglePause();
            }
            pushDlnaProgress();
            return true;
        }
        GlowPublisher c = glowController;
        if (c == null || !c.pause()) {
            return false;
        }
        flushAudioForControl();
        return true;
    }

    public boolean seekSource(long positionMs) {
        if (dlnaSource()) {
            DlnaBridge.seek(positionMs);
            pushDlnaProgress(positionMs);
            return true;
        }
        GlowPublisher c = glowController;
        if (c == null || !c.seekTo(positionMs)) {
            return false;
        }
        flushAudioForControl();
        return true;
    }

    public boolean skipSource(long deltaMs) {
        GlowPublisher c = glowController;
        if (c == null || !c.skipBy(deltaMs)) {
            return false;
        }
        flushAudioForControl();
        return true;
    }

    private void handleRemoteCommand(int command, long valueMs) {
        synchronized (remoteCommandLock) {
            long now = SystemClock.elapsedRealtime();
            if (command == lastRemoteCommand && valueMs == lastRemoteCommandValue
                    && now - lastRemoteCommandAt < 450L) {
                Diag.log("siri", "忽略重复遥控命令 " + command);
                return;
            }
            lastRemoteCommand = command;
            lastRemoteCommandValue = valueMs;
            lastRemoteCommandAt = now;
        }
        boolean ok = false;
        switch (command) {
            case AirPlaySession.REMOTE_CMD_PLAY:
                ok = playSource();
                break;
            case AirPlaySession.REMOTE_CMD_PAUSE:
                ok = pauseSource();
                break;
            case AirPlaySession.REMOTE_CMD_TOGGLE_PLAY_PAUSE:
                ok = togglePlayPause();
                break;
            case AirPlaySession.REMOTE_CMD_STOP:
                ok = pauseSource();
                break;
            case AirPlaySession.REMOTE_CMD_NEXT:
                ok = skipToNext();
                break;
            case AirPlaySession.REMOTE_CMD_PREVIOUS:
                ok = skipToPrevious();
                break;
            case AirPlaySession.REMOTE_CMD_SEEK:
                ok = seekSource(valueMs);
                break;
            case AirPlaySession.REMOTE_CMD_SKIP:
                ok = skipSource(valueMs);
                break;
            default:
                break;
        }
        Diag.log("siri", "HomePod 遥控命令 " + command
                + " valueMs=" + valueMs + " -> " + (ok ? "已执行" : "未执行"));
    }

    private void flushAudioForControl() {
        for (AudioBuffer ring : rings) {
            ring.clear();
            ring.setDelayFrames(livePlaybackDelayFrames);
        }
        Diag.log("audio", "播放控制：已清空投送缓冲");
    }

    public float audioLevel() {
        AudioPipeline b = bus;
        return active && b != null ? b.level() : 0f;
    }

    public float audioBass() {
        AudioPipeline b = bus;
        return active && b != null ? b.bass() : 0f;
    }

    public float audioTreble() {
        AudioPipeline b = bus;
        return active && b != null ? b.treble() : 0f;
    }

    public void start(Context context, DeviceScanner.Device device, boolean internalAudio,
                      MediaProjection projection, int latencyFrames) {
        start(context, Collections.singletonList(device), internalAudio, projection,
                latencyFrames, false, false);
    }

    public void start(Context context, List<DeviceScanner.Device> devices, boolean internalAudio,
                      MediaProjection projection, int latencyFrames, boolean splitStereo) {
        start(context, devices, internalAudio, projection, latencyFrames, splitStereo, false);
    }

    public void start(Context context, List<DeviceScanner.Device> devices, boolean internalAudio,
                      MediaProjection projection, int latencyFrames, boolean splitStereo,
                      boolean swapStereo) {
        start(context, devices, internalAudio, false, projection, latencyFrames,
                splitStereo, swapStereo);
    }

    public void start(Context context, List<DeviceScanner.Device> devices, boolean internalAudio,
                      boolean rootAudio, MediaProjection projection, int latencyFrames,
                      boolean splitStereo, boolean swapStereo) {
        start(context, devices, internalAudio, rootAudio, projection, latencyFrames,
                splitStereo ? ChannelLayout.STEREO : ChannelLayout.MULTI, 0, swapStereo);
    }

    public void start(Context context, List<DeviceScanner.Device> devices, boolean internalAudio,
                      boolean rootAudio, MediaProjection projection, int latencyFrames,
                      int channelLayout, int channelDelayMs, boolean swapStereo) {
        start(context, devices, internalAudio, rootAudio, false, projection, latencyFrames,
                channelLayout, channelDelayMs, swapStereo);
    }

    public void start(Context context, List<DeviceScanner.Device> devices, boolean internalAudio,
                      boolean rootAudio, boolean shizukuAudio, MediaProjection projection,
                      int latencyFrames, int channelLayout, int channelDelayMs,
                      boolean swapStereo) {
        start(context, devices, internalAudio, rootAudio, shizukuAudio, projection,
                latencyFrames, channelLayout, channelDelayMs, swapStereo, false);
    }

    public void start(Context context, List<DeviceScanner.Device> devices, boolean internalAudio,
                      boolean rootAudio, boolean shizukuAudio, MediaProjection projection,
                      int latencyFrames, int channelLayout, int channelDelayMs,
                      boolean swapStereo, boolean dlnaAudio) {
        if (devices == null || devices.isEmpty()) {
            return;
        }
        final boolean perfAtStart = context.getSharedPreferences("shengqiong",
                Context.MODE_PRIVATE).getBoolean(PREF_PERFORMANCE_MODE, false);
        final boolean ultraAtStart = context.getSharedPreferences("shengqiong",
                Context.MODE_PRIVATE).getBoolean(PREF_ULTRA_MODE, false);
        final int delayFrames = (perfAtStart || ultraAtStart)
                ? 0
                : Math.max(0, Math.min(44100 * 10, latencyFrames));
        final int layout = ChannelLayout.supports(channelLayout, devices.size())
                ? channelLayout : ChannelLayout.MULTI;
        final int channelDelay = (perfAtStart || ultraAtStart)
                ? 0
                : Math.max(-1000, Math.min(1000, channelDelayMs));
        if (!starting.compareAndSet(false, true)) {
            Diag.log("cast", "已有会话在启动中，忽略本次请求");
            return;
        }
        livePlaybackDelayFrames = delayFrames;
        liveChannelDelayMs = channelDelay;
        appContext = context.getApplicationContext();
        volumeLinkMode = appContext.getSharedPreferences("shengqiong", Context.MODE_PRIVATE)
                .getInt(PREF_VOLUME_LINK_MODE, VOLUME_LINK_SYNC);
        syncCoordinator.setEnabled(appContext.getSharedPreferences("shengqiong",
                Context.MODE_PRIVATE).getBoolean(PREF_AUTO_SYNC_COMPENSATION, true));
        syncCoordinator.reset();
        alacCompressionEnabled = appContext.getSharedPreferences("shengqiong",
                Context.MODE_PRIVATE)
                .getBoolean(CastingService.PREF_ALAC_COMPRESSION, true);
        AirPlaySession.setRedundantPacketsEnabled(
                devices.size() == 1
                        && appContext.getSharedPreferences("shengqiong", Context.MODE_PRIVATE)
                        .getBoolean(PREF_REDUNDANT_PACKETS, false));
        boolean perf = perfAtStart;
        boolean weak = appContext.getSharedPreferences("shengqiong",
                Context.MODE_PRIVATE)
                .getBoolean(PREF_WEAK_NETWORK, false);
        boolean ultra = appContext.getSharedPreferences("shengqiong",
                Context.MODE_PRIVATE)
                .getBoolean(PREF_ULTRA_MODE, false);
        boolean nativeModeAtStart = appContext.getSharedPreferences("shengqiong",
                Context.MODE_PRIVATE)
                .getBoolean(PREF_NATIVE_MODE, !perf && !weak && !ultra);
        if (ultra) {
            nativeModeAtStart = false;
            perf = false;
            weak = false;
        } else if (perf) {
            nativeModeAtStart = false;
            weak = false;
        } else if (weak) {
            nativeModeAtStart = false;
            perf = false;
        } else {
            nativeModeAtStart = true;
            weak = false;
            perf = false;
        }
        performanceMode = perf;
        ultraMode = ultra;
        weakNetworkMode = weak;
        nativeMode = nativeModeAtStart;
        stopInternal("重新连接");
        if (dacpServer == null) {
            dacpServer = new DacpControlServer(appContext);
        }
        dacpServer.start();
        final int myGeneration = generation.incrementAndGet();

        final boolean stereo = layout == ChannelLayout.STEREO;
        final boolean panorama = layout == ChannelLayout.PANORAMA;
        final boolean custom = layout == ChannelLayout.CUSTOM;
        final boolean independentMulti = (layout == ChannelLayout.MULTI
                || layout == ChannelLayout.CUSTOM) && devices.size() > 1;
        final List<DeviceScanner.Device> targets = new ArrayList<>(devices);
        applyVolumeMemory(targets);
        channelDelayActive = targets.size() > 1;
        final String groupUuid = !independentMulti
                ? UUID.randomUUID().toString().toUpperCase(Locale.ROOT) : "";
        long ssrcValue = -1L;
        if (!independentMulti) {
            ssrcValue = System.nanoTime() & 0xFFFFFFFFL;
            if (ssrcValue == 0L) {
                ssrcValue = 1L;
            }
        }
        final long groupSsrc = ssrcValue;
        lastRequest = new StartRequest(appContext, targets, internalAudio, rootAudio,
                shizukuAudio, projection, delayFrames, layout, channelDelay, swapStereo,
                dlnaAudio);
        suspended = false;
        publishedDevices = Collections.unmodifiableList(new ArrayList<>(targets));
        StringBuilder names = new StringBuilder();
        for (DeviceScanner.Device d : targets) {
            if (names.length() > 0) {
                names.append(" + ");
            }
            names.append(d.name);
        }
        targetName = names.toString();
        CastingService.refreshVolumeNotification();
        Diag.log("cast", "开始连接 " + targetName + "，设备数=" + targets.size()
                + "，协议=AirPlay 2，独立会话，源="
                + (dlnaAudio ? "DLNA"
                        : shizukuAudio ? "Shizuku/ADB"
                        : rootAudio ? "Root"
                        : internalAudio ? "内部音频" : "麦克风")
                + "，额外播放延迟=" + (delayFrames * 1000L / 44100L) + "ms"
                + "，通道布局=" + ChannelLayout.name(layout)
                + "，左右时延=" + channelDelay + "ms"
                + (stereo && swapStereo ? "，左右已交换" : ""));
        active = true;
        smoothedLatencyMs = -1;
        CastTileService.refresh(appContext);
        notifyState(true, "正在连接", targetName + " · AirPlay 2 配对中");

        new Thread(() -> {
            try {

                Thread previousStop = captureStopThread;
                if (previousStop != null) {
                    try {
                        previousStop.join(3000L);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                }
                AudioPipeline b = new AudioPipeline();
                if (stereo || panorama || independentMulti || dlnaAudio) {

                    b.setChannelGuardEnabled(false);
                }
                b.setChannelDelayMs(channelDelayActive ? liveChannelDelayMs : 0);
                bus = b;

                startGlow();

                int capacity = 44100 * 2 * (ultraMode ? 2 : (performanceMode ? 2 : 11));
                List<AudioBuffer> rs = new ArrayList<>();
                for (int i = 0; i < targets.size(); i++) {
                    int mode = AudioPipeline.MODE_STEREO;
                    if (stereo) {
                        boolean left = (i == 0) != swapStereo;
                        mode = left ? AudioPipeline.MODE_LEFT : AudioPipeline.MODE_RIGHT;
                    } else if (panorama) {

                        switch (i) {
                            case 0:
                                mode = AudioPipeline.MODE_FRONT_LEFT;
                                break;
                            case 1:
                                mode = AudioPipeline.MODE_FRONT_RIGHT;
                                break;
                            case 2:
                                mode = AudioPipeline.MODE_REAR_LEFT;
                                break;
                            default:
                                mode = AudioPipeline.MODE_REAR_RIGHT;
                                break;
                        }
                    } else if (custom) {
                        int route = ChannelLayout.customModeFor(
                                appContext.getSharedPreferences("shengqiong",
                                        Context.MODE_PRIVATE), targets.get(i).host);
                        if (route == ChannelLayout.ROUTE_LEFT) {
                            mode = AudioPipeline.MODE_LEFT;
                        } else if (route == ChannelLayout.ROUTE_RIGHT) {
                            mode = AudioPipeline.MODE_RIGHT;
                        }
                    }
                    rs.add(b.addSink(capacity, mode));
                }
                rings = rs;

                if (dlnaAudio && !DlnaBridge.isRunning()) {
                    long deadline = android.os.SystemClock.elapsedRealtime() + 2000L;
                    while (!DlnaBridge.isRunning()
                            && android.os.SystemClock.elapsedRealtime() < deadline) {
                        try {
                            Thread.sleep(50L);
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                            break;
                        }
                    }
                }
                if (dlnaAudio && DlnaBridge.isRunning()) {
                    DlnaBridge.attach(b);
                } else if (dlnaAudio) {
                    DlnaRenderer renderer = new DlnaRenderer(appContext, b,
                            new DlnaRenderer.Listener() {
                                @Override
                                public void onTransport(String state, String title,
                                                        String artist, long durationMs) {
                                    if (generation.get() != myGeneration) {
                                        return;
                                    }
                                    if (DlnaPlayer.STATE_PLAYING.equals(state)) {
                                        notifyState(true, "正在投送",
                                                targetName + " · DLNA 推流"
                                                        + (title == null || title.isEmpty()
                                                        ? "" : " · " + title));
                                    } else if (DlnaPlayer.STATE_PAUSED.equals(state)) {
                                        notifyState(true, "已暂停",
                                                targetName + (title == null || title.isEmpty()
                                                        ? "" : " · " + title));
                                    } else {
                                        notifyState(true, "等待 DLNA 推流",
                                                targetName + " · 在音乐 App 里选择「响投」投放");
                                    }
                                }

                                @Override
                                public void onError(String message) {
                                    Diag.log("dlna", "播放错误: " + message);
                                    notifyState(true, "DLNA 播放失败",
                                            (message == null ? "无法播放该音频流" : message)
                                                    + " · 可换一首或换一个音源");
                                }

                                @Override
                                public int getVolume() {
                                    return volumePercent;
                                }

                                @Override
                                public void setVolume(int percent) {
                                    CastCoordinator.this.setVolume(percent);
                                }
                            });
                    renderer.start();
                    dlnaRenderer = renderer;
                } else {
                    AudioSource cap = new AudioSource(appContext, b, internalAudio,
                            projection, rootAudio, shizukuAudio);
                    cap.start();
                    capture = cap;
                }

                List<ReceiverSession> list = new ArrayList<>();
                for (int i = 0; i < targets.size(); i++) {
                    final DeviceScanner.Device device = targets.get(i);
                    final AudioBuffer ring = rs.get(i);
                    ReceiverSession session = new ReceiverSession(device, ring,
                            new ReceiverSession.Listener() {
                                @Override
                                public void onStreaming(ReceiverSession s) {
                                    notifyState(true, "正在投送",
                                            targetName + (panorama ? " · 全景声独立流"
                                                    : stereo ? " · 立体声独立流"
                                                    : custom ? " · 自定义声道"
                                                    : independentMulti ? " · 独立投送 · 每台完整立体声"
                                                    : " · 独立投送")
                                                    + (dlnaAudio
                                                    ? " · 等待音乐 App 投送"
                                                    : " · 在任意 App 播放音乐即可"));
                                }

                                @Override
                                public void onLinkRtt(ReceiverSession s, long rttMs) {
                                    syncCoordinator.onRtt(s.device.host, rttMs);
                                    applySyncOffsets();
                                }

                                @Override
                                public void onVolume(ReceiverSession s, int percent) {
                                    if (s.isMuted() || generation.get() != myGeneration) {
                                        return;
                                    }
                                    deviceVolumes.put(s.device.host, percent);
                                    saveVolumeMemory();

                                    int master = (volumeLinkMode == VOLUME_LINK_SYNC
                                            || sessions.size() == 1)
                                            ? reportedMasterVolume() : volumePercent;
                                    volumePercent = master;
                                    CastingService.refreshVolumeNotification();
                                    Callback cb = callback;
                                    if (cb != null) {
                                        cb.onVolumeReported(s.device.name, master);
                                    }
                                }

                                @Override
                                public void onRemoteCommand(ReceiverSession s, int command,
                                                            long valueMs) {
                                    handleRemoteCommand(command, valueMs);
                                }

                                @Override
                                public void onPasswordRequired(ReceiverSession s,
                                                               boolean wrongPassword,
                                                               boolean pairingRejected) {
                                    if (wrongPassword) {
                                        AirPlayPasswordStore.clear(appContext,
                                                s.device.host,
                                                s.device.passwordIdentity());
                                    }
                                    Callback cb = callback;
                                    if (cb != null) {
                                        cb.onPasswordRequired(targets, s.device.name,
                                                s.device.host, wrongPassword,
                                                pairingRejected);
                                    }
                                }

                                @Override
                                public void onPinCodeRequired(ReceiverSession s,
                                                              String deviceName,
                                                              String host) {
                                    Callback cb = callback;
                                    if (cb != null) {
                                        cb.onPinCodeRequired(deviceName, host);
                                    }
                                }

                                @Override
                                public void onPairingBackoff(ReceiverSession s,
                                                             int retryAfterSeconds) {
                                    Callback cb = callback;
                                    if (cb != null) {
                                        cb.onPairingBackoff(targets, s.device.name,
                                                retryAfterSeconds);
                                    }
                                }

                                @Override
                                public void onError(ReceiverSession s, String message) {
                                    notifyState(true, "部分设备未连上",
                                            s.device.name + "：" + message);
                                }

                                @Override
                                public void onEnded(ReceiverSession s) {
                                    if (generation.get() != myGeneration) {
                                        return;
                                    }
                                    boolean allEnded = true;
                                    for (ReceiverSession other : sessions) {
                                        if (!other.hasEnded()) {
                                            allEnded = false;
                                            break;
                                        }
                                    }
                                    if (allEnded && active) {
                                        endFromSession("AirPlay 会话结束");
                                    }
                                }
                            }, appContext);
                    session.setAlacCompressionEnabled(alacCompressionEnabled);
                    session.setPassword(AirPlayPasswordStore.get(appContext, device.host, device.passwordIdentity()));
                    session.setNativeModeEnabled(nativeMode);
                    session.setWeakNetworkEnabled(weakNetworkMode);
                    session.setPerformanceModeEnabled(performanceMode);
                    session.setUltraModeEnabled(ultraMode, targets.size() > 1);
                    if (metaReady) {
                        session.setMetadata(lastMetaTitle, lastMetaArtist, lastMetaAlbum,
                                metadataArtwork(lastMetaArtwork),
                                lastMetaDurationMs, lastMetaPositionMs);
                    }

                    if (independentMulti) {
                        session.setMultiSelectAirPlay(true);
                        session.setGroupContainsGroupLeader(false);
                        String independentGroupUuid =
                                UUID.randomUUID().toString().toUpperCase(Locale.ROOT);
                        session.setGroupUuid(independentGroupUuid);
                        long independentSsrc = System.nanoTime() & 0xFFFFFFFFL;
                        if (independentSsrc == 0L) independentSsrc = 1L;
                        session.setSsrc(independentSsrc);
                        Diag.log("cast", "独立组 " + device.name + " groupUUID="
                                + independentGroupUuid + " ssrc=" + independentSsrc);
                    } else if (targets.size() > 1) {
                        session.setMultiSelectAirPlay(true);
                        session.setGroupContainsGroupLeader(false);
                        session.setGroupUuid(groupUuid);
                        session.setSsrc(groupSsrc);

                        boolean dmap = !device.groupMember
                                && (i == 0 || device.name.contains("(2)"));
                        if (!dmap) {
                            session.setDmapMetadataEnabled(false);
                        }
                        Diag.log("cast", "DMAP " + (dmap ? "enabled" : "disabled")
                                + " for " + device.name
                                + " (groupMember=" + device.groupMember
                                + ", index=" + i + ")");
                    } else {
                        session.setMultiSelectAirPlay(true);
                        session.setGroupContainsGroupLeader(false);
                        session.setGroupUuid(groupUuid);
                        session.setSsrc(groupSsrc);
                    }
                    list.add(session);
                }
                sessions = list;

                List<Thread> preps = new ArrayList<>();
                for (ReceiverSession s : list) {
                    Thread t = new Thread(s::prepare, "ap2-pair-" + s.device.name);
                    preps.add(t);
                    t.start();
                }
                for (Thread t : preps) {
                    try {
                        t.join(120000);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                }
                if (generation.get() != myGeneration) {
                    return;
                }

                boolean any = false;
                List<ReceiverSession> ready = new ArrayList<>();
                for (ReceiverSession s : list) {
                    if (s.isPrepared()) {
                        any = true;
                        ready.add(s);
                    }
                }
                if (!any) {
                    stopInternal("配对失败");
                    notifyEnded("所有设备配对失败，请查看连接日志");
                    return;
                }

                if (!dlnaAudio) {
                    for (AudioBuffer ring : rs) {
                        ring.resetWithSilence(livePlaybackDelayFrames);
                    }
                }

                if (independentMulti) {
                    for (ReceiverSession s : ready) {
                        List<String> peers = new ArrayList<>();
                        peers.add(s.device.host);
                        String lip = s.localIp();
                        if (lip != null && !peers.contains(lip)) {
                            peers.add(lip);
                        }
                        s.setPeerAddresses(peers);
                    }
                    Diag.log("cast", "多设备独立模式：每台完整立体声，独立 groupUUID，peer-list=2");
                } else {
                    List<String> peers = new ArrayList<>();
                    for (ReceiverSession s : ready) {
                        if (!peers.contains(s.device.host)) {
                            peers.add(s.device.host);
                        }
                        String lip = s.localIp();
                        if (lip != null && !peers.contains(lip)) {
                            peers.add(lip);
                        }
                    }
                    for (ReceiverSession s : ready) {
                        s.setPeerAddresses(peers);
                    }
                    Diag.log("cast", "组同步: groupUUID=" + groupUuid
                            + "，peers=" + peers.size() + "，ssrc=" + groupSsrc);
                }

                StartGate gate = !independentMulti && ready.size() > 1
                        ? new StartGate(ready.size()) : null;
                if (gate != null) {
                    for (ReceiverSession s : ready) {
                        s.setStartGate(gate);
                    }
                }
                for (ReceiverSession s : ready) {
                    int perDevice = deviceVolumes.getOrDefault(s.device.host,
                            initialVolume >= 0 ? initialVolume : -1);
                    if (perDevice >= 0) {
                        s.setInitialVolumePercent(perDevice);
                    }
                    if (focusedHost != null && !focusedHost.equals(s.device.host)) {
                        s.setMuted(true);
                    }
                    s.startStreaming(0L);
                }
                if (gate != null) {
                    boolean allReady = gate.awaitAllReady(8000L);
                    long gateLeadMs;
                    if (ultraMode) {


                        gateLeadMs = allReady ? 500L : 350L;
                    } else if (performanceMode) {

                        gateLeadMs = allReady ? 2200L : 2000L;
                    } else if (weakNetworkMode) {
                        gateLeadMs = allReady ? 800L : 400L;
                    } else {

                        gateLeadMs = allReady ? 1200L : 300L;
                    }
                    long epoch = ntpNowPlus(gateLeadMs);
                    gate.open(epoch);
                    Diag.log("cast", "共同开流闸门: ready=" + allReady
                            + "，设备数=" + ready.size()
                            + "，原生=" + nativeMode
                            + "，弱网=" + weakNetworkMode
                            + "，性能=" + performanceMode
                            + "，极致=" + ultraMode
                            + "，起播提前=" + gateLeadMs + "ms");
                }
                if (generation.get() != myGeneration) {
                    stopInternal("取消");
                }
            } catch (Exception e) {
                Diag.log("cast", "启动失败: " + e);
                if (generation.get() == myGeneration) {
                    stopInternal("启动失败");
                    notifyEnded("连接失败：" + e.getMessage());
                }
            } finally {
                starting.set(false);
            }
        }, "cast-start").start();
    }

    private static long ntpNowPlus(long ms) {
        long unixMs = System.currentTimeMillis() + ms;
        long sec = unixMs / 1000L + 0x83AA7E80L;
        long frac = ((unixMs % 1000L) << 32) / 1000L;
        return (sec << 32) | (frac & 0xFFFFFFFFL);
    }

    private void endFromSession(String reason) {
        if (!active && sessions.isEmpty()) {
            return;
        }
        stopInternal("会话结束");
        notifyEnded(reason);
    }

    public void stop() {
        suspended = false;
        lastRequest = null;
        stopInternal("用户停止");
        notifyState(false, "已停止", "选择设备后重新开始投送");
    }

    public void stopAndWait(String reason, long timeoutMs) {
        suspended = false;
        lastRequest = null;
        stopInternal(reason);
        Thread t = captureStopThread;
        if (t != null) {
            try {
                t.join(Math.max(200L, timeoutMs));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        notifyState(false, "已停止", "本机音频已恢复");
    }

    public void suspendForSystemOutput(String reason) {
        StartRequest request = lastRequest;
        if (request == null) {
            return;
        }
        if (!active && sessions.isEmpty()) {
            suspended = true;
            restorePublishedDevices(request);
            return;
        }
        Diag.log("cast", "系统输出切换，暂停 HomePod：" + reason);
        suspended = true;
        stopInternal(reason);
        restorePublishedDevices(request);
        active = false;
        CastTileService.refresh(appContext);
        notifyState(false, "已切到系统输出", "HomePod 已暂停，可在控制中心切回");
    }

    public boolean isSuspended() {
        return suspended;
    }

    public void resumeFromSystemOutput() {
        final StartRequest request = lastRequest;
        if (request == null || !suspended) {
            return;
        }
        suspended = false;
        Diag.log("cast", "系统输出切回 HomePod，准备恢复投送");
        new Thread(() -> {
            Thread stop = captureStopThread;
            if (stop != null) {
                try {
                    stop.join(2600L);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
            start(request.context, request.devices, request.internalAudio,
                    request.rootAudio, request.shizukuAudio, request.projection,
                    request.latency, request.channelLayout, request.channelDelayMs,
                    request.swapStereo, request.dlnaAudio);
            HomePodRouteProviderService.refresh(request.context);
        }, "cast-resume").start();
    }

    public boolean updateDevices(List<DeviceScanner.Device> devices, int channelLayout,
                                 int channelDelayMs, boolean swapStereo) {
        StartRequest request = lastRequest;
        if (request == null || devices == null || devices.isEmpty()
                || !active || starting.get()) {
            return false;
        }
        final List<DeviceScanner.Device> targets = new ArrayList<>(devices);
        Diag.log("cast", "投送中更新设备: " + namesOf(targets));
        new Thread(() -> start(request.context, targets, request.internalAudio,
                request.rootAudio, request.shizukuAudio, request.projection,
                request.latency, channelLayout, channelDelayMs, swapStereo,
                request.dlnaAudio), "cast-device-update").start();
        return true;
    }

    public boolean restartNow() {
        final StartRequest request = lastRequest;
        if (request == null || suspended || !active || starting.get()) {
            return false;
        }
        Diag.log("cast", "重建 AirPlay 会话，应用当前设备与声道配置");
        new Thread(() -> start(request.context, request.devices, request.internalAudio,
                request.rootAudio, request.shizukuAudio, request.projection,
                request.latency, request.channelLayout, request.channelDelayMs,
                request.swapStereo, request.dlnaAudio), "cast-restart").start();
        return true;
    }

    private void restorePublishedDevices(StartRequest request) {
        if (request != null) {
            publishedDevices = Collections.unmodifiableList(
                    new ArrayList<>(request.devices));
            targetName = namesOf(request.devices);
        }
    }

    private static String namesOf(List<DeviceScanner.Device> devices) {
        StringBuilder names = new StringBuilder();
        for (DeviceScanner.Device device : devices) {
            if (names.length() > 0) {
                names.append(" + ");
            }
            names.append(device.name);
        }
        return names.toString();
    }

    private void stopInternal(String reason) {
        if (!"重新连接".equals(reason)) {
            DacpControlServer dacp = dacpServer;
            if (dacp != null) {
                dacp.stop();
            }
        }
        if (!DlnaBridge.hasSource()) {
            stopGlow();
        }
        generation.incrementAndGet();
        active = false;
        smoothedLatencyMs = -1;
        CastTileService.refresh(appContext);
        focusedHost = null;
        publishedDevices = Collections.emptyList();

        DlnaRenderer renderer = dlnaRenderer;
        dlnaRenderer = null;
        if (renderer != null) {
            new Thread(renderer::stop, "dlna-stop").start();
        }
        DlnaBridge.detach();

        AudioSource cap = capture;
        capture = null;
        if (cap != null) {
            Thread stop = new Thread(cap::stop, "cast-capture-stop");
            captureStopThread = stop;
            stop.start();
        } else {

            Thread oldStop = captureStopThread;
            if (oldStop == null || !oldStop.isAlive()) {
                captureStopThread = null;
            }
        }

        List<ReceiverSession> list = sessions;
        sessions = Collections.emptyList();
        if (!list.isEmpty()) {
            Diag.log("cast", "关闭会话：" + reason + "，设备数=" + list.size());
            for (ReceiverSession s : list) {
                new Thread(s::stop, "ap2-stop").start();
            }
        }

        AudioPipeline b = bus;
        bus = null;
        if (b != null) {
            b.clear();
        }
        rings = Collections.emptyList();
        syncCoordinator.reset();
        if (!DlnaBridge.hasSource()) {
            metaReady = false;
            lastMetaTitle = null;
            lastMetaArtist = null;
            lastMetaAlbum = null;
            lastMetaArtwork = null;
            lastMetaDurationMs = 0L;
            lastMetaPositionMs = 0L;
        }
    }

    public void ensureMetadataMonitor(android.content.Context context) {
        if (context != null) {
            appContext = context.getApplicationContext();
        }
        if (DlnaBridge.hasSource() && glowController == null && appContext != null) {
            startGlow();
        }
    }

    public void stopMetadataMonitor() {
        if (!active) {
            stopGlow();
        }
    }

    public void setGlowEnabled(boolean enabled) {
        glowEnabled = enabled;
        if (!active) {
            return;
        }
        if (enabled) {
            startGlow();
        }
        if (metaReady) {
            pushMetadata(lastMetaTitle, lastMetaArtist, lastMetaAlbum,
                    metadataArtwork(lastMetaArtwork),
                    lastMetaDurationMs, lastMetaPositionMs);
        }
        Diag.log("glow", enabled
                ? "已恢复声音光晕，重新发送封面"
                : "已关闭声音光晕，仍发送歌名与作者");
    }

    private void startGlow() {
        if (glowController != null || appContext == null) {
            return;
        }
        GlowPublisher c = new GlowPublisher(appContext, new GlowPublisher.Sink() {
            @Override
            public void onMetadata(String title, String artist, String album,
                                   byte[] artworkJpeg, long durationMs, long positionMs) {
                onNowPlaying(title, artist, album, artworkJpeg, durationMs, positionMs);
            }

            @Override
            public void onProgress(long positionMs, long durationMs) {
                onNowPlayingProgress(positionMs, durationMs);
            }

            @Override
            public void onPlaybackState(int state) {
                if (state == PlaybackState.STATE_PAUSED
                        || state == PlaybackState.STATE_STOPPED) {
                    flushAudioForControl();
                }
            }
        });
        glowController = c;
        c.start();
        Diag.log("nowplaying", "系统播放器封面监控启动");
    }

    private void stopGlow() {
        GlowPublisher c = glowController;
        glowController = null;
        if (c != null) {
            c.stop();
            Diag.log("nowplaying", "系统播放器封面监控停止");
        }
    }

    private void onNowPlaying(String title, String artist, String album, byte[] artworkJpeg,
                              long durationMs, long positionMs) {
        metaReady = true;
        lastMetaTitle = title;
        lastMetaArtist = artist;
        lastMetaAlbum = album;
        lastMetaArtwork = artworkJpeg;
        lastMetaDurationMs = Math.max(0L, durationMs);
        lastMetaPositionMs = Math.max(0L, positionMs);
        pushMetadata(title, artist, album, metadataArtwork(artworkJpeg), durationMs, positionMs);
    }

    private void onNowPlayingProgress(long positionMs, long durationMs) {
        lastMetaDurationMs = Math.max(0L, durationMs);
        lastMetaPositionMs = Math.max(0L, positionMs);
        if (dlnaSource()) {
            return;
        }
        for (ReceiverSession s : sessions) {
            s.setProgress(positionMs, durationMs, true);
        }
    }

    private byte[] metadataArtwork(byte[] artworkJpeg) {
        return glowEnabled ? artworkJpeg : null;
    }

    public void pushDlnaProgress() {
        pushDlnaProgress(-1L);
    }

    public void pushDlnaProgress(long overridePositionMs) {
        if (!dlnaSource()) {
            return;
        }
        long duration = metaDurationMs();
        if (duration <= 0L) {
            return;
        }
        long position = overridePositionMs >= 0L ? overridePositionMs : metaPositionMs();
        boolean playing = DlnaBridge.playing();
        for (ReceiverSession s : sessions) {
            s.setProgress(position, duration, playing);
        }
    }

    private void pushMetadata(String title, String artist, String album, byte[] artworkJpeg,
                              long durationMs, long positionMs) {
        if (dlnaSource()) {
            durationMs = metaDurationMs();
            positionMs = metaPositionMs();
        }
        for (ReceiverSession s : sessions) {
            s.setMetadata(title, artist, album, artworkJpeg, durationMs, positionMs);
        }
    }

    private void applyVolumeMemory(List<DeviceScanner.Device> targets) {
        deviceVolumes.clear();
        volumeOffsets.clear();
        volumeRatios.clear();
        Context context = appContext;
        if (context == null || targets == null) {
            return;
        }
        SharedPreferences preferences = context.getSharedPreferences("shengqiong",
                Context.MODE_PRIVATE);
        if (!preferences.getBoolean(PREF_VOLUME_MEMORY, false)) {
            return;
        }
        int master = preferences.getInt(PREF_VOLUME_MEMORY_MASTER, -1);
        if (master >= 0) {
            volumePercent = Math.max(0, Math.min(100, master));
        }
        for (DeviceScanner.Device device : targets) {
            int stored = preferences.getInt(PREF_VOLUME_MEMORY_PREFIX + device.host, -1);
            if (stored < 0 && device.name != null) {
                stored = preferences.getInt(PREF_VOLUME_MEMORY_PREFIX + "name:" + device.name, -1);
            }
            int value = stored >= 0 ? Math.max(0, Math.min(100, stored)) : volumePercent;
            deviceVolumes.put(device.host, value);
            if (volumeLinkMode == VOLUME_LINK_OFFSET) {
                volumeOffsets.put(device.host, value - volumePercent);
            } else if (volumeLinkMode == VOLUME_LINK_RATIO) {
                volumeRatios.put(device.host,
                        volumePercent <= 0 ? 1f : value / (float) volumePercent);
            }
        }
        Diag.log("audio", "已恢复音量记忆: " + volumePercent + "%");
    }

    public void saveVolumeMemory() {
        Context context = appContext;
        if (context == null) {
            return;
        }
        SharedPreferences preferences = context.getSharedPreferences("shengqiong",
                Context.MODE_PRIVATE);
        if (!preferences.getBoolean(PREF_VOLUME_MEMORY, false)) {
            return;
        }
        SharedPreferences.Editor editor = preferences.edit()
                .putInt(PREF_VOLUME_MEMORY_MASTER, volumePercent);
        for (Map.Entry<String, Integer> entry : deviceVolumes.entrySet()) {
            String host = entry.getKey();
            Integer value = entry.getValue();
            if (host != null && value != null) {
                editor.putInt(PREF_VOLUME_MEMORY_PREFIX + host, value);
            }
        }
        for (ReceiverSession session : sessions) {
            Integer value = deviceVolumes.get(session.device.host);
            if (value != null && session.device.name != null) {
                editor.putInt(PREF_VOLUME_MEMORY_PREFIX + "name:" + session.device.name, value);
            }
        }
        editor.apply();
    }

    public void setInitialVolume(int percent) {
        initialVolume = percent;

        if (percent >= 0) {
            volumePercent = percent;
        }
    }

    public void setVolume(int percent) {
        int clamped = Math.max(0, Math.min(100, percent));
        int previous = volumePercent;
        volumePercent = clamped;
        if (volumeLinkMode == VOLUME_LINK_INDEPENDENT && sessions.size() > 1) {
            shiftDeviceVolumes(previous, clamped - previous);
        } else {
            for (ReceiverSession s : sessions) {
                int value = linkedVolume(s.device.host, clamped);
                deviceVolumes.put(s.device.host, value);
                s.setVolumePercent(value);
            }
        }
        saveVolumeMemory();
        CastingService.refreshVolumeNotification();
    }

    private void shiftDeviceVolumes(int previousMaster, int delta) {
        if (delta == 0) {
            return;
        }
        for (ReceiverSession s : sessions) {
            int current = deviceVolumes.getOrDefault(s.device.host, previousMaster);
            int value = Math.max(0, Math.min(100, current + delta));
            deviceVolumes.put(s.device.host, value);
            if (volumeLinkMode == VOLUME_LINK_OFFSET) {
                volumeOffsets.put(s.device.host, value - volumePercent);
            } else if (volumeLinkMode == VOLUME_LINK_RATIO) {
                volumeRatios.put(s.device.host,
                        volumePercent <= 0 ? 1f : value / (float) volumePercent);
            }
            s.setVolumePercent(value);
        }
    }

    public void setAllVolumes(int percent) {
        int clamped = Math.max(0, Math.min(100, percent));
        volumePercent = clamped;
        volumeOffsets.clear();
        volumeRatios.clear();
        for (ReceiverSession s : sessions) {
            deviceVolumes.put(s.device.host, clamped);
            volumeOffsets.put(s.device.host, 0);
            volumeRatios.put(s.device.host, 1f);
            s.setVolumePercent(clamped);
        }
        saveVolumeMemory();
        CastingService.refreshVolumeNotification();
        Diag.log("audio", "通知中心全部设备音量: " + clamped + "%");
    }

    public void setDeviceVolume(String host, int percent) {
        if (host == null || host.isEmpty()) {
            return;
        }
        int clamped = Math.max(0, Math.min(100, percent));
        deviceVolumes.put(host, clamped);
        if (volumeLinkMode == VOLUME_LINK_OFFSET) {
            volumeOffsets.put(host, clamped - volumePercent);
        } else if (volumeLinkMode == VOLUME_LINK_RATIO) {
            volumeRatios.put(host, volumePercent <= 0 ? 1f : clamped / (float) volumePercent);
        }
        for (ReceiverSession s : sessions) {
            if (host.equals(s.device.host)) {
                s.setVolumePercent(clamped);
            }
        }
        saveVolumeMemory();
        CastingService.refreshVolumeNotification();
    }

    public void adjustMasterVolumeFixed(int delta) {
        int step = Math.max(-100, Math.min(100, delta));
        if (step == 0) {
            return;
        }
        int old = volumePercent;
        int next = Math.max(0, Math.min(100, old + step));
        int applied = next - old;
        if (applied == 0) {
            CastingService.refreshVolumeNotification();
            return;
        }
        volumePercent = next;
        shiftDeviceVolumes(old, applied);
        saveVolumeMemory();
        CastingService.refreshVolumeNotification();
        Diag.log("audio", "通知中心主音量固定差值: " + applied + "%");
    }

    public int volumeLinkMode() {
        return volumeLinkMode;
    }

    public void setVolumeLinkMode(int mode) {
        int next = Math.max(VOLUME_LINK_SYNC, Math.min(VOLUME_LINK_INDEPENDENT, mode));
        volumeOffsets.clear();
        volumeRatios.clear();
        for (ReceiverSession s : sessions) {
            int current = deviceVolumes.getOrDefault(s.device.host, volumePercent);
            if (next == VOLUME_LINK_OFFSET) {
                volumeOffsets.put(s.device.host, current - volumePercent);
            } else if (next == VOLUME_LINK_RATIO) {
                volumeRatios.put(s.device.host,
                        volumePercent <= 0 ? 1f : current / (float) volumePercent);
            }
        }
        volumeLinkMode = next;
        Context context = appContext;
        if (context != null) {
            context.getSharedPreferences("shengqiong", Context.MODE_PRIVATE)
                    .edit().putInt(PREF_VOLUME_LINK_MODE, next).apply();
        }
        setVolume(volumePercent);
        Diag.log("audio", "主从音量模式: " + volumeLinkName(next));
    }

    public static String volumeLinkName(int mode) {
        if (mode == VOLUME_LINK_OFFSET) {
            return "固定差值";
        }
        if (mode == VOLUME_LINK_RATIO) {
            return "按比例";
        }
        if (mode == VOLUME_LINK_INDEPENDENT) {
            return "单独调整";
        }
        return "同步";
    }

    private int linkedVolume(String host, int master) {
        if (volumeLinkMode == VOLUME_LINK_INDEPENDENT) {
            if (sessions.size() <= 1) {
                return master;
            }
            return deviceVolumes.getOrDefault(host, master);
        }
        if (volumeLinkMode == VOLUME_LINK_OFFSET) {
            return Math.max(0, Math.min(100,
                    master + volumeOffsets.getOrDefault(host, 0)));
        }
        if (volumeLinkMode == VOLUME_LINK_RATIO) {
            float ratio = volumeRatios.getOrDefault(host, 1f);
            return Math.max(0, Math.min(100, Math.round(master * ratio)));
        }
        return master;
    }

    public int deviceVolumePercent(String host) {
        Integer value = host == null ? null : deviceVolumes.get(host);
        return value != null ? value : volumePercent;
    }

    public int rememberedMasterVolume(Context context) {
        if (context == null) {
            return -1;
        }
        SharedPreferences preferences = context.getSharedPreferences("shengqiong",
                Context.MODE_PRIVATE);
        if (!preferences.getBoolean(PREF_VOLUME_MEMORY, false)) {
            return -1;
        }
        int value = preferences.getInt(PREF_VOLUME_MEMORY_MASTER, -1);
        return value >= 0 ? Math.max(0, Math.min(100, value)) : -1;
    }

    public int rememberedDeviceVolume(Context context, String host, String name) {
        if (context == null) {
            return -1;
        }
        SharedPreferences preferences = context.getSharedPreferences("shengqiong",
                Context.MODE_PRIVATE);
        if (!preferences.getBoolean(PREF_VOLUME_MEMORY, false)) {
            return -1;
        }
        int value = host == null ? -1
                : preferences.getInt(PREF_VOLUME_MEMORY_PREFIX + host, -1);
        if (value < 0 && name != null) {
            value = preferences.getInt(PREF_VOLUME_MEMORY_PREFIX + "name:" + name, -1);
        }
        return value >= 0 ? Math.max(0, Math.min(100, value)) : -1;
    }

    public int volumePercent() {
        return volumePercent;
    }

    private int reportedMasterVolume() {
        int sum = 0;
        int count = 0;
        for (ReceiverSession s : sessions) {
            Integer value = deviceVolumes.get(s.device.host);
            if (value != null) {
                sum += value;
                count++;
            }
        }
        return count > 0 ? Math.round(sum / (float) count) : volumePercent;
    }

    public void focusDevice(String host) {
        focusedHost = host;
        for (ReceiverSession s : sessions) {
            s.setMuted(host != null && !host.equals(s.device.host));
        }
    }

    public void clearFocus() {
        focusDevice(null);
    }

    public String focusedHost() {
        return focusedHost;
    }

    private void notifyState(boolean active, String title, String sub) {
        Callback cb = callback;
        if (cb != null) {
            cb.onSessionState(active, title, sub);
        }
    }

    private void notifyEnded(String reason) {
        Callback cb = callback;
        if (cb != null) {
            cb.onSessionEnded(reason);
        }
    }

    private static final class StartRequest {
        final Context context;
        final List<DeviceScanner.Device> devices;
        final boolean internalAudio;
        final boolean rootAudio;
        final boolean shizukuAudio;
        final MediaProjection projection;
        final int latency;
        final int channelLayout;
        final int channelDelayMs;
        final boolean swapStereo;
        final boolean dlnaAudio;

        StartRequest(Context context, List<DeviceScanner.Device> devices,
                     boolean internalAudio, boolean rootAudio, boolean shizukuAudio,
                     MediaProjection projection, int latency,
                     int channelLayout, int channelDelayMs, boolean swapStereo,
                     boolean dlnaAudio) {
            this.context = context;
            this.devices = Collections.unmodifiableList(new ArrayList<>(devices));
            this.internalAudio = internalAudio;
            this.rootAudio = rootAudio;
            this.shizukuAudio = shizukuAudio;
            this.projection = projection;
            this.latency = latency;
            this.channelLayout = channelLayout;
            this.channelDelayMs = channelDelayMs;
            this.swapStereo = swapStereo;
            this.dlnaAudio = dlnaAudio;
        }
    }

}
