package com.shengqiong.glow;

import android.app.Activity;
import android.app.NotificationManager;
import android.content.ComponentName;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.shengqiong.glow.glass.GlassButton;
import com.shengqiong.glow.glass.GlassDialog;
import com.shengqiong.glow.glass.GlassToast;
import com.shengqiong.glow.glass.Haptics;
import com.shengqiong.glow.glass.LiquidGlassSeekBar;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

public final class PlayerPage {

    private final Activity activity;
    private final ViewGroup backdrop;
    private final View root;
    private final Handler main = new Handler(Looper.getMainLooper());

    private HomePodGlowView glow;
    private SquareFrameLayout stage;
    private LinearLayout placeholder;
    private ImageView volumeDown;
    private ImageView volumeUp;
    private TextView deviceName;
    private TextView state;
    private TextView title;
    private TextView artist;
    private TextView elapsed;
    private TextView total;
    private GlassButton play;
    private LiquidGlassSeekBar progress;

    private boolean userSeeking;
    private long metaBasePositionMs = -1L;
    private long metaBaseAtMs;
    private float shownProgress;
    private long lastElapsedAt;
    private long seekTargetMs = -1L;
    private long seekRequestedAtMs;
    private boolean lastSourcePlaying;
    private long lastDurationMs = -1L;
    private byte[] lastArtwork;
    private boolean deviceMini;
    private boolean askedNotificationAccess;
    private boolean shown;
    private int deviceLedCount = 37;
    private String deviceModel;

    private final Runnable refreshTask = new Runnable() {
        @Override
        public void run() {
            refresh();
            main.postDelayed(this, 700);
        }
    };

    private final Runnable progressTicker = new Runnable() {
        @Override
        public void run() {
            tickProgress();
            if (shown) {
                main.postDelayed(this, 16L);
            }
        }
    };

    public PlayerPage(Activity activity, View root, ViewGroup backdrop) {
        this.activity = activity;
        this.backdrop = backdrop;
        this.root = root;
        bind(root);
        wire();
        setDefaultGlow();
        glow.setLedCount(deviceLedCount);
        glow.setActive(CastCoordinator.get().isActive());
        stage.addOnLayoutChangeListener((v, left, top, right, bottom,
                                         oldLeft, oldTop, oldRight, oldBottom) ->
                stage.post(this::layoutStage));
        stage.post(this::layoutStage);
        placeholder.setOnClickListener(v -> openNotificationAccessSettings());
    }

    private void bind(View root) {
        glow = root.findViewById(R.id.control_art);
        stage = root.findViewById(R.id.control_homepod_stage);
        placeholder = root.findViewById(R.id.control_art_placeholder);
        volumeDown = root.findViewById(R.id.control_volume_down);
        volumeUp = root.findViewById(R.id.control_volume_up);
        deviceName = root.findViewById(R.id.control_device_name);
        state = root.findViewById(R.id.control_state);
        title = root.findViewById(R.id.control_title);
        artist = root.findViewById(R.id.control_artist);
        elapsed = root.findViewById(R.id.control_elapsed);
        total = root.findViewById(R.id.control_total);
        play = root.findViewById(R.id.control_play);
        progress = root.findViewById(R.id.control_progress);
        progress.setThumbless(false);
        progress.setHapticsEnabled(false);
        progress.setMax(10000);
        progress.setContentDescription("播放进度，可拖动跳转");
        progress.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(android.widget.SeekBar bar, int value, boolean fromUser) {
                if (!fromUser) {
                    return;
                }
                shownProgress = value;
                long durationMs = CastCoordinator.get().metaDurationMs();
                if (durationMs > 0L) {
                    elapsed.setText(formatTime(durationMs * value / 10000L, true));
                }
            }

            @Override
            public void onStartTrackingTouch(android.widget.SeekBar bar) {
                userSeeking = true;
                shownProgress = bar.getProgress();
            }

            @Override
            public void onStopTrackingTouch(android.widget.SeekBar bar) {
                CastCoordinator c = CastCoordinator.get();
                long durationMs = c.metaDurationMs();
                long targetMs = durationMs > 0L
                        ? Math.max(0L, Math.min(durationMs, durationMs * bar.getProgress() / 10000L))
                        : 0L;
                boolean ok = durationMs > 0L && c.seekSource(targetMs);
                userSeeking = false;
                if (!ok) {
                    showSourceControlUnavailable();
                    refresh();
                    return;
                }
                Haptics.tick(progress);
                long now = SystemClock.elapsedRealtime();
                seekTargetMs = targetMs;
                seekRequestedAtMs = now;
                metaBasePositionMs = targetMs;
                metaBaseAtMs = now;
                shownProgress = bar.getProgress();
                lastElapsedAt = 0L;
                elapsed.setText(formatTime(targetMs, true));
                total.setText(formatTime(durationMs, true));
                main.postDelayed(PlayerPage.this::refresh, 900L);
            }
        });

        int iconColor = activity.getColor(R.color.text);
        ensureIcon(root, R.id.control_more, R.drawable.ic_ellipsis, iconColor);
        ensureIcon(root, R.id.control_prev, R.drawable.ic_prev, iconColor);
        ensureIcon(root, R.id.control_play, R.drawable.ic_pause, iconColor);
        ensureIcon(root, R.id.control_next, R.drawable.ic_next, iconColor);
    }

    private void ensureIcon(View root, int id, int drawable, int tint) {
        View view = root.findViewById(id);
        if (view instanceof GlassButton) {
            GlassButton button = (GlassButton) view;
            button.setImageResource(drawable);
            button.setIconTint(tint);
        }
    }

    private void wire() {
        View more = findView(R.id.control_more);
        if (more != null) {
            more.setOnClickListener(v -> showControlInfo());
        }
        View prev = findView(R.id.control_prev);
        View next = findView(R.id.control_next);
        if (prev != null) {
            prev.setOnClickListener(v -> controlPrevious());
        }
        if (next != null) {
            next.setOnClickListener(v -> controlNext());
        }
        play.setOnClickListener(v -> controlPlayPause());
        volumeDown.setOnClickListener(v -> changeVolume(-5));
        volumeUp.setOnClickListener(v -> changeVolume(5));
    }

    private View findView(int id) {
        return root.findViewById(id);
    }

    public void onShown() {
        shown = true;
        if (stage != null) {
            stage.post(this::layoutStage);
        }
        refresh();
        main.removeCallbacks(refreshTask);
        main.postDelayed(refreshTask, 700);
        main.removeCallbacks(progressTicker);
        main.post(progressTicker);
        main.postDelayed(this::maybeAskNotificationAccess, 650);
    }

    public void onHidden() {
        shown = false;
        main.removeCallbacks(refreshTask);
        main.removeCallbacks(progressTicker);
    }

    public void release() {
        main.removeCallbacksAndMessages(null);
    }

    private void layoutStage() {
        if (stage == null || glow == null) {
            return;
        }
        int w = stage.getWidth();
        if (w <= 0) {
            return;
        }
        int screenSide = activity.getResources().getDisplayMetrics().widthPixels - dp(32);
        int maxSide = Math.min(dp(520), Math.max(dp(220), screenSide));
        if (w > maxSide) {
            ViewGroup.LayoutParams old = stage.getLayoutParams();
            if (old instanceof LinearLayout.LayoutParams) {
                LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) old;
                if (lp.width != maxSide) {
                    lp.width = maxSide;
                    lp.gravity = Gravity.CENTER_HORIZONTAL;
                    stage.setLayoutParams(lp);
                    stage.post(this::layoutStage);
                    return;
                }
            } else if (old != null
                    && (old.width != maxSide || old.height != maxSide)) {
                old.width = maxSide;
                old.height = maxSide;
                stage.setLayoutParams(old);
                stage.post(this::layoutStage);
                return;
            }
            w = maxSide;
        }
        int artSize = Math.round(w * 0.84f);
        FrameLayout.LayoutParams artLp =
                (FrameLayout.LayoutParams) glow.getLayoutParams();
        artLp.width = artSize;
        artLp.height = artSize;
        artLp.gravity = Gravity.CENTER;
        glow.setLayoutParams(artLp);

        int symbol = dp(48);
        int half = symbol / 2;
        float leftRatio = 0.27f;
        float rightRatio = 0.73f;
        FrameLayout.LayoutParams downLp =
                (FrameLayout.LayoutParams) volumeDown.getLayoutParams();
        downLp.width = symbol;
        downLp.height = symbol;
        downLp.gravity = Gravity.START | Gravity.CENTER_VERTICAL;
        downLp.leftMargin = Math.round(w * leftRatio) - half;
        downLp.rightMargin = 0;
        volumeDown.setLayoutParams(downLp);

        FrameLayout.LayoutParams upLp =
                (FrameLayout.LayoutParams) volumeUp.getLayoutParams();
        upLp.width = symbol;
        upLp.height = symbol;
        upLp.gravity = Gravity.END | Gravity.CENTER_VERTICAL;
        upLp.rightMargin = Math.round(w * (1f - rightRatio)) - half;
        upLp.leftMargin = 0;
        volumeUp.setLayoutParams(upLp);
    }

    public void refresh() {
        refreshDeviceProfile();
        CastCoordinator c = CastCoordinator.get();
        boolean active = c.isActive();
        boolean starting = c.isStarting();
        boolean dlnaOnly = !active && !starting && DlnaBridge.hasSource();
        boolean controlled = (active && !starting) || dlnaOnly;

        String target = c.targetName();
        if (target == null || target.trim().isEmpty()) {
            target = "HomePod";
        }
        String model = deviceModel == null || deviceModel.trim().isEmpty()
                ? (deviceMini ? "HomePod mini" : "HomePod") : deviceModel;
        boolean sourcePlaying = controlled && c.isSourcePlaying();
        String playState = dlnaOnly
                ? (c.hasSourceController() && !sourcePlaying ? "已暂停" : "播放中")
                : (active ? (c.hasSourceController() && !sourcePlaying ? "已暂停" : "播放中")
                : "已停止");
        deviceName.setText(dlnaOnly ? "响投 · DLNA" : target);
        state.setText(dlnaOnly
                ? "DLNA 接收 · " + playState
                : model + " · " + (starting ? "正在连接" : playState));
        play.setImageResource(sourcePlaying ? R.drawable.ic_pause : R.drawable.ic_play);
        play.setAlpha(controlled ? 1f : 0.55f);
        boolean canVolume = active && !starting;
        volumeDown.setAlpha(canVolume ? 1f : 0.45f);
        volumeUp.setAlpha(canVolume ? 1f : 0.45f);
        if (glow != null) {
            glow.setActive(controlled);
        }

        String t = clean(c.metaTitle());
        String a = clean(c.metaArtist());
        if (t == null) {
            t = dlnaOnly ? "DLNA 接收中" : "响投";
        }
        if (a == null) {
            a = dlnaOnly ? "来自音乐 App 的投送" : "声音光晕 · 等待歌曲信息";
        }
        title.setText(t);
        artist.setText(a);

        byte[] artwork = c.metaArtwork();
        if (!Arrays.equals(artwork, lastArtwork)) {
            lastArtwork = artwork;
            applyArtwork(artwork);
        }

        long durationMs = c.metaDurationMs();
        boolean timeKnown = durationMs > 0L;
        boolean canSeek = timeKnown && controlled && c.hasSourceController();
        progress.setEnabled(canSeek);
        progress.setAlpha(canSeek ? 1f : 0.45f);
        total.setText(formatTime(durationMs, timeKnown));

        long now = SystemClock.elapsedRealtime();
        long positionMs = c.metaPositionMs();
        long predictedMs = metaBasePositionMs >= 0L
                ? metaBasePositionMs + (lastSourcePlaying ? now - metaBaseAtMs : 0L)
                : positionMs;
        if (seekTargetMs >= 0L) {
            if (Math.abs(positionMs - seekTargetMs) < 1200L
                    || now - seekRequestedAtMs > 3000L) {
                seekTargetMs = -1L;
                metaBasePositionMs = positionMs;
                metaBaseAtMs = now;
            }
        } else if (metaBasePositionMs < 0L
                || durationMs != lastDurationMs
                || (!sourcePlaying && Math.abs(positionMs - metaBasePositionMs) > 500L)
                || Math.abs(positionMs - predictedMs) > 1500L) {

            metaBasePositionMs = positionMs;
            metaBaseAtMs = now;
        }
        lastDurationMs = durationMs;
        if (!timeKnown) {
            elapsed.setText("--:--");
            shownProgress = 0f;
            progress.setProgress(0);
            seekTargetMs = -1L;
        } else if (!userSeeking && !shown) {
            elapsed.setText(formatTime(positionMs, true));
            shownProgress = Math.min(10000f,
                    Math.max(0f, positionMs * 10000f / durationMs));
            progress.setProgress(Math.round(shownProgress));
        }
    }

    private void tickProgress() {
        if (!shown || userSeeking || progress == null || !progress.isEnabled()) {
            return;
        }
        CastCoordinator c = CastCoordinator.get();
        long durationMs = c.metaDurationMs();
        if (durationMs <= 0L) {
            return;
        }
        long now = SystemClock.elapsedRealtime();
        long metaPositionMs = c.metaPositionMs();
        if (c.isDlnaProgress() && seekTargetMs < 0L) {
            long value = Math.max(0L, Math.min(durationMs, metaPositionMs));
            shownProgress = value * 10000f / durationMs;
            progress.setProgress(Math.round(shownProgress));
            if (now - lastElapsedAt >= 250L) {
                lastElapsedAt = now;
                elapsed.setText(formatTime(value, true));
                total.setText(formatTime(durationMs, true));
            }
            return;
        }
        boolean sourcePlaying = c.isSourcePlaying();
        if (sourcePlaying != lastSourcePlaying) {

            metaBasePositionMs = metaPositionMs;
            metaBaseAtMs = now;
            lastSourcePlaying = sourcePlaying;
        }
        if (seekTargetMs >= 0L) {
            if (Math.abs(metaPositionMs - seekTargetMs) < 1200L
                    || now - seekRequestedAtMs > 3000L) {
                seekTargetMs = -1L;
                metaBasePositionMs = metaPositionMs;
                metaBaseAtMs = now;
            }
        }
        long targetMs;
        if (seekTargetMs >= 0L) {
            targetMs = seekTargetMs;
        } else {
            targetMs = metaBasePositionMs;
            if (sourcePlaying) {
                targetMs += now - metaBaseAtMs;
            }
        }
        targetMs = Math.max(0L, Math.min(durationMs, targetMs));
        float targetProgress = targetMs * 10000f / durationMs;

        shownProgress = targetProgress;
        progress.setProgress(Math.round(shownProgress));
        if (now - lastElapsedAt >= 250L) {
            lastElapsedAt = now;
            elapsed.setText(formatTime(targetMs, true));
        }
    }

    private void refreshDeviceProfile() {
        List<DeviceScanner.Device> active = CastCoordinator.get().activeDevices();
        if (active.isEmpty()) {
            return;
        }
        DeviceScanner.Device first = active.get(0);
        boolean allMini = true;
        int maxLedCount = 19;
        for (DeviceScanner.Device device : active) {
            allMini = allMini && device.isHomePodMini();
            maxLedCount = Math.max(maxLedCount, device.ledCount());
        }
        String nextModel = first.displayModel();
        boolean changed = false;
        if (!sameModel(deviceModel, nextModel)) {
            deviceModel = nextModel;
            changed = true;
        }
        if (deviceMini != allMini) {
            deviceMini = allMini;
            changed = true;
        }
        if (deviceLedCount != maxLedCount) {
            deviceLedCount = maxLedCount;
            changed = true;
        }
        if (changed && glow != null) {
            glow.setLedCount(deviceLedCount);
            if (stage != null) {
                stage.post(this::layoutStage);
            }
        }
    }

    private static boolean sameModel(String a, String b) {
        if (a == null) {
            return b == null;
        }
        return a.equals(b);
    }

    private void setDefaultGlow() {
        if (glow != null) {
            glow.setPalette(0xFFE5E5EE, 0xFFFFFFFF, 0xFF62626E,
                    0xFFBFC0D1, 0xFFFFFFFF);
        }
    }

    private void applyArtwork(byte[] jpeg) {
        if (jpeg == null || jpeg.length == 0) {
            setDefaultGlow();
            glow.setArtwork(null);
            glow.setVisibility(View.VISIBLE);
            placeholder.setVisibility(View.VISIBLE);
            return;
        }
        Bitmap bitmap = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.length);
        if (bitmap == null) {
            return;
        }
        ArtworkPalette.Colors colors = ArtworkPalette.from(bitmap);
        glow.setPalette(colors.base, colors.accent, colors.deep,
                colors.secondary, colors.highlight);
        glow.setArtwork(bitmap);
        bitmap.recycle();
        glow.setVisibility(View.VISIBLE);
        placeholder.setVisibility(View.GONE);
    }

    private static String formatTime(long millis, boolean known) {
        if (!known || millis < 0L) {
            return "--:--";
        }
        long seconds = millis / 1000L;
        long hours = seconds / 3600L;
        long minutes = (seconds % 3600L) / 60L;
        long secs = seconds % 60L;
        if (hours > 0L) {
            return String.format(Locale.ROOT, "%d:%02d:%02d", hours, minutes, secs);
        }
        return String.format(Locale.ROOT, "%d:%02d", minutes, secs);
    }

    private static String clean(String value) {
        if (value == null) {
            return null;
        }
        String s = value.trim();
        return s.isEmpty() ? null : s;
    }

    private void changeVolume(int delta) {
        CastCoordinator c = CastCoordinator.get();
        if (!c.isActive() || c.isStarting()) {
            return;
        }
        int current = c.volumePercent();
        if (current < 0) {
            current = 70;
        }
        int next = Math.max(0, Math.min(100, current + delta));
        c.setVolume(next);
        Haptics.tick(volumeUp);
    }

    private boolean hasNotificationAccess() {
        NotificationManager nm =
                (NotificationManager) activity.getSystemService(android.content.Context.NOTIFICATION_SERVICE);
        return nm != null && nm.isNotificationListenerAccessGranted(
                new ComponentName(activity, NowPlayingListener.class));
    }

    private void maybeAskNotificationAccess() {
        if (!shown || askedNotificationAccess || hasNotificationAccess()
                || activity.isFinishing()) {
            return;
        }
        askedNotificationAccess = true;
        new GlassDialog.Builder(activity, backdrop)
                .title("读取系统播放器封面")
                .message("播放器页需要「通知使用权」才能读取 Android 原生播放器的"
                        + "当前歌曲、歌手和专辑封面。\n\n"
                        + "不会保存或上传通知内容；不授权时只显示占位文字。")
                .positive("去授权", this::openNotificationAccessSettings)
                .negative("暂不", null)
                .show();
    }

    private void openNotificationAccessSettings() {
        try {
            activity.startActivity(new Intent(
                    android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));
            GlassToast.show(activity,
                    "打开「响投读取当前播放封面」后再回到播放页", false);
        } catch (Exception e) {
            GlassToast.show(activity, "请在系统设置里手动打开通知使用权", true);
        }
    }

    private void controlPrevious() {
        CastCoordinator c = CastCoordinator.get();
        if (!c.skipToPrevious()) {
            showSourceControlUnavailable();
            return;
        }
        Haptics.tick(findView(R.id.control_prev));
        main.postDelayed(this::refresh, 300);
    }

    private void controlNext() {
        CastCoordinator c = CastCoordinator.get();
        if (!c.skipToNext()) {
            showSourceControlUnavailable();
            return;
        }
        Haptics.tick(findView(R.id.control_next));
        main.postDelayed(this::refresh, 300);
    }

    private void controlPlayPause() {
        CastCoordinator c = CastCoordinator.get();
        if (!c.togglePlayPause()) {
            showSourceControlUnavailable();
            return;
        }
        Haptics.tick(play);
        play.setImageResource(c.isSourcePlaying() ? R.drawable.ic_pause : R.drawable.ic_play);
        main.postDelayed(this::refresh, 300);
    }

    private void showSourceControlUnavailable() {
        if (!hasNotificationAccess()) {
            GlassToast.show(activity,
                    "控制播放需要「通知使用权」，请先授权再播放", true);
        } else {
            GlassToast.show(activity,
                    "未找到可控制的系统播放器，请先在音乐 App 播放一首歌", true);
        }
    }

    private void showControlInfo() {
        new GlassDialog.Builder(activity, backdrop)
                .title("播放页")
                .message("歌名、歌手和封面来自 Android 当前播放器；播放控制直接发送给当前播放器。")
                .positive("关闭", null)
                .show();
    }

    private int dp(float value) {
        return Math.round(value * activity.getResources().getDisplayMetrics().density);
    }
}
