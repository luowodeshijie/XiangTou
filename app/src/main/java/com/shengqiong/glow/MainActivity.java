package com.shengqiong.glow;

import com.shengqiong.glow.airplay.ProtocolLog;
import com.shengqiong.glow.glass.GlassBinder;
import com.shengqiong.glow.glass.GlassButton;
import com.shengqiong.glow.glass.GlassCard;
import com.shengqiong.glow.glass.LiquidSegmentedControl;
import com.shengqiong.glow.glass.GlassDialog;
import com.shengqiong.glow.glass.GlassToast;
import com.shengqiong.glow.glass.GlassSwitch;
import com.shengqiong.glow.glass.JellyPress;
import com.shengqiong.glow.glass.LiquidTabBar;
import com.shengqiong.glow.glass.SpringInterpolator;

import android.Manifest;
import android.animation.ValueAnimator;
import android.app.NotificationManager;
import android.app.StatusBarManager;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.RenderEffect;
import android.graphics.drawable.Icon;
import android.graphics.drawable.GradientDrawable;
import android.graphics.Shader;
import android.media.projection.MediaProjectionManager;
import android.net.Uri;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.provider.Settings;
import android.service.quicksettings.TileService;
import android.text.InputType;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.CompoundButton;
import android.widget.CheckBox;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import rikka.shizuku.Shizuku;

public class MainActivity extends ThemedActivity implements CastCoordinator.Callback {

    public static final String ACTION_CONNECT_LAST = "com.shengqiong.glow.oss.action.CONNECT_LAST";
    public static final String ACTION_OPEN_PLAYER = "com.shengqiong.glow.oss.action.OPEN_PLAYER";

    private static final String PREF_DLNA_MODE = "dlna_mode_enabled";
    private static final int REQ_PERMS = 1001;
    private static final int REQ_PROJECTION = 1002;
    private static final int REQ_SHIZUKU = 1003;
    private static final int REQ_NOTIFICATION = 1004;
    private Runnable pendingNotificationAction;
    private Runnable pendingNotificationDenied;
    private static final String PREF_LAST_SELECTED_HOSTS = "last_selected_hosts";
    private static final String PREF_STEREO_RECOMMEND_ANSWERED = "stereo_recommend_answered";
    private static final String PREF_STEREO_AUTO_KEEP = "stereo_auto_keep";
    private static final String PREF_INDEPENDENT_CAST = "independent_cast_enabled";
    private static final String PREF_STEREO_KEEP_PAIR = "stereo_pair_keep";
    private static final String PREF_HOME_STEREO_PAIR_KNOWN = "home_stereo_pair_known";
    private static final String PREF_HOME_PAIR_SPLIT = "home_pair_split";
    private static final String PREF_FIRST_RUN_GUIDE = "first_run_guide_shown_v1";
    private static final int PAGE_PLAYER = 0;
    private static final int PAGE_HOME = 1;
    private static final int PAGE_AUDIO = 2;
    private static final int PAGE_SETTINGS = 3;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable dlnaTick = new Runnable() {
        @Override
        public void run() {
            if (!dlnaMode || isFinishing()) {
                return;
            }
            if (!DlnaBridge.isRunning()) {
                DlnaIdleService.ensureStarted(MainActivity.this);
            }
            refreshDlnaHint();
            main.postDelayed(this, 1500L);
        }
    };
    private final Map<String, DeviceScanner.Device> devices = new LinkedHashMap<>();
    private final StringBuilder logBuffer = new StringBuilder();

    private DeviceScanner discovery;
    private DeviceScanner airplayDiscovery;
    private WifiManager.MulticastLock multicastLock;

    private GridLayout deviceList;
    private ViewGroup glassBackdrop;
    private TextView deviceEmpty;
    private GlassCard stereoPairCard;
    private ImageView stereoPairIcon;
    private TextView stereoPairTitle;
    private TextView stereoPairInfo;
    private TextView stereoPairHint;
    private GlassSwitch chkIndependentCast;
    private boolean syncingIndependent;
    private TextView btnCast;
    private GlassCard castCard;
    private ImageView castIcon;
    private CompoundButton chkStereo;
    private CompoundButton chkStereoPairKeep;
    private CompoundButton chkPanorama;
    private boolean syncingLayout;
    private boolean syncingStereoKeep;
    private String homeStereoPairAnsweredKey;
    private CompoundButton chkGlow;
    private ScrollView homeScroll;
    private SharedPreferences prefs;
    private TextView statusMain;
    private View statusDot;
    private View statusSpin;
    private ViewGroup contentLayer;
    private boolean tabGlassRefreshPosted;
    private LiquidSegmentedControl sourceControl;
    private TextView sourceLabel;
    private GlassSwitch dlnaSwitch;
    private TextView dlnaHint;
    private TextView dlnaDisconnect;
    private boolean dlnaSourcePrompted;
    private boolean dlnaPromptPending;
    private boolean resumed;
    private boolean dlnaMode;
    private boolean syncingDlna;
    private View accessibilityBlock;
    private GlassSwitch accessibilitySwitch;
    private TextView accessibilityHint;
    private boolean syncingAccessibility;
    private LiquidTabBar bottomNav;
    private FrameLayout pageContainer;
    private View playerPageView;
    private View audioPageView;
    private View settingsPageView;
    private PlayerPage playerPage;
    private AudioPage audioPage;
    private SettingsPage settingsPage;
    private int currentPage = PAGE_HOME;
    private int pageTransitionGeneration;
    private ValueAnimator pageBlurAnimator;
    private boolean syncingGlow;
    private LinearLayout logPanel;
    private TextView logText;
    private ScrollView logScroll;

    private int sourceMode;
    private boolean shizukuPermissionChecking;
    private Shizuku.OnRequestPermissionResultListener shizukuPermissionListener;
    private boolean rootPermissionChecking;
    private boolean rootPermissionGranted;
    private String rootPermissionError;
    private boolean casting;
    private List<DeviceScanner.Device> pendingDevices;
    private boolean passwordPromptShowing;
    private boolean pinPromptShowing;
    private String pinPromptHost = "";
    private boolean pairingBackoffShowing;
    private volatile boolean passwordRequiredPending;
    private Runnable pendingAction;
    private final java.util.Set<String> selected = new java.util.LinkedHashSet<>();
    private final java.util.List<String> restoredHosts = new ArrayList<>();

    private final Diag.Listener diagListener = line -> main.post(() -> appendLog(line));
    private boolean appStarted;
    private boolean privacyDialogShowing;
    private boolean languageSetupShowing;
    private boolean autoConnectLast;
    private boolean openPlayerFromTile;
    private int volumeKeyConsumedCode;
    private long lastVolumeKeyAt;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        getWindow().setStatusBarColor(Color.TRANSPARENT);
        int uiFlags = View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN;
        if (!ThemeMode.isDark(this)) {
            uiFlags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
                    | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        }
        getWindow().getDecorView().setSystemUiVisibility(uiFlags);
        openPlayerFromTile = TileService.ACTION_QS_TILE_PREFERENCES.equals(
                getIntent().getAction())
                || ACTION_OPEN_PLAYER.equals(getIntent().getAction());
        if (openPlayerFromTile) {
            getIntent().setAction(null);
        }
        autoConnectLast = ACTION_CONNECT_LAST.equals(getIntent().getAction());
        if (autoConnectLast) {
            getIntent().setAction(null);
        }
        setContentView(R.layout.activity_main);
        glassBackdrop = findViewById(R.id.glass_backdrop);

        glassBackdrop.post(() -> GlassBinder.bindAll(findViewById(android.R.id.content), glassBackdrop));
        bindViews();
        restoreSelectionState(savedInstanceState);
        setupPages(savedInstanceState != null);
        setupListeners();
        if (openPlayerFromTile && ComplianceConfig.hasPrivacyConsent(this)) {
            openPlayerFromTile = false;
            showPage(PAGE_PLAYER, false);
        }

        maybeShowLanguageSetup(this::showPrivacyOrStart);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (intent != null && (TileService.ACTION_QS_TILE_PREFERENCES.equals(intent.getAction())
                || ACTION_OPEN_PLAYER.equals(intent.getAction()))) {
            intent.setAction(null);
            openPlayerFromTile = false;
            if (pageContainer == null) {
                openPlayerFromTile = true;
            } else {
                showPage(PAGE_PLAYER);
            }
            return;
        }
        if (intent != null && ACTION_CONNECT_LAST.equals(intent.getAction())) {
            intent.setAction(null);
            autoConnectLast = true;
            if (appStarted) {
                maybeAutoConnectFromTile();
            }
        }
    }

    private void maybeAutoConnectFromTile() {
        if (!autoConnectLast || casting || selected.isEmpty() || restoredHosts.isEmpty()) {
            return;
        }
        for (String host : restoredHosts) {
            boolean found = false;
            for (String key : selected) {
                DeviceScanner.Device d = devices.get(key);
                if (d != null && host.equals(d.host)) {
                    found = true;
                    break;
                }
            }
            if (!found) {
                return;
            }
        }
        autoConnectLast = false;
        connectSelected();
    }

    private void maybeShowLanguageSetup(Runnable after) {
        if (prefs == null || prefs.getBoolean(AppLanguage.PREF_LANGUAGE_SETUP, false)) {
            after.run();
            return;
        }
        if (languageSetupShowing || isFinishing() || isDestroyed()) {
            return;
        }
        languageSetupShowing = true;
        int current = AppLanguage.get(this);
        new GlassDialog.Builder(this, glassBackdrop)
                .title("选择语言")
                .message("首次使用请选择应用语言，之后可在「设置」→「语言」中修改。\n\n"
                        + "Choose your language. You can change it later in Settings.")
                .items(new String[]{"简体中文", "English", "跟随系统"}, which -> {
                    languageSetupShowing = false;
                    int next = which == 1 ? AppLanguage.ENGLISH
                            : which == 2 ? AppLanguage.SYSTEM : AppLanguage.CHINESE;
                    AppLanguage.set(this, next);
                    CastWidgetProvider.refresh(this);
                    if (next == current) {
                        after.run();
                    } else {
                        recreate();
                    }
                })
                .cancelable(false)
                .show();
    }

    private void showPrivacyOrStart() {
        if (ComplianceConfig.hasPrivacyConsent(this)) {
            startApp();
        } else {
            main.post(this::showPrivacyConsent);
        }
    }

    private void showPrivacyConsent() {
        if (privacyDialogShowing || isFinishing() || isDestroyed()) {
            return;
        }
        privacyDialogShowing = true;

        LinearLayout links = new LinearLayout(this);
        links.setOrientation(LinearLayout.VERTICAL);
        TextView privacyLink = new TextView(this);
        privacyLink.setText("查看《隐私政策》");
        privacyLink.setTextSize(14);
        privacyLink.setTextColor(getColor(R.color.accent));
        privacyLink.setPadding(0, dp(6), 0, dp(6));
        privacyLink.setOnClickListener(v -> startActivity(LegalTextActivity.intent(
                this, "隐私政策", ComplianceConfig.PRIVACY_ASSET)));
        links.addView(privacyLink);
        TextView dataLink = new TextView(this);
        dataLink.setText("查看《个人信息清单》");
        dataLink.setTextSize(14);
        dataLink.setTextColor(getColor(R.color.accent));
        dataLink.setPadding(0, dp(6), 0, 0);
        dataLink.setOnClickListener(v -> startActivity(LegalTextActivity.intent(
                this, "个人信息清单", ComplianceConfig.DATA_ASSET)));
        links.addView(dataLink);
        TextView termsLink = new TextView(this);
        termsLink.setText("查看《用户协议》");
        termsLink.setTextSize(14);
        termsLink.setTextColor(getColor(R.color.accent));
        termsLink.setPadding(0, dp(6), 0, 0);
        termsLink.setOnClickListener(v -> startActivity(LegalTextActivity.intent(
                this, "用户协议", ComplianceConfig.TERMS_ASSET)));
        links.addView(termsLink);

        new GlassDialog.Builder(this, glassBackdrop)
                .title("隐私政策")
                .message("响投是本地局域网音频投送工具。\n\n"
                        + "为发现设备、投送音频和显示声音光晕，应用会在你使用对应功能时"
                        + "处理 Wi-Fi 与局域网设备信息、音频和当前媒体信息。"
                        + "音频不会上传服务器，运行日志默认关闭。\n\n"
                        + "设置页的检查更新会访问 GitHub 获取公开版本信息，并传输 IP 地址和当前版本号。\n\n"
                        + "请阅读《隐私政策》和《用户协议》，同意后继续。")
                .content(links)
                .positive("同意并继续", () -> {
                    privacyDialogShowing = false;
                    ComplianceConfig.markPrivacyConsent(this);
                    startApp();
                })
                .negative("不同意并退出", () -> {
                    privacyDialogShowing = false;
                    finishAffinity();
                })
                .cancelable(false)
                .show();
    }

    private void startApp() {
        if (appStarted) {
            return;
        }
        appStarted = true;
        boolean logEnabled = prefs.getBoolean("runtime_log_enabled", false);
        Diag.setEnabled(logEnabled);
        ProtocolLog.setEnabled(logEnabled);
        Diag.addListener(diagListener);
        for (String line : Diag.dump().split("\n")) {
            appendLog(line);
        }

        acquireMulticastLock();
        updateSourceUi();
        CastCoordinator.get().setCallback(this);
        refreshState();
        setupDiscovery();
        if (settingsPage != null) {
            settingsPage.refresh();
        }
        main.postDelayed(this::maybeShowFirstRunGuide, 700);
        main.postDelayed(this::maybeAutoConnectFromTile, 900);
        if (openPlayerFromTile) {
            openPlayerFromTile = false;
            showPage(PAGE_PLAYER);
        }
    }

    private void checkForUpdates() {
        UpdateCenter.checkManual(this, glassBackdrop, this::onUpdateResult);
    }

    private void onUpdateResult(UpdateChecker.Result ignored) {
        if (settingsPage != null) {
            settingsPage.refreshUpdateStatus();
        }
    }

    private void setupDiscovery() {
        discovery = new DeviceScanner(this, new DeviceScanner.Callback() {
            @Override
            public void onDevice(DeviceScanner.Device device) {
                main.post(() -> addDevice(device));
            }

            @Override
            public void onScanning(boolean scanning) {
                main.post(() -> {
                    statusSpin.setVisibility(scanning && !casting ? View.VISIBLE : View.GONE);
                    if (scanning && !casting) {
                        deviceEmpty.setText("正在查找设备…");
                    }
                });
            }

            @Override
            public void onError(String message) {
                main.post(() -> {
                    Diag.log("ui", message);
                    GlassToast.show(MainActivity.this, message, true);
                });
            }
        });
        discovery.start();

        airplayDiscovery = new DeviceScanner(this, deviceCallback, "_airplay._tcp");
        airplayDiscovery.start();

        main.postDelayed(() -> {
            if (devices.isEmpty()) {
                deviceEmpty.setText("未发现设备。请检查 Wi-Fi，或手动添加 IP。");
            }
        }, 9000);
    }

    private void ensureIcon(int id, int drawable, int tint) {
        View view = findViewById(id);
        if (view instanceof GlassButton) {
            GlassButton button = (GlassButton) view;
            button.setImageResource(drawable);
            button.setIconTint(tint);
        }
    }

    private void bindViews() {
        deviceList = findViewById(R.id.device_list);
        deviceEmpty = findViewById(R.id.device_empty);
        stereoPairCard = findViewById(R.id.stereo_pair_card);
        stereoPairIcon = findViewById(R.id.stereo_pair_icon);
        stereoPairTitle = findViewById(R.id.stereo_pair_title);
        stereoPairInfo = findViewById(R.id.stereo_pair_info);
        stereoPairHint = findViewById(R.id.stereo_pair_hint);
        if (stereoPairCard != null) {
            stereoPairCard.bind(glassBackdrop);
            stereoPairCard.setGlassRadiusDp(22f);
            stereoPairCard.setGlassTint(0xFFFFFFFF,
                    ThemeMode.isDark(this) ? 0.075f : 0.040f);
            stereoPairCard.setOnClickListener(v -> {
                if (isHomeStereoPairSelected(knownHomeStereoPair())) {
                    showAudioPage();
                } else {
                    toggleHomeStereoPair();
                }
            });
            stereoPairCard.setLongClickable(true);
            stereoPairCard.setOnLongClickListener(v -> {
                splitStereoPair();
                return true;
            });
            if (stereoPairHint != null) {
                stereoPairHint.setOnClickListener(v -> toggleHomeStereoPair());
            }
        }
        btnCast = findViewById(R.id.btn_cast);
        castCard = findViewById(R.id.cast_card);
        castIcon = findViewById(R.id.cast_icon);
        prefs = getSharedPreferences("shengqiong", MODE_PRIVATE);
        FirstRunDefaults.apply(prefs);
        shizukuPermissionListener = this::onShizukuPermissionResult;
        try {
            Shizuku.addRequestPermissionResultListener(shizukuPermissionListener);
        } catch (Throwable e) {
            Diag.log("shizuku", "注册 Shizuku 权限回调失败: " + e.getMessage());
        }
        sourceMode = uiSourceMode(SourceMode.load(this));
        dlnaMode = prefs.getBoolean(PREF_DLNA_MODE, false);
        if (dlnaMode) {
            DlnaIdleService.ensureStarted(this);
        }
        rootPermissionGranted = prefs.getBoolean("root_ever_granted", false);
        restoredHosts.clear();
        String savedHosts = prefs.getString(PREF_LAST_SELECTED_HOSTS, "");
        if (savedHosts != null) {
            for (String host : savedHosts.split("\n")) {
                String value = host.trim();
                if (!value.isEmpty() && !restoredHosts.contains(value)) {
                    restoredHosts.add(value);
                }
            }
        }
        restoreSelectionFromLastCast();
        chkStereo = findViewById(R.id.chk_stereo);
        chkStereoPairKeep = findViewById(R.id.chk_stereo_pair_keep);
        chkPanorama = findViewById(R.id.chk_panorama);
        chkGlow = findViewById(R.id.chk_glow);
        chkIndependentCast = findViewById(R.id.chk_independent_cast);
        contentLayer = findViewById(R.id.content_layer);
        homeScroll = findViewById(R.id.home_scroll);

        syncingIndependent = true;
        chkIndependentCast.setChecked(isIndependentCasting());
        syncingIndependent = false;
        chkIndependentCast.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (syncingIndependent) {
                return;
            }
            if (isChecked) {
                syncingIndependent = true;
                chkIndependentCast.setChecked(false);
                syncingIndependent = false;
                showIndependentCastPrompt();
            } else {
                setIndependentCasting(false);
            }
        });

        boolean glowPref = prefs.getBoolean("glow_enabled", true);
        chkGlow.setChecked(glowPref);
        chkGlow.setEnabled(true);
        chkGlow.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (!syncingGlow) {
                onGlowToggled(isChecked);
            }
        });
        statusMain = findViewById(R.id.status_main);
        statusDot = findViewById(R.id.status_dot);
        statusSpin = findViewById(R.id.status_spin);
        sourceControl = findViewById(R.id.source_control);
        sourceLabel = findViewById(R.id.source_label);
        sourceControl.setItems("内部音频", "麦克风", "Shizuku", "Root");
        dlnaSwitch = findViewById(R.id.switch_dlna);
        dlnaHint = findViewById(R.id.dlna_hint);
        dlnaDisconnect = findViewById(R.id.dlna_disconnect);
        if (dlnaDisconnect != null) {
            dlnaDisconnect.setOnClickListener(v -> {
                if (casting) {
                    stopCasting();
                }
                DlnaBridge.disconnect();
                refreshDlnaHint();
                GlassToast.show(this, "已断开 DLNA 连接", false);
            });
        }
        if (dlnaSwitch != null) {
            dlnaSwitch.setOnCheckedChangeListener((buttonView, isChecked) -> {
                if (!syncingDlna) {
                    onDlnaSwitchChanged(isChecked);
                }
            });
        }
        if (dlnaHint != null) {
            dlnaHint.setOnLongClickListener(view -> {
                String info = CastCoordinator.get().dlnaInfo();
                GlassToast.show(this, info.isEmpty()
                        ? "DLNA 尚未启动：先选择 HomePod 并点开始投送" : info, true);
                return true;
            });
        }
        accessibilityBlock = findViewById(R.id.accessibility_block);
        accessibilitySwitch = findViewById(R.id.switch_auto_cast);
        accessibilityHint = findViewById(R.id.accessibility_hint);
        if (accessibilitySwitch != null) {
            accessibilitySwitch.setOnCheckedChangeListener((buttonView, isChecked) -> {
                if (!syncingAccessibility) {
                    onAccessibilitySwitchChanged(isChecked);
                }
            });
        }
        bottomNav = findViewById(R.id.bottom_nav);
        bottomNav.setGlassRadiusDp(32f);

        bottomNav.setGlassTint(0xFFFFFFFF, ThemeMode.isDark(this) ? 0.085f : 0.022f);
        bottomNav.setGlassDim(ThemeMode.isDark(this) ? 0.000f : 0.010f);
        bottomNav.setGlassBlurDp(ThemeMode.isDark(this) ? 9f : 8f);
        bottomNav.setGlassRefractionDp(26f, ThemeMode.isDark(this) ? -82f : -88f);
        bottomNav.setGlassDispersion(ThemeMode.isDark(this) ? 0.16f : 0.19f);
        int navWidth = Math.min(dp(360),
                getResources().getDisplayMetrics().widthPixels - dp(24));
        bottomNav.getLayoutParams().width = navWidth;
        bottomNav.setTabs(Arrays.asList(
                new LiquidTabBar.Tab(R.drawable.ic_play, "播放"),
                new LiquidTabBar.Tab(R.drawable.ic_homepod_pair, "HomePod"),
                new LiquidTabBar.Tab(R.drawable.ic_speaker, "音频"),
                new LiquidTabBar.Tab(R.drawable.ic_gear, "设置")));

        if (contentLayer != null) {
            bottomNav.bind(contentLayer);
            contentLayer.getViewTreeObserver().addOnScrollChangedListener(
                    this::scheduleTabGlassRefresh);
        }
        logPanel = findViewById(R.id.log_panel);
        logText = findViewById(R.id.log_text);
        logScroll = findViewById(R.id.log_scroll);
        pageContainer = findViewById(R.id.page_container);
        playerPageView = findViewById(R.id.player_page);
        audioPageView = findViewById(R.id.audio_page);
        settingsPageView = findViewById(R.id.settings_page);

        int iconColor = getColor(R.color.text);
        ensureIcon(R.id.btn_add, R.drawable.ic_plus, iconColor);
        ensureIcon(R.id.btn_scan, R.drawable.ic_refresh, getColor(R.color.text_secondary));
        updateDlnaUi();
    }

    private void restoreSelectionState(Bundle state) {
        if (state == null) {
            return;
        }
        ArrayList<String> keys = state.getStringArrayList("selected_device_keys");
        if (keys != null) {
            selected.clear();
            selected.addAll(keys);
        }
        int savedSource = state.getInt("source_mode", -1);
        if (savedSource >= 0) {
            sourceMode = uiSourceMode(SourceMode.clamp(savedSource));
        }
    }

    private void restoreSelectionFromLastCast() {
        if (restoredHosts.isEmpty()) {
            return;
        }
        for (DeviceScanner.Device device : LastCastStore.load(this)) {
            if (device != null && device.host != null
                    && restoredHosts.contains(device.host)) {
                selected.add(device.host + ":" + device.port);
            }
        }
    }

    private void restoreSelectionForDevice(DeviceScanner.Device device, String key) {
        if (device == null || key == null || !restoredHosts.contains(device.host)) {
            return;
        }
        String prefix = device.host + ":";
        for (String old : new ArrayList<>(selected)) {
            if (old.startsWith(prefix)) {
                selected.remove(old);
            }
        }
        selected.add(key);
        sortSelectedByRestoredOrder();
    }

    private void setupPages(boolean restorePage) {
        playerPage = new PlayerPage(this, playerPageView, glassBackdrop);
        audioPage = new AudioPage(this, audioPageView, prefs, new AudioPage.Host() {
            @Override
            public DeviceScanner.Device[] currentPair() {
                return channelPair();
            }

            @Override
            public List<DeviceScanner.Device> selectedDevices() {
                return MainActivity.this.selectedDevices();
            }

            @Override
            public boolean isStereoPairActive() {
                return MainActivity.this.isStereoPairActive();
            }

        });

        settingsPage = new SettingsPage(this, settingsPageView, glassBackdrop,
                new SettingsPage.Host() {
                    @Override
                    public void showManualDialog() {
                        MainActivity.this.showManualDialog();
                    }

                    @Override
                    public void rescanDevices() {
                        MainActivity.this.rescanDevices();
                    }

                    @Override
                    public void showHelp() {
                        MainActivity.this.showHelp();
                    }

                    @Override
                    public void showLogDialog() {
                        MainActivity.this.showLogDialog();
                    }

                    @Override
                    public void exportLogs() {
                        MainActivity.this.exportLogs();
                    }

                    @Override
                    public String versionName() {
                        try {
                            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
                        } catch (Exception e) {
                            return "1.9.2";
                        }
                    }

                    @Override
                    public void checkForUpdates() {
                        MainActivity.this.checkForUpdates();
                    }
                });

        int forcedRestore = prefs.getInt("restore_tab", -1);
        if (forcedRestore >= 0) {
            prefs.edit().remove("restore_tab").apply();
        }

        if (forcedRestore == 2) {
            forcedRestore = PAGE_SETTINGS;
        }
        int startPage = forcedRestore >= 0
                ? forcedRestore
                : (restorePage ? prefs.getInt("last_tab_v2", PAGE_HOME) : PAGE_HOME);
        if (startPage < PAGE_PLAYER || startPage > PAGE_SETTINGS) {
            startPage = PAGE_HOME;
        }
        if (!ComplianceConfig.hasPrivacyConsent(this)) {
            startPage = PAGE_HOME;
        }
        showPage(startPage, false);
    }

    private void setupListeners() {
        sourceControl.setOnSegmentSelectedListener(this::selectSourceMode);
        findViewById(R.id.btn_scan).setOnClickListener(v -> rescanDevices());
        View tileButton = findViewById(R.id.btn_tile);
        if (tileButton != null) {
            tileButton.setOnClickListener(v -> addTileToControlCenter());
        }
        btnCast.setClickable(false);
        View castScene = castCard != null ? castCard : (View) btnCast.getParent();
        if (castScene != null) {

            castScene.setOnClickListener(v -> {
                if (casting) {
                    stopCasting();
                } else {
                    connectSelected();
                }
            });
            JellyPress.attach(castScene);
        }
        chkStereo.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (syncingLayout) {
                return;
            }

            prefs.edit()
                    .putBoolean(PREF_STEREO_RECOMMEND_ANSWERED, true)
                    .putBoolean(PREF_STEREO_AUTO_KEEP, false)
                    .apply();
            if (isChecked) {
                List<DeviceScanner.Device> pair = selectedDevices();
                if (selected.size() != 2 || pair.size() != 2) {
                    syncingLayout = true;
                    chkStereo.setChecked(false);
                    syncingLayout = false;
                    GlassToast.show(this, "左右声道分离需要正好两台 HomePod", false);
                    return;
                }
                saveStereoChannels(pair);
                prefs.edit().putString(ChannelLayout.PREF_KEY,
                        ChannelLayout.toPref(ChannelLayout.STEREO)).apply();
                syncingLayout = true;
                if (chkPanorama != null) {
                    chkPanorama.setChecked(false);
                }
                syncingLayout = false;
            } else if (prefs.getString(ChannelLayout.PREF_KEY, "multi").equals("stereo")) {

                rememberHomePair(selectedDevices());
                clearStereoChannels();
                prefs.edit()
                        .putString(ChannelLayout.PREF_KEY, "multi")
                        .apply();
                homeStereoPairAnsweredKey = null;
            }
            updateSelectionRows();
            updateCastButton();
            if (audioPage != null) {
                audioPage.refresh(channelPair());
            }
        });
        syncingStereoKeep = true;
        chkStereoPairKeep.setChecked(prefs.getBoolean(PREF_STEREO_KEEP_PAIR, true));
        syncingStereoKeep = false;
        chkStereoPairKeep.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (syncingStereoKeep) {
                return;
            }
            prefs.edit().putBoolean(PREF_STEREO_KEEP_PAIR, isChecked).apply();
            GlassToast.show(this, isChecked
                    ? "已保持立体声对投送：两台作为同一组立体声对同步播放"
                    : "已关闭立体声对投送：两台各自独立会话", false);
            if (casting) {
                applyCastingSelection();
            }
        });
        chkPanorama.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (syncingLayout) {
                return;
            }

            prefs.edit()
                    .putBoolean(PREF_STEREO_RECOMMEND_ANSWERED, true)
                    .putBoolean(PREF_STEREO_AUTO_KEEP, false)
                    .apply();
            if (isChecked) {
                if (selected.size() != 4) {
                    GlassToast.show(this, "全景声需要正好选中四台 HomePod", false);
                    syncingLayout = true;
                    chkPanorama.setChecked(false);
                    syncingLayout = false;
                    return;
                }
                prefs.edit().putString(ChannelLayout.PREF_KEY,
                        ChannelLayout.toPref(ChannelLayout.PANORAMA)).apply();
                syncingLayout = true;
                chkStereo.setChecked(false);
                syncingLayout = false;
                GlassToast.show(this, "全景声按选择顺序分配：前左、前右、后左、后右；不需要家庭 App 组合", false);
            } else if (prefs.getString(ChannelLayout.PREF_KEY, "multi").equals("panorama")) {
                prefs.edit().putString(ChannelLayout.PREF_KEY, "multi").apply();
            }
            if (audioPage != null) {
                audioPage.refresh(channelPair());
            }
        });
        findViewById(R.id.btn_add).setOnClickListener(v -> showManualDialog());
        bottomNav.setOnTabSelectedListener(index -> {
            if (index == PAGE_PLAYER) {
                showPage(PAGE_PLAYER);
            } else if (index == PAGE_HOME) {
                if (currentPage != PAGE_HOME) {
                    showPage(PAGE_HOME);
                } else if (homeScroll != null) {
                    homeScroll.smoothScrollTo(0, 0);
                }
            } else if (index == PAGE_AUDIO) {
                showAudioPage();
            } else {
                showPage(PAGE_SETTINGS);
            }
        });
        deviceEmpty.setOnLongClickListener(v -> {
            showManualDialog();
            return true;
        });
        deviceList.setOnLongClickListener(v -> {
            showManualDialog();
            return true;
        });

        findViewById(R.id.log_toggle).setOnClickListener(v ->
                logPanel.setVisibility(logPanel.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE));
        findViewById(R.id.log_close).setOnClickListener(v -> logPanel.setVisibility(View.GONE));
        findViewById(R.id.log_clear).setOnClickListener(v -> {
            Diag.clear();
            logBuffer.setLength(0);
            logText.setText("");
            GlassToast.show(this, "日志已清除", false);
        });
        findViewById(R.id.log_copy).setOnClickListener(v -> {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            cm.setPrimaryClip(ClipData.newPlainText("响投日志", Diag.dump()));
            GlassToast.show(this, "日志已复制", false);
        });
    }

    private final DeviceScanner.Callback deviceCallback = new DeviceScanner.Callback() {
        @Override
        public void onDevice(DeviceScanner.Device device) {
            main.post(() -> addDevice(device));
        }

        @Override
        public void onScanning(boolean scanning) {
            main.post(() -> statusSpin.setVisibility(scanning && !casting ? View.VISIBLE : View.GONE));
        }

        @Override
        public void onError(String message) {
            main.post(() -> Diag.log("ui", message));
        }
    };

    private void addDevice(DeviceScanner.Device device) {
        String key = device.host + ":" + device.port;
        if (!devices.containsKey(key)) {

            for (DeviceScanner.Device d : devices.values()) {
                if (d.host.equals(device.host)) {
                    key = d.host + ":" + d.port;
                    break;
                }
            }
        }
        if (devices.containsKey(key)) {
            DeviceScanner.Device old = devices.get(key);

            String model = old.model;
            if (model == null || model.trim().isEmpty()
                    || model.equals("AirPlay 接收器")) {
                model = device.model;
            }

            if (device.isHomePodMini() && !old.isHomePodMini()) {
                model = device.model;
            } else if (device.isHomePodSecondGeneration()
                    && !old.isHomePodSecondGeneration()
                    && !old.isHomePodMini()) {
                model = device.model;
            }
            String name = old.name == null || old.name.trim().isEmpty()
                    || "AirPlay 设备".equals(old.name) ? device.name : old.name;
            DeviceScanner.Device merged = new DeviceScanner.Device(
                    name, old.host, old.port, model, old.codecs, old.encryption,
                    old.txtSummary, old.groupMember || device.groupMember,
                    old.requiresPassword || device.requiresPassword);
            devices.put(key, merged);
            restoreSelectionForDevice(device, key);
            updateSelectionRows();
            updateCastButton();
            if (currentPage == PAGE_AUDIO && audioPage != null) {
                audioPage.refresh(channelPair());
            }
            maybeAutoConnectFromTile();
            return;
        }
        devices.put(key, device);
        deviceEmpty.setVisibility(View.GONE);

        View row = LayoutInflater.from(this).inflate(R.layout.item_device, deviceList, false);
        TextView name = row.findViewById(R.id.dev_name);
        TextView info = row.findViewById(R.id.dev_info);
        TextView action = row.findViewById(R.id.dev_action);
        ImageView icon = row.findViewById(R.id.dev_icon);

        name.setText(device.name);
        info.setText(deviceInfoText(device));
        if (device.isAppleTVReceiver()) {
            icon.setImageResource(R.drawable.ic_appletv_glyph);
        } else if (device.isMacReceiver()) {
            icon.setImageResource(R.drawable.ic_mac_glyph);
        } else {
            icon.setImageResource(device.isHomePodMini()
                    ? R.drawable.homepod_mini_glyph : R.drawable.homepod_glyph);
        }
        row.setTag(key);
        restoreSelectionForDevice(device, key);
        boolean chosen = selected.contains(key);
        action.setText(chosen ? "已选" : "");
        action.setTextColor(chosen ? 0xFFFFFFFF : getColor(R.color.accent));
        action.setBackgroundResource(chosen
                ? R.drawable.bg_liquid_pill_selected : android.R.color.transparent);
        row.setAlpha(1f);
        row.setBackgroundResource(chosen
                ? R.drawable.bg_liquid_tile_selected : R.drawable.bg_liquid_tile);
        row.setOnClickListener(v -> toggleSelect(device));
        JellyPress.attach(row);

        float density = getResources().getDisplayMetrics().density;
        int gap = (int) (10 * density);
        int sidePadding = (int) (40 * density);
        int tileWidth = Math.max((int) (120 * density),
                (getResources().getDisplayMetrics().widthPixels - sidePadding - gap) / 2);
        GridLayout.LayoutParams lp = new GridLayout.LayoutParams();
        lp.width = tileWidth;
        lp.height = (int) (116 * density);
        lp.columnSpec = GridLayout.spec(GridLayout.UNDEFINED);
        lp.rowSpec = GridLayout.spec(GridLayout.UNDEFINED);
        lp.setMargins(0, 0, gap, gap);
        deviceList.addView(row, lp);
        if (row instanceof GlassCard) {
            ((GlassCard) row).bind(glassBackdrop);
            ((GlassCard) row).setGlassRadiusDp(22f);
            ((GlassCard) row).setGlassTint(0xFFFFFFFF, ThemeMode.isDark(this) ? 0.075f : 0.040f);
        }
        updateSelectionRows();
        updateCastButton();
        if (currentPage == PAGE_AUDIO && audioPage != null) {
            audioPage.refresh(channelPair());
        }
        maybeAutoConnectFromTile();
    }

    private void sortSelectedByRestoredOrder() {
        if (restoredHosts.isEmpty() || selected.size() < 2) {
            return;
        }
        java.util.List<String> ordered = new ArrayList<>();
        for (String host : restoredHosts) {
            for (String key : new ArrayList<>(selected)) {
                DeviceScanner.Device device = devices.get(key);
                if (device != null && device.host.equals(host)
                        && !ordered.contains(key)) {
                    ordered.add(key);
                }
            }
        }
        for (String key : selected) {
            if (!ordered.contains(key)) {
                ordered.add(key);
            }
        }
        selected.clear();
        selected.addAll(ordered);
    }

    private void persistSelection() {
        java.util.List<String> hosts = new ArrayList<>();
        for (String key : selected) {
            DeviceScanner.Device device = devices.get(key);
            if (device != null && !hosts.contains(device.host)) {
                hosts.add(device.host);
            }
        }
        StringBuilder value = new StringBuilder();
        for (String host : hosts) {
            if (value.length() > 0) {
                value.append('\n');
            }
            value.append(host);
        }
        prefs.edit().putString(PREF_LAST_SELECTED_HOSTS, value.toString()).apply();
        LastCastStore.save(this, selectedDevices());
        restoredHosts.clear();
        restoredHosts.addAll(hosts);
    }

    private String deviceKey(DeviceScanner.Device device) {
        return device.host + ":" + device.port;
    }

    private String deviceInfoText(DeviceScanner.Device device) {
        return I18n.t(this, device.displayModel()) + " · " + device.host
                + (device.groupMember ? I18n.t(this, " · 立体声成员") : "")
                + (device.requiresPassword ? I18n.t(this, " · 需要密码") : "");
    }

    private void toggleSelect(DeviceScanner.Device device) {
        DeviceScanner.Device current = devices.get(deviceKey(device));
        if (current == null) {
            for (DeviceScanner.Device candidate : devices.values()) {
                if (candidate != null && candidate.host.equals(device.host)) {
                    current = candidate;
                    break;
                }
            }
        }
        if (current == null) {
            current = device;
        }
        String key = deviceKey(current);
        if (selected.remove(key)) {

        } else {
            selected.add(key);
        }
        homeStereoPairAnsweredKey = null;
        syncHomePairLayout();
        persistSelection();
        updateSelectionRows();
        updateCastButton();
        if (casting) {
            applyCastingSelection();
        }
    }

    private void updateSelectionRows() {
        List<DeviceScanner.Device> unitPair = knownHomeStereoPair();
        for (int i = 0; i < deviceList.getChildCount(); i++) {
            View row = deviceList.getChildAt(i);
            Object tag = row.getTag();
            boolean chosen = tag != null && selected.contains(tag.toString());
            if (tag != null) {
                DeviceScanner.Device current = devices.get(tag.toString());
                if (current != null) {
                    TextView info = row.findViewById(R.id.dev_info);
                    if (info != null) {
                        info.setText(deviceInfoText(current));
                    }
                }
            }
            TextView action = row.findViewById(R.id.dev_action);
            if (action != null) {
                action.setText(chosen ? "已选" : "");
                action.setTextColor(chosen ? 0xFFFFFFFF : getColor(R.color.accent));
                action.setBackgroundResource(chosen
                        ? R.drawable.bg_liquid_pill_selected : android.R.color.transparent);
            }
            row.setBackgroundResource(chosen
                    ? R.drawable.bg_liquid_tile_selected : R.drawable.bg_liquid_tile);
            if (row instanceof GlassCard) {
                ((GlassCard) row).setGlassTint(chosen ? getColor(R.color.accent) : 0xFFFFFFFF,
                        chosen ? 0.12f : (ThemeMode.isDark(this) ? 0.075f : 0.040f));
            }
            boolean unitMember = false;
            DeviceScanner.Device rowDevice = tag == null ? null : devices.get(tag.toString());
            if (rowDevice != null && unitPair != null) {
                for (DeviceScanner.Device paired : unitPair) {
                    if (paired.host.equals(rowDevice.host)) {
                        unitMember = true;
                        break;
                    }
                }
            }
            row.setVisibility(unitMember ? View.GONE : View.VISIBLE);
            row.setAlpha(1f);
        }
        updateIndependentCastVisibility();
        updateStereoPairCard();
    }

    private boolean isIndependentCasting() {
        return prefs.getBoolean(PREF_INDEPENDENT_CAST, false);
    }

    private void updateIndependentCastVisibility() {
        if (chkIndependentCast == null) {
            return;
        }
        chkIndependentCast.setVisibility(devices.size() >= 2 ? View.VISIBLE : View.GONE);
        syncingIndependent = true;
        chkIndependentCast.setChecked(isIndependentCasting());
        syncingIndependent = false;
    }

    private void showIndependentCastPrompt() {
        new GlassDialog.Builder(this, glassBackdrop)
                .icon(R.drawable.ic_homepod_multi)
                .title("开启独立投送？")
                .message("开启后，响投不会再将两台 HomePod 自动组成 App 内的立体声对；每台设备都会保持独立投送，并各自输出完整立体声。\n\n"
                        + "请注意：如果这两台 HomePod 仍已在 Apple「家庭」App 中组成立体声对，接收端可能仍按左右声道拆分，此选项可能无法达到预期效果。"
                        + "若仍要启用，请先在「家庭」App 中取消立体声组合。")
                .positive("仍要启用", this::enableIndependentCasting)
                .negative("取消", null)
                .show();
    }

    private void enableIndependentCasting() {
        setIndependentCasting(true);
    }

    private void setIndependentCasting(boolean enabled) {
        prefs.edit()
                .putBoolean(PREF_INDEPENDENT_CAST, enabled)
                .putBoolean(PREF_STEREO_RECOMMEND_ANSWERED, true)
                .putBoolean(PREF_STEREO_AUTO_KEEP, false)
                .apply();
        if (enabled) {
            prefs.edit().putString(ChannelLayout.PREF_KEY,
                    ChannelLayout.toPref(ChannelLayout.MULTI)).apply();
        } else {
            syncHomePairLayout();
        }
        homeStereoPairAnsweredKey = null;
        syncingIndependent = true;
        chkIndependentCast.setChecked(enabled);
        syncingIndependent = false;
        updateSelectionRows();
        updateCastButton();
        if (audioPage != null) {
            audioPage.refresh(channelPair());
        }
        if (casting) {
            applyCastingSelection();
        }
        GlassToast.show(this, enabled
                ? "已开启独立投送：每台设备保持完整立体声"
                : "已关闭独立投送：可重新组合立体声对", false);
    }

    private void updateCastButton() {
        int n = selected.size();
        int layout = ChannelLayout.fromPref(prefs.getString(ChannelLayout.PREF_KEY, "multi"));
        boolean independent = isIndependentCasting();

        syncingLayout = true;
        chkStereo.setVisibility(!independent && n == 2 ? View.VISIBLE : View.GONE);
        chkStereo.setChecked(!independent && isStereoPairActive());
        if (chkStereoPairKeep != null) {
            chkStereoPairKeep.setVisibility(
                    chkStereo.getVisibility() == View.VISIBLE && chkStereo.isChecked()
                            ? View.VISIBLE : View.GONE);
            syncingStereoKeep = true;
            chkStereoPairKeep.setChecked(prefs.getBoolean(PREF_STEREO_KEEP_PAIR, true));
            syncingStereoKeep = false;
        }
        if (chkPanorama != null) {
            chkPanorama.setVisibility(!independent && n == 4 ? View.VISIBLE : View.GONE);
            chkPanorama.setChecked(!independent && layout == ChannelLayout.PANORAMA);
        }
        syncingLayout = false;
        if (casting) {
            btnCast.setText(n > 1 ? "停止投送 · " + n + " 台" : "停止投送");
            btnCast.setTextColor(getColor(R.color.err));
            btnCast.setAlpha(1f);
        } else if (n == 0) {
            btnCast.setText("开始投送");
            btnCast.setTextColor(getColor(R.color.text));
            btnCast.setAlpha(0.55f);
        } else if (n == 1) {
            btnCast.setText("开始投送");
            btnCast.setTextColor(getColor(R.color.text));
            btnCast.setAlpha(1f);
        } else {
            btnCast.setText("投送到 " + n + " 台");
            btnCast.setTextColor(getColor(R.color.text));
            btnCast.setAlpha(1f);
        }
        if (castCard != null) {
            castCard.setBackgroundResource(casting
                    ? R.drawable.bg_liquid_scene_stop
                    : R.drawable.bg_liquid_scene_cast);
        }
        if (castIcon != null) {
            castIcon.setImageResource(casting ? R.drawable.ic_stop : R.drawable.ic_airplay);
            castIcon.setImageTintList(ColorStateList.valueOf(
                    getColor(casting ? R.color.err : R.color.accent)));
        }
        updateStereoPairCard();
    }

    private void updateStereoPairCard() {
        if (stereoPairCard == null) {
            return;
        }
        List<DeviceScanner.Device> pair = knownHomeStereoPair();
        if (pair == null || pair.size() != 2) {
            stereoPairCard.setVisibility(View.GONE);
            return;
        }
        boolean chosen = isHomeStereoPairSelected(pair);
        if (stereoPairTitle != null) {
            stereoPairTitle.setText("HomePod 立体声对");
        }
        if (stereoPairInfo != null) {
            stereoPairInfo.setText(pair.get(0).name + I18n.t(this, "（左）") + " · " + pair.get(1).name + I18n.t(this, "（右）"));
        }
        if (stereoPairHint != null) {
            stereoPairHint.setText(chosen ? "已选 · 点按取消" : "未选 · 点按选择");
        }
        if (stereoPairIcon != null) {
            stereoPairIcon.setImageResource(R.drawable.ic_homepod_pair);
            stereoPairIcon.setImageTintList(ColorStateList.valueOf(getColor(R.color.text)));
        }
        stereoPairCard.setBackgroundResource(chosen
                ? R.drawable.bg_liquid_tile_selected : R.drawable.bg_liquid_tile);
        stereoPairCard.setGlassTint(chosen ? getColor(R.color.accent) : 0xFFFFFFFF,
                chosen ? 0.12f : (ThemeMode.isDark(this) ? 0.075f : 0.040f));
        stereoPairCard.setVisibility(View.VISIBLE);
    }

    private List<DeviceScanner.Device> selectedDevices() {
        List<DeviceScanner.Device> list = new ArrayList<>();
        for (String key : selected) {
            DeviceScanner.Device d = devices.get(key);
            if (d != null) {
                list.add(d);
            }
        }
        return list;
    }

    private DeviceScanner.Device[] channelPair() {
        List<DeviceScanner.Device> list = selectedDevices();
        if (list.size() != 2) {
            return null;
        }
        String leftHost = prefs.getString("stereo_left_host", "");
        if (!leftHost.isEmpty() && leftHost.equals(list.get(1).host)) {
            return new DeviceScanner.Device[]{list.get(1), list.get(0)};
        }
        return new DeviceScanner.Device[]{list.get(0), list.get(1)};
    }

    private void showAudioPage() {

        showPage(PAGE_AUDIO);
    }

    private void connectSelected() {
        List<DeviceScanner.Device> list = selectedDevices();
        if (list.isEmpty()) {
            GlassToast.show(this, "先点下面的设备卡片选中它", false);
            return;
        }
        syncHomePairLayout();

        if (shouldAskHomeStereoPair(list)) {
            askHomeStereoPair(list);
            return;
        }
        connect(list);
    }

    private boolean isHomeStereoPair(List<DeviceScanner.Device> list) {
        if (list == null || list.size() != 2) {
            return false;
        }
        DeviceScanner.Device a = list.get(0);
        DeviceScanner.Device b = list.get(1);
        if (a == null || b == null || !a.isHomePod() || !b.isHomePod()) {
            return false;
        }
        if (a.groupMember || b.groupMember
                || pairKey(list).equals(prefs.getString(PREF_HOME_STEREO_PAIR_KNOWN, ""))) {
            return true;
        }
        int homePodCount = 0;
        for (DeviceScanner.Device device : devices.values()) {
            if (device != null && device.isHomePod()) {
                homePodCount++;
            }
        }
        return homePodCount == 2;
    }

    private String pairKey(List<DeviceScanner.Device> list) {
        String a = list.get(0).host;
        String b = list.get(1).host;
        return a.compareTo(b) <= 0 ? a + "|" + b : b + "|" + a;
    }

    private void rememberHomePair(List<DeviceScanner.Device> pair) {
        if (pair != null && pair.size() == 2
                && pair.get(0).isHomePod() && pair.get(1).isHomePod()) {
            prefs.edit().putString(PREF_HOME_STEREO_PAIR_KNOWN, pairKey(pair)).apply();
        }
    }

    private boolean shouldAskHomeStereoPair(List<DeviceScanner.Device> list) {
        if (isIndependentCasting() || !isHomeStereoPair(list)) {
            Diag.log("stereo", "不提示组合：不是两台可识别的 HomePod 立体声对");
            return false;
        }
        String key = pairKey(list);
        boolean active = isStereoPairActive();
        boolean answered = key.equals(homeStereoPairAnsweredKey);
        Diag.log("stereo", "组合询问检查 key=" + key
                + " active=" + active
                + " answeredThisSelection=" + answered
                + " group=" + list.get(0).groupMember + "/" + list.get(1).groupMember);
        if (list.get(0).groupMember || list.get(1).groupMember) {
            prefs.edit().putString(PREF_HOME_STEREO_PAIR_KNOWN, key).apply();
        }
        return !active && !answered;
    }

    private void askHomeStereoPair(List<DeviceScanner.Device> list) {
        List<DeviceScanner.Device> targets = new ArrayList<>(list);
        String firstName = targets.get(0).name;
        String secondName = targets.get(1).name;
        prefs.edit().putString(PREF_HOME_STEREO_PAIR_KNOWN, pairKey(targets)).apply();
        Diag.log("stereo", "弹出组合询问：" + firstName + " + " + secondName);
        new GlassDialog.Builder(this, glassBackdrop)
                .icon(R.drawable.ic_homepod_pair)
                .title("检测到 HomePod 立体声对")
                .message("“" + firstName + "”和“" + secondName + "”已在「家庭」App 中组成立体声对。\n\n"
                        + "是否在响投中也把它们组合成一对扬声器？确认后会用左右声道分别投送，"
                        + "并在 HomePod 页显示为一张组合卡片；长按组合卡片可随时拆散。\n\n"
                        + "选择「分别投送」则两台设备保持独立投送，下一步会说明家庭组合对声道的影响。")
                .positive("组合投送", () -> applyHomeStereoPair(targets, true))
                .negative("分别投送", () -> showIndependentStereoNotice(targets))
                .show();
    }

    private void showIndependentStereoNotice(List<DeviceScanner.Device> list) {
        if (list == null || list.size() != 2) {
            return;
        }
        List<DeviceScanner.Device> targets = new ArrayList<>(list);
        Diag.log("stereo", "弹出分别投送二级提示：" + targets.get(0).name
                + " + " + targets.get(1).name);
        new GlassDialog.Builder(this, glassBackdrop)
                .icon(R.drawable.ic_homepod_pair)
                .title("分别投送提示")
                .message("若两台 HomePod 还在「家庭」App 里保持立体声组合，"
                        + "HomePod 接收端仍可能按左右成员分声，App 侧无法强制覆盖。\n\n"
                        + "要最大程度保证每台都完整立体声，建议先在「家庭」App 拆散组合，"
                        + "再回到响投选择「分别投送」。")
                .positive("仍要分别投送", () -> applyHomeStereoPair(targets, false))
                .negative("取消", null)
                .show();
    }

    private void applyHomeStereoPair(List<DeviceScanner.Device> list, boolean combine) {
        if (list == null || list.size() != 2) {
            return;
        }
        SharedPreferences.Editor editor = prefs.edit()
                .putBoolean(PREF_STEREO_RECOMMEND_ANSWERED, true)
                .putBoolean(PREF_STEREO_AUTO_KEEP, combine)
                .putBoolean(PREF_HOME_PAIR_SPLIT, !combine)
                .putString(PREF_HOME_STEREO_PAIR_KNOWN, pairKey(list));
        homeStereoPairAnsweredKey = pairKey(list);
        if (combine) {
            saveStereoChannels(list);
            editor.putString(ChannelLayout.PREF_KEY,
                    ChannelLayout.toPref(ChannelLayout.STEREO));
        } else {
            clearStereoChannels();
            editor.putString(ChannelLayout.PREF_KEY,
                    ChannelLayout.toPref(ChannelLayout.MULTI));
        }
        editor.apply();
        updateSelectionRows();
        updateCastButton();
        if (audioPage != null) {
            audioPage.refresh(channelPair());
        }
        connect(list);
    }

    private void saveStereoChannels(List<DeviceScanner.Device> list) {
        DeviceScanner.Device left = list.get(0);
        DeviceScanner.Device right = list.get(1);
        prefs.edit()
                .putString("stereo_left_host", left.host)
                .putString("stereo_right_host", right.host)
                .putString("stereo_left_name", left.name)
                .putString("stereo_right_name", right.name)
                .putBoolean("stereo_left_mini", left.isHomePodMini())
                .putBoolean("stereo_right_mini", right.isHomePodMini())
                .apply();
    }

    private void clearStereoChannels() {
        prefs.edit()
                .remove("stereo_left_host")
                .remove("stereo_right_host")
                .remove("stereo_left_name")
                .remove("stereo_right_name")
                .remove("stereo_left_mini")
                .remove("stereo_right_mini")
                .apply();
    }

    private boolean isStereoPairActive() {
        if (isIndependentCasting()) {
            return false;
        }
        int layout = ChannelLayout.fromPref(prefs.getString(ChannelLayout.PREF_KEY, "multi"));
        if (selected.size() != 2 || layout != ChannelLayout.STEREO) {
            return false;
        }
        List<DeviceScanner.Device> list = selectedDevices();
        return list.size() == 2 && matchesSavedStereoPair(list);
    }

    private boolean matchesSavedStereoPair(List<DeviceScanner.Device> list) {
        if (list == null || list.size() != 2) {
            return false;
        }
        String left = prefs.getString("stereo_left_host", "");
        String right = prefs.getString("stereo_right_host", "");
        if (left.isEmpty() || right.isEmpty()) {
            return false;
        }
        String a = list.get(0).host;
        String b = list.get(1).host;
        return (a.equals(left) && b.equals(right))
                || (a.equals(right) && b.equals(left));
    }

    private List<DeviceScanner.Device> knownHomeStereoPair() {
        if (isIndependentCasting()) {
            return null;
        }
        if (prefs.getBoolean(PREF_HOME_PAIR_SPLIT, false)) {
            return null;
        }
        String saved = prefs.getString(PREF_HOME_STEREO_PAIR_KNOWN, "");
        List<DeviceScanner.Device> pair = new ArrayList<>();
        if (!saved.isEmpty() && saved.contains("|")) {
            String[] hosts = saved.split("\\|", 2);
            DeviceScanner.Device a = findDeviceByHost(hosts[0]);
            DeviceScanner.Device b = findDeviceByHost(hosts.length > 1 ? hosts[1] : "");
            if (a != null && b != null && a.isHomePod() && b.isHomePod()) {
                pair.add(a);
                pair.add(b);
                return orderHomeStereoPair(pair);
            }
        }
        return null;
    }

    private DeviceScanner.Device findDeviceByHost(String host) {
        for (DeviceScanner.Device device : devices.values()) {
            if (device != null && device.host.equals(host)) {
                return device;
            }
        }
        return null;
    }

    private List<DeviceScanner.Device> orderHomeStereoPair(List<DeviceScanner.Device> pair) {
        String leftHost = prefs.getString("stereo_left_host", "");
        if (!leftHost.isEmpty() && pair.size() == 2
                && leftHost.equals(pair.get(1).host)) {
            List<DeviceScanner.Device> ordered = new ArrayList<>();
            ordered.add(pair.get(1));
            ordered.add(pair.get(0));
            return ordered;
        }
        return pair;
    }

    private boolean isHomeStereoPairSelected(List<DeviceScanner.Device> pair) {
        if (pair == null || pair.size() != 2) {
            return false;
        }
        return selected.contains(deviceKey(pair.get(0)))
                && selected.contains(deviceKey(pair.get(1)));
    }

    private void syncHomePairLayout() {
        if (isIndependentCasting()) {
            prefs.edit().putString(ChannelLayout.PREF_KEY,
                    ChannelLayout.toPref(ChannelLayout.MULTI)).apply();
            return;
        }
        List<DeviceScanner.Device> pair = knownHomeStereoPair();
        if (pair == null || !isHomeStereoPairSelected(pair)) {
            return;
        }
        if (selected.size() == 2) {
            saveStereoChannels(pair);
            prefs.edit().putString(ChannelLayout.PREF_KEY,
                    ChannelLayout.toPref(ChannelLayout.STEREO)).apply();
            return;
        }
        prefs.edit().putString(ChannelLayout.PREF_KEY,
                ChannelLayout.toPref(ChannelLayout.CUSTOM)).apply();
        ChannelLayout.setCustomMode(prefs, pair.get(0).host, ChannelLayout.ROUTE_LEFT);
        ChannelLayout.setCustomMode(prefs, pair.get(1).host, ChannelLayout.ROUTE_RIGHT);
        for (DeviceScanner.Device device : selectedDevices()) {
            if (!device.host.equals(pair.get(0).host)
                    && !device.host.equals(pair.get(1).host)) {
                ChannelLayout.setCustomMode(prefs, device.host, ChannelLayout.ROUTE_STEREO);
            }
        }
    }

    private void toggleHomeStereoPair() {
        List<DeviceScanner.Device> pair = knownHomeStereoPair();
        if (pair == null) {
            return;
        }
        boolean chosen = isHomeStereoPairSelected(pair);
        if (chosen) {
            for (DeviceScanner.Device device : pair) {
                selected.remove(deviceKey(device));
            }
            prefs.edit()
                    .putString(ChannelLayout.PREF_KEY,
                            ChannelLayout.toPref(ChannelLayout.MULTI))
                    .putBoolean(PREF_STEREO_AUTO_KEEP, false)
                    .apply();
            GlassToast.show(this, "已取消选择立体声对", false);
        } else {
            for (DeviceScanner.Device device : pair) {
                selected.remove(deviceKey(device));
            }
            for (DeviceScanner.Device device : pair) {
                selected.add(deviceKey(device));
            }
            saveStereoChannels(pair);
            prefs.edit()
                    .putBoolean(PREF_STEREO_AUTO_KEEP, true)
                    .putBoolean(PREF_HOME_PAIR_SPLIT, false)
                    .apply();
            GlassToast.show(this, "已选择立体声对", false);
        }
        homeStereoPairAnsweredKey = null;
        syncHomePairLayout();
        updateSelectionRows();
        updateCastButton();
        persistSelection();
        if (casting) {
            applyCastingSelection();
        }
        if (audioPage != null) {
            audioPage.refresh(channelPair());
        }
    }

    private void applyCastingSelection() {
        if (!casting) {
            return;
        }
        List<DeviceScanner.Device> list = selectedDevices();
        if (list.isEmpty()) {
            stopCasting();
            return;
        }
        int layout = currentChannelLayout();
        if (layout == ChannelLayout.STEREO
                && (list.size() != 2 || !matchesSavedStereoPair(list))) {
            layout = ChannelLayout.MULTI;
            prefs.edit().putString(ChannelLayout.PREF_KEY,
                    ChannelLayout.toPref(ChannelLayout.MULTI)).apply();
        }
        boolean swap = false;
        if (layout == ChannelLayout.STEREO) {
            DeviceScanner.Device[] pair = channelPair();
            if (pair != null) {
                list = Arrays.asList(pair);
            }
        }
        boolean updated = CastCoordinator.get().updateDevices(list, layout,
                prefs.getInt(ChannelLayout.PREF_STEREO_DELAY_MS, 0), swap);
        if (!updated) {
            GlassToast.show(this, "正在建立投送，稍后再调整设备", false);
        }
    }

    private void splitStereoPair() {
        List<DeviceScanner.Device> pair = knownHomeStereoPair();
        if (pair == null || !isHomeStereoPairSelected(pair)) {
            return;
        }
        rememberHomePair(pair);
        for (DeviceScanner.Device device : pair) {
            selected.remove(deviceKey(device));
        }
        boolean wasCasting = casting;
        if (wasCasting) {
            stopCasting();
        }
        prefs.edit()
                .putString(ChannelLayout.PREF_KEY, ChannelLayout.toPref(ChannelLayout.MULTI))
                .putBoolean(PREF_STEREO_AUTO_KEEP, false)
                .putBoolean(PREF_STEREO_RECOMMEND_ANSWERED, true)
                .putBoolean(PREF_HOME_PAIR_SPLIT, true)
                .apply();
        homeStereoPairAnsweredKey = null;
        Diag.log("stereo", "已拆散立体声组合");
        clearStereoChannels();
        updateSelectionRows();
        updateCastButton();
        if (audioPage != null) {
            audioPage.refresh(channelPair());
        }
        GlassToast.show(this, wasCasting
                ? "已拆散组合，投送已停止；下次选择这两台会再次询问是否组合"
                : "已拆散组合，下次选择这两台会再次询问是否组合", false);
    }

    @Override
    public void onPinCodeRequired(String deviceName, String host) {
        Diag.log("pin", "设备请求验证码 " + deviceName + " (" + host + ")");
        main.post(() -> showPinCodeDialog(deviceName, host));
    }

    private void showPinCodeDialog(String deviceName, String host) {
        if (pinPromptShowing && host.equals(pinPromptHost)) {
            return;
        }
        pinPromptShowing = true;
        pinPromptHost = host;
        EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_NUMBER);
        input.setHint("请输入 4 位验证码");
        input.setTextSize(18);
        input.setTextColor(getColor(R.color.text));
        input.setHintTextColor(getColor(R.color.muted));
        input.setPadding(dp(14), dp(10), dp(14), dp(10));
        GradientDrawable inputBg = new GradientDrawable();
        boolean dark = ThemeMode.isDark(this);
        inputBg.setColor(dark ? 0x1AFFFFFF : 0x14000000);
        inputBg.setCornerRadius(dp(12));
        inputBg.setStroke(dp(1), dark ? 0x33FFFFFF : 0x1F000000);
        input.setBackground(inputBg);

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.addView(input, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        new GlassDialog.Builder(this, glassBackdrop)
                .title("输入验证码")
                .message(deviceName + " 正在等待配对。\n\n"
                        + "请查看 Apple TV / Mac 屏幕上显示的 4 位验证码并输入。"
                        + "验证码只用于本次连接，不会保存。")
                .content(box)
                .cancelable(false)
                .positive("连接", () -> {
                    String code = input.getText().toString().trim();
                    if (code.isEmpty()) {
                        GlassToast.show(this, "请输入验证码", true);
                        return;
                    }
                    pinPromptShowing = false;
                    CastCoordinator.get().supplyPin(host, code);
                })
                .negative("取消", () -> {
                    pinPromptShowing = false;
                    CastCoordinator.get().supplyPin(host, null);
                })
                .show();
        input.requestFocus();
        input.postDelayed(() -> {
            InputMethodManager imm =
                    (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (imm != null) {
                imm.showSoftInput(input, InputMethodManager.SHOW_IMPLICIT);
            }
        }, 180);
    }

    private void showPasswordDialog(DeviceScanner.Device device,
                                    List<DeviceScanner.Device> devices) {
        showPasswordDialog(device, devices, false, false);
    }

    private void showPasswordDialog(DeviceScanner.Device device,
                                    List<DeviceScanner.Device> devices,
                                    boolean wrongPassword,
                                    boolean pairingRejected) {
        if (passwordPromptShowing) {
            return;
        }
        passwordPromptShowing = true;
        EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        input.setHint(wrongPassword || pairingRejected ? "请重新输入密码" : "请输入 AirPlay 密码");
        input.setTextSize(16);
        input.setTextColor(getColor(R.color.text));
        input.setHintTextColor(getColor(R.color.muted));
        input.setPadding(dp(14), dp(10), dp(14), dp(10));
        GradientDrawable inputBg = new GradientDrawable();
        boolean dark = ThemeMode.isDark(this);
        inputBg.setColor(dark ? 0x1AFFFFFF : 0x14000000);
        inputBg.setCornerRadius(dp(12));
        inputBg.setStroke(dp(1), dark ? 0x33FFFFFF : 0x1F000000);
        input.setBackground(inputBg);

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.addView(input, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        CheckBox showPassword = new CheckBox(this);
        showPassword.setText("显示密码");
        showPassword.setTextSize(13);
        showPassword.setTextColor(getColor(R.color.muted));
        showPassword.setButtonTintList(android.content.res.ColorStateList.valueOf(
                getColor(R.color.muted)));
        showPassword.setOnCheckedChangeListener((buttonView, checked) -> {
            int start = input.getSelectionStart();
            int end = input.getSelectionEnd();
            input.setInputType(InputType.TYPE_CLASS_TEXT
                    | (checked ? 0 : InputType.TYPE_TEXT_VARIATION_PASSWORD));
            input.setSelection(Math.max(0, Math.min(start, input.length())),
                    Math.max(0, Math.min(end, input.length())));
        });
        LinearLayout.LayoutParams showParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        showParams.topMargin = dp(2);
        box.addView(showPassword, showParams);

        String title = pairingRejected
                ? "配对失败"
                : wrongPassword ? "AirPlay 密码错误" : "需要 AirPlay 密码";
        String hint = "请填「家庭」App → 家庭设置 → 扬声器与电视 →「需要密码」中"
                + "显示或设置的密码，不是 iPhone 锁屏密码。\n"
                + "密码会保存在本机，下次连接同一设备时自动使用。";
        String message = pairingRejected
                ? device.name + " 配对没有通过，请重新输入密码后再连接。\n\n" + hint
                : wrongPassword
                ? device.name + " 拒绝了上次输入的密码，请重新输入。\n\n" + hint
                : device.name + " 需要密码才能连接。\n\n" + hint;
        if (isStereoPairTargets(devices)) {
            message += "\n\n两台设备会使用同一个密码，只需输入一次。";
        }

        new GlassDialog.Builder(this, glassBackdrop)
                .title(title)
                .message(message)
                .content(box)
                .cancelable(false)
                .positive("连接", () -> {
                    String password = input.getText().toString().trim();
                    if (password.isEmpty()) {
                        GlassToast.show(this, "请输入密码", true);
                        passwordPromptShowing = false;
                        main.post(() -> showPasswordDialog(device, devices,
                                wrongPassword, pairingRejected));
                        return;
                    }
                    passwordPromptShowing = false;
                    passwordRequiredPending = false;
                    savePasswordForTargets(devices, device, password);
                    Diag.log("password", "已保存密码 " + device.host + " / "
                            + device.passwordIdentity() + "，长度=" + password.length());
                    if (pairingRejected) {
                        GlassToast.show(this,
                                "密码已保存，正在重连；设备可能需约 30 秒解除配对限制",
                                false);
                    }
                    connect(devices);
                })
                .negative("取消", () -> {
                    passwordPromptShowing = false;
                    passwordRequiredPending = false;
                })
                .show();
        input.requestFocus();
        input.postDelayed(() -> {
            InputMethodManager imm =
                    (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (imm != null) {
                imm.showSoftInput(input, InputMethodManager.SHOW_IMPLICIT);
            }
        }, 180);
    }

    private boolean isStereoPairTargets(List<DeviceScanner.Device> devices) {
        if (isIndependentCasting() || devices == null || devices.size() != 2) {
            return false;
        }
        return ChannelLayout.STEREO == ChannelLayout.fromPref(
                prefs.getString(ChannelLayout.PREF_KEY, "multi"));
    }

    private void savePasswordForTargets(List<DeviceScanner.Device> devices,
                                        DeviceScanner.Device source,
                                        String password) {
        if (devices == null || devices.isEmpty()) {
            AirPlayPasswordStore.save(this, source.host, source.passwordIdentity(), password);
            return;
        }
        boolean sourceIsHomePod = source.isHomePod();
        boolean stereoPair = isStereoPairTargets(devices);
        for (DeviceScanner.Device device : devices) {
            if (device == null) {
                continue;
            }
            if (stereoPair
                    || device.host.equals(source.host)
                    || (sourceIsHomePod && device.isHomePod())) {
                AirPlayPasswordStore.save(this, device.host,
                        device.passwordIdentity(), password);
            }
        }
    }

    private void connect(List<DeviceScanner.Device> devices) {
        if (devices == null || devices.isEmpty()) {
            return;
        }
        if (!isIndependentCasting()
                && prefs.getBoolean(CastCoordinator.PREF_VOLUME_MEMORY, false)
                && devices.size() == 2) {
            String rememberedLeft = prefs.getString("stereo_left_host", "");
            if (!rememberedLeft.isEmpty() && rememberedLeft.equals(devices.get(1).host)) {
                DeviceScanner.Device first = devices.get(0);
                devices.set(0, devices.get(1));
                devices.set(1, first);
            }
        }
        syncHomePairLayout();
        if (maybeRecommendStereo(devices)) {
            return;
        }

        int requestedLayout = ChannelLayout.fromPref(
                prefs.getString(ChannelLayout.PREF_KEY, "multi"));
        if (requestedLayout == ChannelLayout.STEREO
                && (devices.size() != 2 || !matchesSavedStereoPair(devices))) {
            prefs.edit().putString(ChannelLayout.PREF_KEY, "multi").apply();
        }
        if (!isIndependentCasting()
                && devices.size() == 2
                && prefs.getBoolean(PREF_STEREO_AUTO_KEEP, false)
                && matchesSavedStereoPair(devices)) {
            prefs.edit().putString(ChannelLayout.PREF_KEY,
                    ChannelLayout.toPref(ChannelLayout.STEREO)).apply();
        }
        if (casting) {
            stopCasting();
        }
        persistSelection();
        pendingDevices = devices;
        ensurePermissions(() -> {
            if (sourceMode == 0 && !dlnaMode) {
                AutoCastAccessibilityService.armIfEnabled(this);
                MediaProjectionManager manager =
                        (MediaProjectionManager) getSystemService(Context.MEDIA_PROJECTION_SERVICE);
                startActivityForResult(manager.createScreenCaptureIntent(), REQ_PROJECTION);
            } else {
                startCastService(devices, 0, null);
            }
        });
    }

    private boolean maybeRecommendStereo(List<DeviceScanner.Device> devices) {
        if (isIndependentCasting()
                || devices.size() != 2
                || prefs.getBoolean(PREF_STEREO_RECOMMEND_ANSWERED, false)) {
            return false;
        }

        prefs.edit().putBoolean(PREF_STEREO_RECOMMEND_ANSWERED, true).apply();
        List<DeviceScanner.Device> targets = new ArrayList<>(devices);
        new GlassDialog.Builder(this, glassBackdrop)
                .title("启用左右声道分离？")
                .message("已选择两台 HomePod。启用「左右声道分离」后，"
                        + "本 App 将通过两条独立 AirPlay 会话分别发送左、右声道，"
                        + "在 App 内组成立体声，无需在 Apple「家庭」App 中配对。\n\n"
                        + "确认后会记住这对设备；再次选择同一对时会继续左右分离。"
                        + "也可随时在「音频」页手动关闭。")
                .positive("启用左右声道分离", () -> {
                    saveStereoChannels(targets);
                    prefs.edit()
                            .putString(ChannelLayout.PREF_KEY,
                                    ChannelLayout.toPref(ChannelLayout.STEREO))
                            .putBoolean(PREF_STEREO_AUTO_KEEP, true)
                            .apply();
                    updateCastButton();
                    if (audioPage != null) {
                        audioPage.refresh(channelPair());
                    }
                    connect(targets);
                })
                .negative("保持独立投送", () -> {
                    prefs.edit()
                            .putString(ChannelLayout.PREF_KEY,
                                    ChannelLayout.toPref(ChannelLayout.MULTI))
                            .putBoolean(PREF_STEREO_AUTO_KEEP, false)
                            .apply();
                    updateCastButton();
                    if (audioPage != null) {
                        audioPage.refresh(channelPair());
                    }
                    connect(targets);
                })
                .show();
        return true;
    }

    public void requestNotificationPermission(Runnable onGranted, Runnable onDenied) {
        if (Build.VERSION.SDK_INT < 33
                || checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                == PackageManager.PERMISSION_GRANTED) {
            if (onGranted != null) {
                onGranted.run();
            }
            return;
        }
        pendingNotificationAction = onGranted;
        pendingNotificationDenied = onDenied;
        requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIFICATION);
    }

    private void ensurePermissions(Runnable then) {
        List<String> missing = new ArrayList<>();

        if (!dlnaMode && SourceMode.needsRecordPermission(sourceMode)
                && checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED) {
            missing.add(Manifest.permission.RECORD_AUDIO);
        }
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            missing.add(Manifest.permission.POST_NOTIFICATIONS);
        }
        if (missing.isEmpty()) {
            ensureShizukuReady(then);
            return;
        }
        pendingAction = () -> ensureShizukuReady(then);
        requestPermissions(missing.toArray(new String[0]), REQ_PERMS);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_NOTIFICATION) {
            boolean granted = Build.VERSION.SDK_INT < 33
                    || (grantResults.length > 0
                    && grantResults[0] == PackageManager.PERMISSION_GRANTED);
            Runnable action = pendingNotificationAction;
            Runnable denied = pendingNotificationDenied;
            pendingNotificationAction = null;
            pendingNotificationDenied = null;
            if (granted) {
                if (action != null) {
                    action.run();
                }
            } else {
                GlassToast.show(this, "需要允许通知权限，锁屏音量控制才能使用", true);
                if (denied != null) {
                    denied.run();
                }
            }
            return;
        }
        if (requestCode != REQ_PERMS) {
            return;
        }
        boolean recordGranted = true;
        for (int i = 0; i < permissions.length; i++) {
            if (Manifest.permission.RECORD_AUDIO.equals(permissions[i])
                    && grantResults[i] != PackageManager.PERMISSION_GRANTED) {
                recordGranted = false;
            }
        }
        if (!recordGranted) {
            pendingAction = null;
            GlassToast.show(this, "需要录音权限才能采集音频", true);
            return;
        }
        Runnable action = pendingAction;
        pendingAction = null;
        if (action != null) {
            action.run();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQ_PROJECTION) {
            return;
        }
        AutoCastAccessibilityService.disarm();
        if (resultCode != RESULT_OK || data == null) {
            GlassToast.show(this, "已取消录屏授权，无法捕获内部音频", true);
            return;
        }
        if (pendingDevices != null && !pendingDevices.isEmpty()) {
            startCastService(pendingDevices, resultCode, data);
        }
    }

    private int currentChannelLayout() {
        if (isIndependentCasting()) {
            return ChannelLayout.MULTI;
        }
        int layout = ChannelLayout.fromPref(prefs.getString(ChannelLayout.PREF_KEY, "multi"));
        return ChannelLayout.supports(layout, selected.size()) ? layout : ChannelLayout.MULTI;
    }

    private void maybePromptBatteryWhitelist() {
        if (prefs.getBoolean("battery_whitelist_prompted", false)) {
            return;
        }
        try {
            PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
            if (pm != null && pm.isIgnoringBatteryOptimizations(getPackageName())) {
                return;
            }
        } catch (Throwable ignored) {
        }
        prefs.edit().putBoolean("battery_whitelist_prompted", true).apply();
        new GlassDialog.Builder(this, glassBackdrop)
                .title("让投送在后台更稳")
                .message("系统可能在锁屏或切到后台后限制响投的投送连接。\n\n"
                        + "建议把响投加入电池优化白名单，并在设置里打开「后台保活」。\n\n"
                        + "路径：设置 → 电池 → 电池优化 → 响投 → 不限制。")
                .positive("去设置", () -> {
                    try {
                        startActivity(new Intent(
                                Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                                Uri.parse("package:" + getPackageName())));
                    } catch (Throwable e) {
                        try {
                            startActivity(new Intent(
                                    Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
                        } catch (Throwable ignored) {
                            GlassToast.show(this, "无法打开电池设置，请手动前往", true);
                        }
                    }
                })
                .negative("暂不", null)
                .show();
    }

    private void startCastService(List<DeviceScanner.Device> devices, int resultCode, Intent data) {
        if (devices == null || devices.isEmpty()) {
            return;
        }
        if (dlnaMode) {
            DlnaIdleService.ensureStarted(this);
        }
        DeviceScanner.Device first = devices.get(0);
        StringBuilder names = new StringBuilder();
        String[] encoded = new String[devices.size()];
        for (int i = 0; i < devices.size(); i++) {
            DeviceScanner.Device d = devices.get(i);
            if (names.length() > 0) {
                names.append(" + ");
            }
            names.append(d.name);
            encoded[i] = d.name + "\u0001" + d.host + "\u0001" + d.port + "\u0001"
                    + d.model + "\u0001" + d.codecs + "\u0001" + d.encryption + "\u0001"
                    + d.txtSummary + "\u0001" + (d.requiresPassword ? "1" : "0");
        }
        Intent intent = new Intent(this, CastingService.class)
                .setAction(CastingService.ACTION_START)
                .putExtra(CastingService.EXTRA_HOST, first.host)
                .putExtra(CastingService.EXTRA_PORT, first.port)
                .putExtra(CastingService.EXTRA_NAME, names.toString())
                .putExtra(CastingService.EXTRA_MODEL, first.model)
                .putExtra(CastingService.EXTRA_CN, first.codecs)
                .putExtra(CastingService.EXTRA_ET, first.encryption)
                .putExtra(CastingService.EXTRA_TXT, first.txtSummary)
                .putExtra(CastingService.EXTRA_DEVICES, encoded)
                .putExtra(CastingService.EXTRA_STEREO,
                        currentChannelLayout() == ChannelLayout.STEREO && devices.size() == 2)
                .putExtra(CastingService.EXTRA_CHANNEL_LAYOUT, currentChannelLayout())
                .putExtra(CastingService.EXTRA_CHANNEL_DELAY_MS,
                        prefs.getInt(ChannelLayout.PREF_STEREO_DELAY_MS, 0))
                .putExtra(CastingService.EXTRA_SWAP_STEREO,
                        !isIndependentCasting()
                                && devices.size() == 2
                                && prefs.getString("stereo_left_host", "")
                                .equals(devices.get(1).host))
                .putExtra(CastingService.EXTRA_INTERNAL,
                        !dlnaMode && sourceMode == SourceMode.INTERNAL)
                .putExtra(CastingService.EXTRA_SHIZUKU,
                        !dlnaMode && sourceMode == SourceMode.SHIZUKU)
                .putExtra(CastingService.EXTRA_ROOT,
                        !dlnaMode && sourceMode == SourceMode.ROOT)
                .putExtra(CastingService.EXTRA_DLNA, dlnaMode)
                .putExtra(CastingService.EXTRA_SOURCE_MODE, sourceMode)
                .putExtra(CastingService.EXTRA_LATENCY, playbackDelayFrames())
                .putExtra(CastingService.EXTRA_GLOW, chkGlow.isChecked());
        if (data != null) {
            intent.putExtra(CastingService.EXTRA_RESULT_CODE, resultCode);
            intent.putExtra(CastingService.EXTRA_RESULT_DATA, data);
        }
        casting = true;
        prefs.edit().putBoolean(
                CastCoordinator.PREF_AUTO_SYNC_COMPENSATION, false).apply();
        CastCoordinator.get().setAutoSyncCompensationEnabled(false);

        CastCoordinator.get().setInitialVolume(-1);
        setStatus(dlnaMode ? "正在连接（DLNA）" : "正在连接", "", R.color.warn, true);
        if (Build.VERSION.SDK_INT >= 26) {
            startForegroundService(intent);
        } else {
            startService(intent);
        }
        main.postDelayed(this::maybePromptBatteryWhitelist, 1400L);

        waitForCastReady(0);
    }

    private void waitForCastReady(int attempt) {
        main.postDelayed(() -> {
            if (!casting || isFinishing() || isDestroyed()) {
                return;
            }
            if (CastCoordinator.get().readyForPlayback()) {
                openControl();
                return;
            }
            if (attempt < 360) {
                waitForCastReady(attempt + 1);
            }
        }, 250L);
    }

    private void openControl() {
        if (currentPage == PAGE_PLAYER) {
            return;
        }
        showPage(PAGE_PLAYER);
    }

    private void scheduleTabGlassRefresh() {
        if (bottomNav == null || tabGlassRefreshPosted) {
            return;
        }

        tabGlassRefreshPosted = true;
        bottomNav.postOnAnimation(() -> {
            tabGlassRefreshPosted = false;
            bottomNav.refreshBackdrop();
        });
    }

    private void refreshTabGlassSoon() {
        if (bottomNav != null) {
            bottomNav.postDelayed(bottomNav::refreshBackdrop, 480L);
        }
    }

    private void pulseTabGlass(int framesLeft) {
        if (bottomNav == null || framesLeft <= 0) {
            return;
        }
        bottomNav.refreshBackdrop();
        bottomNav.postOnAnimation(() -> pulseTabGlass(framesLeft - 1));
    }

    private void showPage(int index) {
        showPage(index, true);
    }

    private void showPage(int index, boolean animate) {
        if (pageContainer == null || index < PAGE_PLAYER || index > PAGE_SETTINGS) {
            return;
        }
        prefs.edit().putInt("last_tab_v2", index).apply();
        int oldPage = currentPage;
        boolean changed = oldPage != index;
        currentPage = index;
        int generation = ++pageTransitionGeneration;
        cancelPageBlur();

        if (playerPage != null) {
            if (index == PAGE_PLAYER) {
                playerPage.onShown();
            } else {
                playerPage.onHidden();
            }
        }
        if (audioPage != null) {
            if (index == PAGE_AUDIO) {
                audioPage.onShown();
                audioPage.refresh(channelPair());
                main.postDelayed(() -> maybeShowGlowCompatibilityGuide(false), 420);
            } else {
                audioPage.onHidden();
            }
        }
        if (index == PAGE_SETTINGS && settingsPage != null) {
            settingsPage.refresh();
        }

        if (index == PAGE_HOME) {
            homeScroll.setVisibility(View.VISIBLE);
            pageContainer.setVisibility(View.VISIBLE);
        } else {

            homeScroll.setVisibility(oldPage == PAGE_HOME ? View.VISIBLE : View.GONE);
            pageContainer.setVisibility(View.VISIBLE);
        }
        setTransitionChildren(oldPage, index);

        if (bottomNav != null && bottomNav.getSelectedTab() != index) {
            bottomNav.setSelectedTab(index, animate);
        }
        refreshTabGlassSoon();

        if (!changed || !animate) {
            applyPageVisibility(index);
            resetPageVisual(homeScroll);
            resetPageVisual(playerPageView);
            resetPageVisual(audioPageView);
            resetPageVisual(settingsPageView);
            return;
        }

        pulseTabGlass(30);
        View oldView = pageView(oldPage);
        View newView = pageView(index);
        if (oldView == null || newView == null || oldView == newView) {
            applyPageVisibility(index);
            return;
        }

        oldView.animate().cancel();
        newView.animate().cancel();
        resetPageVisual(oldView);
        resetPageVisual(newView);
        oldView.setVisibility(View.VISIBLE);
        newView.setVisibility(View.VISIBLE);

        newView.setAlpha(0f);
        newView.setScaleX(0.965f);
        newView.setScaleY(0.965f);
        newView.setTranslationY(dp(12));

        animatePageBlur(newView, dp(7), 0f, 430, generation);
        oldView.animate()
                .alpha(0f)
                .scaleX(0.985f)
                .scaleY(0.985f)
                .translationY(-dp(6))
                .setDuration(240)
                .setInterpolator(new DecelerateInterpolator())
                .start();
        newView.animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .translationY(0f)
                .setDuration(430)
                .setInterpolator(new SpringInterpolator(0.56f, 2.2f))
                .withEndAction(() -> settlePageTransition(index, generation))
                .start();

        main.postDelayed(() -> {
            if (generation != pageTransitionGeneration) {
                return;
            }
            oldView.setVisibility(View.GONE);
        }, 280);

        main.postDelayed(() -> settlePageTransition(index, generation), 560);
    }

    private void setTransitionChildren(int oldPage, int newPage) {
        boolean oldPlayer = oldPage == PAGE_PLAYER;
        boolean oldAudio = oldPage == PAGE_AUDIO;
        boolean oldSettings = oldPage == PAGE_SETTINGS;
        boolean newPlayer = newPage == PAGE_PLAYER;
        boolean newAudio = newPage == PAGE_AUDIO;
        boolean newSettings = newPage == PAGE_SETTINGS;
        if (newPage == PAGE_HOME) {
            playerPageView.setVisibility(oldPlayer ? View.VISIBLE : View.GONE);
            audioPageView.setVisibility(oldAudio ? View.VISIBLE : View.GONE);
            settingsPageView.setVisibility(oldSettings ? View.VISIBLE : View.GONE);
        } else {
            playerPageView.setVisibility(oldPlayer || newPlayer ? View.VISIBLE : View.GONE);
            audioPageView.setVisibility(oldAudio || newAudio ? View.VISIBLE : View.GONE);
            settingsPageView.setVisibility(oldSettings || newSettings ? View.VISIBLE : View.GONE);
        }
    }

    private void settlePageTransition(int index, int generation) {
        if (generation != pageTransitionGeneration) {
            return;
        }
        applyPageVisibility(index);
        resetPageVisual(homeScroll);
        resetPageVisual(playerPageView);
        resetPageVisual(audioPageView);
        resetPageVisual(settingsPageView);
        clearPageBlur();
    }

    private View pageView(int index) {
        if (index == PAGE_PLAYER) {
            return playerPageView;
        }
        if (index == PAGE_HOME) {
            return homeScroll;
        }
        return index == PAGE_AUDIO ? audioPageView : settingsPageView;
    }

    private void applyPageVisibility(int index) {
        if (index == PAGE_HOME) {
            homeScroll.setVisibility(View.VISIBLE);
            pageContainer.setVisibility(View.GONE);
            playerPageView.setVisibility(View.GONE);
            audioPageView.setVisibility(View.GONE);
            settingsPageView.setVisibility(View.GONE);
        } else {
            homeScroll.setVisibility(View.GONE);
            pageContainer.setVisibility(View.VISIBLE);
            playerPageView.setVisibility(index == PAGE_PLAYER ? View.VISIBLE : View.GONE);
            audioPageView.setVisibility(index == PAGE_AUDIO ? View.VISIBLE : View.GONE);
            settingsPageView.setVisibility(index == PAGE_SETTINGS ? View.VISIBLE : View.GONE);
        }
    }

    private void resetPageVisual(View view) {
        if (view == null) {
            return;
        }
        view.animate().cancel();
        view.setAlpha(1f);
        view.setScaleX(1f);
        view.setScaleY(1f);
        view.setTranslationY(0f);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            view.setRenderEffect(null);
        }
    }

    private void cancelPageBlur() {
        if (pageBlurAnimator != null) {
            pageBlurAnimator.cancel();
            pageBlurAnimator = null;
        }
        clearPageBlur();
    }

    private void clearPageBlur() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (homeScroll != null) homeScroll.setRenderEffect(null);
            if (playerPageView != null) playerPageView.setRenderEffect(null);
            if (audioPageView != null) audioPageView.setRenderEffect(null);
            if (settingsPageView != null) settingsPageView.setRenderEffect(null);
        }
    }

    private void animatePageBlur(View view, float from, float to, long duration, int generation) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || view == null) {
            return;
        }
        pageBlurAnimator = ValueAnimator.ofFloat(from, to);
        pageBlurAnimator.setDuration(duration);
        pageBlurAnimator.setInterpolator(new DecelerateInterpolator());
        pageBlurAnimator.addUpdateListener(a -> {
            if (generation != pageTransitionGeneration) {
                return;
            }
            float radius = (float) a.getAnimatedValue();
            if (radius <= 0.2f) {
                view.setRenderEffect(null);
            } else {
                view.setRenderEffect(RenderEffect.createBlurEffect(
                        radius, radius, Shader.TileMode.CLAMP));
            }
        });
        pageBlurAnimator.start();
    }

    private void rescanDevices() {
        if (!appStarted) {
            showPrivacyConsent();
            return;
        }
        deviceEmpty.setText("正在查找设备…");
        if (discovery != null) {
            discovery.stop();
            discovery.resetDelivered();
            if (airplayDiscovery != null) {
                airplayDiscovery.stop();
                airplayDiscovery.resetDelivered();
            }
            devices.clear();
            updateCastButton();
            updateIndependentCastVisibility();
            updateStereoPairCard();
            deviceList.removeAllViews();
            deviceEmpty.setVisibility(View.VISIBLE);
            main.postDelayed(discovery::start, 600);
            if (airplayDiscovery != null) {
                main.postDelayed(airplayDiscovery::start, 600);
            }
        }
        GlassToast.show(this, "重新扫描中…", false);
    }

    private void showLogDialog() {
        if (!Diag.isEnabled()) {
            new GlassDialog.Builder(this, glassBackdrop)
                    .title("运行日志")
                    .message("运行日志当前已关闭。\n\n"
                            + "请在「设置」→「运行日志」中打开开关后再查看；"
                            + "开启后会记录连接、协议与错误信息，默认关闭。")
                    .positive("知道了", null)
                    .show();
            return;
        }
        String text = Diag.dump();
        if (text == null || text.trim().isEmpty()) {
            text = "暂无日志。开始投送、重新扫描或切换播放源后，这里会显示运行信息。";
        } else if (text.length() > 12000) {
            text = text.substring(text.length() - 12000);
        }
        new GlassDialog.Builder(this, glassBackdrop)
                .title("运行日志")
                .message(text)
                .positive("导出 ZIP", this::exportLogs)
                .negative("关闭", null)
                .show();
    }

    private void exportLogs() {
        try {
            java.io.File file = LogExporter.export(this);
            LogExporter.share(this, file);
        } catch (Throwable e) {
            GlassToast.show(this, "日志导出失败：" + e.getMessage(), true);
        }
    }

    private void stopCasting() {
        pendingDevices = null;
        CastCoordinator.get().stop();
        stopService(new Intent(this, CastingService.class));
        casting = false;
        setStatus("已停止", "", R.color.muted, false);
        updateCastButton();
    }

    private void onDlnaSwitchChanged(boolean checked) {
        if (prefs == null) {
            return;
        }
        boolean wasDlna = dlnaMode;
        dlnaMode = checked;
        prefs.edit().putBoolean(PREF_DLNA_MODE, checked).apply();
        updateDlnaUi();
        if (checked) {
            DlnaIdleService.ensureStarted(this);
            if (casting) {
                stopCasting();
                setStatus("准备就绪", "", R.color.ok, false);
            }
            updateDlnaUi();
            showDlnaTutorial();
        } else {
            dlnaSourcePrompted = false;
            dlnaPromptPending = false;
            CastCoordinator.get().stopMetadataMonitor();
            if (wasDlna && casting) {
                stopCasting();
                setStatus("准备就绪", "", R.color.ok, false);
            }
            DlnaIdleService.finish(this);
            main.removeCallbacks(dlnaTick);
        }
    }

    private void updateDlnaUi() {
        if (dlnaSwitch != null && dlnaSwitch.isChecked() != dlnaMode) {
            syncingDlna = true;
            dlnaSwitch.setChecked(dlnaMode);
            syncingDlna = false;
        }
        if (sourceControl != null) {
            int sourceVisibility = dlnaMode ? View.GONE : View.VISIBLE;
            sourceControl.setVisibility(sourceVisibility);
            if (sourceLabel != null) {
                sourceLabel.setVisibility(sourceVisibility);
            }
            sourceControl.setEnabled(!dlnaMode);
            sourceControl.setAlpha(1f);
        }
        refreshDlnaHint();
        refreshAccessibilityToggle();
        main.removeCallbacks(dlnaTick);
        if (dlnaMode) {
            main.postDelayed(dlnaTick, 600L);
        }
    }

    private void showDlnaTutorial() {
        if (isFinishing() || isDestroyed()) {
            return;
        }
        new GlassDialog.Builder(this, glassBackdrop)
                .icon(R.drawable.ic_airplay)
                .title("DLNA 投送已开启")
                .message("1. 打开支持 DLNA 投送功能的音乐 App。\n"
                        + "2. 在播放页点「投送 / 连接设备」。\n"
                        + "3. 选择「响投 (HomePod)」。\n"
                        + "4. 回到响投的 HomePod 页面，点「开始投送」，声音就会投送至 HomePod。")
                .positive("知道了", null)
                .show();
    }

    private void showDlnaConnectedPrompt() {
        if (isFinishing() || isDestroyed()) {
            return;
        }
        new GlassDialog.Builder(this, glassBackdrop)
                .icon(R.drawable.ic_homepod)
                .title("已连接 DLNA 投送")
                .message("检测到音乐 App 正在通过 DLNA 投送音频。\n\n"
                        + "点击「去投送」回到 HomePod 页面，选择音箱并点「开始投送」，"
                        + "音频就会从 HomePod 播放。")
                .positive("去投送", () -> showPage(PAGE_HOME))
                .negative("稍后", null)
                .show();
    }

    private void refreshDlnaHint() {
        if (dlnaHint == null) {
            return;
        }
        boolean hasSource = dlnaMode && DlnaBridge.hasSource();
        if (!hasSource) {
            dlnaSourcePrompted = false;
            dlnaPromptPending = false;
        } else if (!dlnaSourcePrompted) {
            dlnaSourcePrompted = true;
            if (resumed) {
                showDlnaConnectedPrompt();
            } else {
                dlnaPromptPending = true;
            }
        }
        if (dlnaDisconnect != null) {
            dlnaDisconnect.setVisibility(dlnaMode && DlnaBridge.hasSource()
                    ? View.VISIBLE : View.GONE);
        }
        if (!dlnaMode) {
            dlnaHint.setText("开启后可由音乐 App 直接把音频投到 HomePod");
            return;
        }
        if (!DlnaBridge.isRunning()) {
            dlnaHint.setText("DLNA 正在启动，请稍候…");
            return;
        }
        if (DlnaBridge.hasSource()) {
            CastCoordinator.get().ensureMetadataMonitor(this);
            dlnaHint.setText("正在接收音乐 App 的投送 · 如需停止请点下方「断开 DLNA 连接」");
            return;
        }
        dlnaHint.setText("DLNA 功能已开启，请前往音乐 App 的投送功能选择「响投 (HomePod)」");
    }

    private void selectSourceMode(int index) {
        if (dlnaMode) {
            dlnaMode = false;
            prefs.edit().putBoolean(PREF_DLNA_MODE, false).apply();
            if (casting) {
                stopCasting();
            }
        }
        int previous = sourceMode;
        sourceMode = uiSourceMode(SourceMode.clamp(index));
        SourceMode.save(this, sourceMode);
        updateSourceUi();
        if (sourceMode == SourceMode.SHIZUKU && previous != SourceMode.SHIZUKU) {
            requestShizukuPermission();
        }
        if (sourceMode == SourceMode.ROOT && previous != SourceMode.ROOT
                && !rootPermissionGranted && !rootPermissionChecking) {
            requestRootPermission();
        }
    }

    private void onAccessibilitySwitchChanged(boolean checked) {
        if (prefs == null) {
            return;
        }
        prefs.edit().putBoolean(AutoCastAccessibilityService.PREF_AUTO_CAST, checked).apply();
        if (checked && !AutoCastAccessibilityService.isEnabled(this)) {
            GlassToast.show(this, "请在无障碍设置中开启「响投自动投屏」", false);
            openAccessibilitySettings();
            return;
        }
        if (!checked) {
            AutoCastAccessibilityService.disarm();
        }
        refreshAccessibilityToggle();
    }

    private void openAccessibilitySettings() {
        try {
            Intent intent = new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(intent);
        } catch (Throwable e) {
            Diag.log("accessibility", "打开无障碍设置失败: " + e.getMessage());
            GlassToast.show(this, "无法打开无障碍设置，请到系统设置中手动开启", true);
        }
    }

    private void refreshAccessibilityToggle() {
        if (accessibilityBlock == null || accessibilitySwitch == null || prefs == null) {
            return;
        }
        boolean show = sourceMode == SourceMode.INTERNAL && !dlnaMode;
        accessibilityBlock.setVisibility(show ? View.VISIBLE : View.GONE);
        if (!show) {
            return;
        }
        boolean serviceEnabled = AutoCastAccessibilityService.isEnabled(this);
        boolean wanted = prefs.getBoolean(AutoCastAccessibilityService.PREF_AUTO_CAST, false);
        syncingAccessibility = true;
        accessibilitySwitch.setChecked(wanted && serviceEnabled);
        syncingAccessibility = false;
        if (accessibilityHint != null) {
            if (!wanted) {
                accessibilityHint.setText(serviceEnabled
                        ? "自动选择已关闭；系统无障碍服务仍开启，可到系统设置中关闭"
                        : "授权后自动选择「整个屏幕」并确认系统投屏，无需停留在响投界面");
            } else if (!serviceEnabled) {
                accessibilityHint.setText("尚未授权，请到系统无障碍设置中开启「响投自动投屏」");
            } else {
                accessibilityHint.setText("已授权，启动内部音频时会自动选择「整个屏幕」");
            }
        }
    }

    private void ensureShizukuReady(Runnable then) {
        if (sourceMode != SourceMode.SHIZUKU) {
            then.run();
            return;
        }
        if (!ShizukuAccess.isBinderAvailable()) {
            pendingAction = null;
            GlassToast.show(this, ShizukuAccess.unavailableMessage(), true);
            return;
        }
        if (ShizukuAccess.hasPermission()) {
            then.run();
            return;
        }
        pendingAction = then;
        requestShizukuPermission();
    }

    private void requestShizukuPermission() {
        if (shizukuPermissionChecking) {
            return;
        }
        if (!ShizukuAccess.isBinderAvailable()) {
            pendingAction = null;
            GlassToast.show(this, ShizukuAccess.unavailableMessage(), true);
            return;
        }
        if (ShizukuAccess.hasPermission()) {
            if (sourceMode == SourceMode.SHIZUKU) {
                GlassToast.show(this, "Shizuku 已授权", false);
                Runnable action = pendingAction;
                pendingAction = null;
                if (action != null) {
                    action.run();
                }
            }
            return;
        }
        try {
            if (Shizuku.shouldShowRequestPermissionRationale()) {
                pendingAction = null;
                GlassToast.show(this,
                        "Shizuku 权限已被拒绝，请到 Shizuku 中允许「响投」后再试。",
                        true);
                return;
            }
            shizukuPermissionChecking = true;
            GlassToast.show(this, "正在请求 Shizuku 权限，请允许「响投」", false);
            Shizuku.requestPermission(REQ_SHIZUKU);
        } catch (Throwable e) {
            shizukuPermissionChecking = false;
            pendingAction = null;
            Diag.log("shizuku", "请求 Shizuku 权限失败: " + e.getMessage());
            GlassToast.show(this, "请求 Shizuku 权限失败：" + e.getMessage(), true);
        }
    }

    private void onShizukuPermissionResult(int requestCode, int grantResult) {
        if (requestCode != REQ_SHIZUKU) {
            return;
        }
        shizukuPermissionChecking = false;
        boolean granted = grantResult == PackageManager.PERMISSION_GRANTED;
        if (!granted) {
            pendingAction = null;
            GlassToast.show(this,
                    "Shizuku 授权被拒绝。请在 Shizuku 中允许「响投」再选择该音源。",
                    true);
            return;
        }
        GlassToast.show(this, "Shizuku 权限已授予", false);
        Runnable action = pendingAction;
        pendingAction = null;
        if (sourceMode == SourceMode.SHIZUKU && action != null) {
            action.run();
        }
    }

    private void requestRootPermission() {
        if (rootPermissionChecking) {
            return;
        }
        rootPermissionChecking = true;
        rootPermissionError = null;
        updateSourceUi();
        GlassToast.show(this, "正在请求 root 权限，请在 root 管理器中允许", false);
        new Thread(() -> {
            RootAccess.Result result = RootAccess.probe();
            main.post(() -> {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                rootPermissionChecking = false;
                rootPermissionGranted = result.granted;
                rootPermissionError = result.granted ? null : result.message;
                prefs.edit().putBoolean("root_ever_granted", result.granted).apply();
                updateSourceUi();
                if (audioPage != null) {
                    audioPage.refresh(channelPair());
                }

                if (sourceMode == SourceMode.ROOT) {
                    GlassToast.show(MainActivity.this,
                            result.granted ? "Root 权限已授予"
                                    : "Root 授权失败：" + result.message,
                            !result.granted);
                }
            });
        }, "root-permission").start();
    }

    private int uiSourceMode(int mode) {
        return mode == SourceMode.DIRECT ? SourceMode.INTERNAL : mode;
    }

    private void updateSourceUi() {
        sourceMode = uiSourceMode(SourceMode.clamp(sourceMode));
        if (sourceControl.getSelected() != sourceMode) {
            sourceControl.setSelected(sourceMode, false);
        }
        refreshAccessibilityToggle();
    }

    private void refreshState() {
        updateDlnaUi();
        CastCoordinator engine = CastCoordinator.get();
        if (engine.isActive()) {
            casting = true;
            if (engine.isStarting()) {
                setStatus("正在连接", engine.targetName(), R.color.warn, true);
            } else {
                setStatus("正在投送", engine.targetName(), R.color.ok, false);
            }
        } else {
            casting = false;
            setStatus("准备就绪", "", R.color.ok, false);
        }
        updateCastButton();
        if (currentPage == PAGE_PLAYER && playerPage != null) {
            playerPage.refresh();
        }
    }

    private void setStatus(String mainText, String sub, int colorRes, boolean spinner) {
        String line = mainText == null ? "" : mainText;
        if (sub != null && !sub.trim().isEmpty()) {
            line = line + " · " + sub;
        }
        statusMain.setText(line);
        statusDot.setBackgroundTintList(ColorStateList.valueOf(getColor(colorRes)));
        statusSpin.setVisibility(spinner ? View.VISIBLE : View.GONE);
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void appendLog(String line) {
        if (line == null || line.isEmpty()) {
            return;
        }
        logBuffer.append(line).append('\n');
        if (logBuffer.length() > 24000) {
            logBuffer.delete(0, logBuffer.length() - 20000);
        }
        logText.setText(logBuffer.toString());
        logScroll.post(() -> logScroll.fullScroll(View.FOCUS_DOWN));
    }

    private int playbackDelayFrames() {
        if (!prefs.getBoolean("playback_extra_delay_migrated", false)) {
            prefs.edit()
                    .putInt("playback_delay_ms", 0)
                    .putBoolean("playback_extra_delay_migrated", true)
                    .apply();
        }
        int ms = prefs.getInt("playback_delay_ms", 0);
        ms = Math.max(0, Math.min(10000, ms));
        return ms * 44100 / 1000;
    }

    private void addTileToControlCenter() {
        if (Build.VERSION.SDK_INT >= 33) {
            StatusBarManager manager = getSystemService(StatusBarManager.class);
            if (manager == null) {
                GlassToast.show(this, "当前系统不支持直接添加，请下拉控制中心手动编辑", true);
                return;
            }
            try {
                manager.requestAddTileService(
                        new ComponentName(this, CastTileService.class),
                        "响投投送",
                        Icon.createWithResource(this, R.drawable.ic_homepod),
                        getMainExecutor(),
                        result -> {
                            if (result == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED
                                    || result == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED) {
                                GlassToast.show(this, "已添加到控制中心", false);
                            } else {
                                GlassToast.show(this, "未添加，可下拉控制中心点编辑手动添加", true);
                            }
                        });
            } catch (Exception e) {
                GlassToast.show(this, "添加失败，请下拉控制中心手动编辑", true);
            }
            return;
        }
        try {
            startActivity(new Intent("android.settings.QUICK_SETTINGS"));
        } catch (Exception e) {
            GlassToast.show(this, "请下拉控制中心，点编辑添加“响投投送”", false);
        }
    }

    private void showManualDialog() {
        EditText input = new EditText(this);
        input.setHint("例如 192.168.1.23");
        input.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        input.setSingleLine(true);
        input.setTextSize(15);
        input.setTextColor(getColor(R.color.text));
        input.setHintTextColor(getColor(R.color.muted));
        input.setBackgroundResource(R.drawable.bg_dialog_input);
        int inputPad = (int) (14 * getResources().getDisplayMetrics().density);
        input.setPadding(inputPad, inputPad / 2, inputPad, inputPad / 2);
        FrameLayout wrap = new FrameLayout(this);
        int pad = (int) (20 * getResources().getDisplayMetrics().density);
        wrap.setPadding(pad, pad / 2, pad, 0);
        wrap.addView(input, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        new GlassDialog.Builder(this, glassBackdrop)
                .title("手动添加 HomePod")
                .message("HomePod 的 IP 地址可在「家庭」App 或路由器管理后台查看；端口默认为 7000。")
                .content(wrap)
                .positive("连接", () -> {
                    String ip = input.getText().toString().trim();
                    if (ip.isEmpty()) {
                        return;
                    }
                    DeviceScanner.Device device = new DeviceScanner.Device("手动设备", ip, 7000,
                            "手动添加", "0,1", "0", "");
                    addDevice(device);
                    selected.clear();
                    selected.add(device.host + ":" + device.port);
                    persistSelection();
                    updateSelectionRows();
                    updateCastButton();
                    connect(java.util.Collections.singletonList(device));
                })
                .negative("取消", null)
                .show();
    }

    private void maybeShowFirstRunGuide() {
        if (!appStarted || privacyDialogShowing
                || isFinishing() || isDestroyed() || prefs == null) {
            return;
        }
        if (prefs.getBoolean(PREF_FIRST_RUN_GUIDE, false)) {
            maybeShowGlowCompatibilityGuide(false);
            return;
        }
        prefs.edit().putBoolean(PREF_FIRST_RUN_GUIDE, true).apply();
        new GlassDialog.Builder(this, glassBackdrop)
                .title("使用说明")
                .message("费用说明\n"
                        + "本版本响投免费使用，无任何收费功能，也不含订阅、内购或付费解锁。"
                        + "若你是通过付费方式获得本应用，请直接联系卖家退款；作者未授权任何渠道销售本应用。\n\n"
                        + "使用步骤\n"
                        + "1. 手机与 HomePod 连接同一 Wi-Fi。\n"
                        + "2. 在「家庭」App 中为 HomePod 开启扬声器访问权限。\n"
                        + "3. 在首页选择 HomePod，点「开始投送」。\n"
                        + "4. 首次使用「内部音频」需授权录屏。\n\n"
                        + "完整说明可在「设置」→「使用说明」中查看。")
                .positive("开始使用", () -> main.postDelayed(
                        () -> maybeShowGlowCompatibilityGuide(false), 250))
                .show();
    }

    private void showHelp() {
        String msg = "费用说明\n"
                + "本版本响投免费使用，无任何收费功能，也不含订阅、内购或付费解锁。"
                + "若你是通过付费方式获得本应用，请直接联系卖家退款；作者未授权任何渠道销售本应用。\n\n"
                + "使用步骤\n"
                + "1. 将手机与 HomePod 连接至同一 Wi-Fi 网络。\n"
                + "2. 选择「内部音频」，然后在设备列表中选择 HomePod。\n"
                + "3. 系统请求录屏授权时，选择「立即开始」。该权限仅用于采集音频。\n"
                + "4. 打开任意音乐或视频 App 播放，声音将由 HomePod 输出。\n\n"
                + "HomePod 访问权限\n"
                + "请先在「家庭」App 中长按 HomePod，进入「设置」→「扬声器访问权限」，"
                + "选择「同一网络中的任何人」或「所有人」。否则第三方设备将无法连接。\n\n"
                + "常见问题\n"
                + "· 无法搜索到设备：通常由路由器的 AP 隔离或访客网络所致。可尝试使用「手动添加」输入 IP 地址。\n"
                + "· 提示 ANNOUNCE 被拒绝：设备可能要求密码，或仅接受 AirPlay 2 加密连接；请查看日志中的 et 字段。\n"
                + "· 已连接但无声音：请检查手机媒体音量、播放 App 是否允许多媒体采集，以及播放源是否正确。\n"
                + "· 有声音但断续：请在「音频」页打开「弱网模式」；仍断续再调高播放延迟。\n"
                + "· 每次均需授权录屏：此为 Android 系统限制，无法绕过。\n\n"
                + "说明\n"
                + "本 App 使用 AirPlay 2，可同时选择多台 HomePod，每台均为独立投送；"
                + "选择两台时可组合为一对 App 内立体声扬声器，分别发送左右声道。"
                + "选择「分别投送」时，响投会为每台发送完整立体声；"
                + "若它们仍在「家庭」App 中组合，接收端可能按左右成员分声。"
                + "组合后长按 HomePod 页的组合卡片可拆散。"
                + "App 不加入「家庭」App 的整组或组 leader 投送，也不会改动家庭中的组合设置。"
                + "全部音频仅在家中局域网内传输，不会上传至任何服务器。";
        new GlassDialog.Builder(this, glassBackdrop)
                .title("使用说明")
                .message(msg)
                .positive("知道了", null)
                .show();
    }

    private void acquireMulticastLock() {
        try {
            WifiManager wifi = (WifiManager) getApplicationContext()
                    .getSystemService(Context.WIFI_SERVICE);
            if (wifi != null) {
                multicastLock = wifi.createMulticastLock("shengqiong-mdns");
                multicastLock.setReferenceCounted(false);
                multicastLock.acquire();
            }
        } catch (Exception e) {
            Diag.log("ui", "组播锁获取失败: " + e.getMessage());
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        GlassDialog.refreshVisible(this);
        if (dlnaPromptPending && dlnaMode && DlnaBridge.hasSource()) {
            dlnaPromptPending = false;
            showDlnaConnectedPrompt();
        }
        if (dlnaMode) {
            DlnaIdleService.ensureStarted(this);
            main.removeCallbacks(dlnaTick);
            main.postDelayed(dlnaTick, 600L);
        }
        if (prefs != null) {
            SettingsPage.applyHideBackground(this,
                    prefs.getBoolean(SettingsPage.PREF_HIDE_BACKGROUND, false));
            SettingsPage.applyKeepAlive(this,
                    prefs.getBoolean(SettingsPage.PREF_KEEP_ALIVE, false));
        }
        if (!appStarted) {
            return;
        }
        refreshAccessibilityToggle();
        CastCoordinator.get().setCallback(this);
        refreshState();
        if (bottomNav != null && bottomNav.getSelectedTab() != currentPage) {
            bottomNav.setSelectedTab(currentPage);
        }
        if (currentPage == PAGE_PLAYER && playerPage != null) {
            playerPage.onShown();
        } else if (currentPage == PAGE_AUDIO && audioPage != null) {
            audioPage.onShown();
            audioPage.refresh(channelPair());
        } else if (currentPage == PAGE_SETTINGS && settingsPage != null) {
            settingsPage.refresh();
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        resumed = false;
        if (audioPage != null) {
            audioPage.onHidden();
        }
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if ((keyCode == KeyEvent.KEYCODE_VOLUME_UP
                || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN)
                && shouldControlCastVolumeWithKeys()) {
            volumeKeyConsumedCode = keyCode;
            long now = event.getEventTime();
            if (event.getRepeatCount() == 0 || now - lastVolumeKeyAt >= 130L) {
                int delta = keyCode == KeyEvent.KEYCODE_VOLUME_UP ? 5 : -5;
                int next = Math.max(0, Math.min(100,
                        CastCoordinator.get().volumePercent() + delta));
                CastCoordinator.get().setVolume(next);
                lastVolumeKeyAt = now;
            }
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        if (volumeKeyConsumedCode == keyCode
                && (keyCode == KeyEvent.KEYCODE_VOLUME_UP
                || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN)) {
            volumeKeyConsumedCode = 0;
            return true;
        }
        return super.onKeyUp(keyCode, event);
    }

    private boolean shouldControlCastVolumeWithKeys() {
        if (prefs == null
                || !prefs.getBoolean(CastingService.PREF_VOLUME_KEY_CONTROL, true)) {
            return false;
        }
        CastCoordinator c = CastCoordinator.get();
        return c.isActive() && !c.isStarting();
    }

    @Override
    public void onBackPressed() {
        if (currentPage != PAGE_HOME) {
            showPage(PAGE_HOME);
            return;
        }
        super.onBackPressed();
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putStringArrayList("selected_device_keys", new ArrayList<>(selected));
        outState.putInt("source_mode", sourceMode);
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (VolumeKeyRouter.handle(this, event)) {
            return true;
        }
        return super.dispatchKeyEvent(event);
    }

    @Override
    protected void onDestroy() {

        if (isFinishing() && !isChangingConfigurations()) {
            try {
                stopService(new Intent(this, CastingService.class));
            } catch (Throwable ignored) {
            }
        }
        super.onDestroy();
        Diag.removeListener(diagListener);
        if (playerPage != null) {
            playerPage.release();
        }
        if (audioPage != null) {
            audioPage.onHidden();
        }
        if (shizukuPermissionListener != null) {
            try {
                Shizuku.removeRequestPermissionResultListener(shizukuPermissionListener);
            } catch (Throwable ignored) {
            }
            shizukuPermissionListener = null;
        }
        CastCoordinator.get().setCallback(null);
        if (discovery != null) {
            discovery.stop();
        }
        if (airplayDiscovery != null) {
            airplayDiscovery.stop();
        }
        if (multicastLock != null && multicastLock.isHeld()) {
            multicastLock.release();
        }
    }

    private void onGlowToggled(boolean enabled) {
        prefs.edit().putBoolean("glow_enabled", enabled).apply();
        CastCoordinator.get().setGlowEnabled(enabled);
        if (!enabled) {
            GlassToast.show(this, "声音光晕已关闭，歌名与作者仍会发送", false);
            return;
        }
        maybeShowGlowCompatibilityGuide(true);
    }

    private void maybeShowGlowCompatibilityGuide(boolean askNotificationAfter) {
        if (isFinishing() || isDestroyed()
                || chkGlow == null || !chkGlow.isChecked()) {
            return;
        }
        if (!prefs.getBoolean("glow_compat_guide_shown_v2", false)) {
            prefs.edit().putBoolean("glow_compat_guide_shown_v2", true).apply();
            new GlassDialog.Builder(this, glassBackdrop)
                    .title("声音光晕使用条件")
                    .message("声音光晕会显示与正在播放内容的色彩和节奏相呼应的环境光。\n\n"
                            + "使用前请确认以下条件：\n"
                            + "• 支持机型：HomePod mini（第 1 代）、HomePod mini（第 2 代）、"
                            + "HomePod（第 2 代）及后续机型；HomePod（第 1 代）不支持。\n"
                            + "• 系统版本：HomePod 的 tvOS 需升级至 27.2.1 或更高版本。\n"
                            + "• 功能开关：请在 iPhone 或 iPad 的「家庭」App 中，"
                            + "为每台 HomePod 单独开启「声音光晕」。\n\n"
                            + "以上条件全部满足后，播放带有封面的音乐，光晕通常会在数秒内出现；"
                            + "视频内容不会触发声音光晕。\n\n"
                            + "关闭「声音光晕」后，封面不再发送，但歌名与作者仍会显示在 HomePod 上。")
                    .positive("我知道了", askNotificationAfter
                            ? this::maybeAskNotificationAccess : null)
                    .show();
        } else if (askNotificationAfter) {
            maybeAskNotificationAccess();
        }
    }

    private boolean hasNotificationAccess() {
        NotificationManager nm =
                (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        return nm != null && nm.isNotificationListenerAccessGranted(
                new ComponentName(this, NowPlayingListener.class));
    }

    private void maybeAskNotificationAccess() {
        if (hasNotificationAccess()) {
            return;
        }
        new GlassDialog.Builder(this, glassBackdrop)
                .title("读取系统播放器封面")
                .message("App 需要「通知使用权」才能读取 Android 原生播放器的当前歌曲、"
                        + "歌手及专辑封面，并在播放器页显示真实封面。\n\n"
                        + "本 App 不会保存或上传通知内容；未授权时，播放器页仅显示设备图标与占位文案。")
                .positive("去授权", () -> {
                    try {
                        startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));
                    } catch (Exception e) {
                        GlassToast.show(this, "请在系统设置里手动打开通知使用权", true);
                    }
                })
                .negative("暂不", null)
                .show();
    }

    @Override
    public void onSessionState(boolean active, String title, String sub) {
        main.post(() -> {
            if (!passwordPromptShowing && sub != null && sub.contains("密码")
                    && pendingDevices != null && !pendingDevices.isEmpty()) {
                DeviceScanner.Device target = passwordTargetFromStatus(sub);
                if (target != null) {
                    showPasswordDialog(target, pendingDevices);
                }
            }
            casting = active;
            boolean connecting = title != null && title.contains("连接");
            setStatus(title, sub, connecting ? R.color.warn : (active ? R.color.ok : R.color.muted),
                    connecting);
            updateCastButton();
            updateDlnaUi();
            if (audioPage != null) {
                audioPage.refresh(channelPair());
            }
        });
    }

    private DeviceScanner.Device passwordTargetFromStatus(String status) {
        if (pendingDevices == null || pendingDevices.isEmpty()) {
            return null;
        }
        for (DeviceScanner.Device device : pendingDevices) {
            if (device.name != null && !device.name.isEmpty()
                    && status.startsWith(device.name + "：")) {
                return device;
            }
        }
        for (DeviceScanner.Device device : pendingDevices) {
            if (device.requiresPassword
                    && AirPlayPasswordStore.get(this, device.host, device.passwordIdentity()).isEmpty()) {
                return device;
            }
        }
        return pendingDevices.size() == 1 ? pendingDevices.get(0) : null;
    }

    @Override
    public void onPasswordRequired(List<DeviceScanner.Device> devices,
                                   String deviceName, String host,
                                   boolean wrongPassword, boolean pairingRejected) {
        Diag.log("password", "设备请求密码 " + deviceName + " (" + host + ")"
                + (wrongPassword ? "，上次密码错误" : "")
                + (pairingRejected ? "，配对阶段认证失败" : ""));
        main.post(() -> {
            List<DeviceScanner.Device> targets = devices;
            if (targets == null || targets.isEmpty()) {
                targets = pendingDevices;
            }
            DeviceScanner.Device target = null;
            if (targets != null) {
                for (DeviceScanner.Device device : targets) {
                    if (device != null && device.host.equals(host)) {
                        target = device;
                        break;
                    }
                }
            }
            if (target == null) {
                for (DeviceScanner.Device device : this.devices.values()) {
                    if (device != null && device.host.equals(host)) {
                        target = device;
                        break;
                    }
                }
            }
            if (target == null) {
                return;
            }
            boolean stereoPair = isStereoPairTargets(targets);

            if (!wrongPassword && !pairingRejected
                    && !AirPlayPasswordStore.get(this, target.host,
                    target.passwordIdentity()).isEmpty()) {
                Diag.log("password", "已有保存密码，忽略重复弹窗 " + target.name);
                return;
            }
            passwordRequiredPending = true;
            if (wrongPassword) {
                if (targets != null) {
                    for (DeviceScanner.Device device : targets) {
                        if (device != null
                                && (stereoPair
                                || device.host.equals(host)
                                || device.isHomePod())) {
                            AirPlayPasswordStore.clear(this, device.host,
                                    device.passwordIdentity());
                        }
                    }
                } else {
                    AirPlayPasswordStore.clear(this, target.host,
                            target.passwordIdentity());
                }
            }
            if (targets == null || targets.isEmpty()) {
                targets = new ArrayList<>();
                targets.add(target);
            }
            showPasswordDialog(target, targets, wrongPassword, pairingRejected);
        });
    }

    @Override
    public void onPairingBackoff(List<DeviceScanner.Device> devices,
                                 String deviceName, int retryAfterSeconds) {
        Diag.log("password", "配对被限流 " + deviceName
                + "，建议冷却 " + retryAfterSeconds + " 秒");
        main.post(() -> {
            if (pairingBackoffShowing) {
                return;
            }
            List<DeviceScanner.Device> targets = devices;
            if (targets == null || targets.isEmpty()) {
                targets = pendingDevices;
            }
            if (targets == null || targets.isEmpty()) {
                return;
            }
            pairingBackoffShowing = true;
            showPairingBackoffDialog(new ArrayList<>(targets), deviceName,
                    retryAfterSeconds);
        });
    }

    private void showPairingBackoffDialog(List<DeviceScanner.Device> targets,
                                          String deviceName, int retryAfterSeconds) {
        String waitText = retryAfterSeconds >= 60
                ? Math.max(1, (retryAfterSeconds + 59) / 60) + " 分钟"
                : retryAfterSeconds + " 秒";
        String message = deviceName + " 在配对第一步（pair-setup M1）就返回了 backoff。"
                + "这说明 HomePod 正在限制配对，你输入的密码还没有被检查，所以不是密码错。\n\n"
                + "HomePod 不会自己解除限制，请先重启它：\n"
                + "1. 打开 iPhone「家庭」App，点这台 HomePod → 设置 → 重新启动 HomePod；\n"
                + "2. 或者拔掉 HomePod 电源，等 10 秒再插上。\n\n"
                + "重启完成后等 1 分钟，再点「我已重启，重试」。"
                + "设备当前建议等待约 " + waitText + "。";
        new GlassDialog.Builder(this, glassBackdrop)
                .title("HomePod 正在限制配对")
                .message(message)
                .cancelable(false)
                .positive("我已重启，重试", () -> {
                    pairingBackoffShowing = false;
                    for (DeviceScanner.Device device : targets) {
                        if (device != null) {
                            AirPlayPairingStore.clearBlocked(this, device.host,
                                    device.passwordIdentity());
                        }
                    }
                    Diag.log("password", "用户确认已重启 HomePod，清除限流冷却后重试");
                    connect(targets);
                })
                .negative("取消", () -> pairingBackoffShowing = false)
                .show();
    }

    @Override
    public void onVolumeReported(String device, int percent) {
        main.post(() -> {
            if (audioPage != null) {
                audioPage.updateVolumeFromReceiver();
            }
        });
    }

    @Override
    public void onSessionEnded(String reason) {
        main.post(() -> {
            stopService(new Intent(MainActivity.this, CastingService.class));
            pendingDevices = null;
            casting = false;
            boolean needPassword = passwordPromptShowing || passwordRequiredPending;
            if (needPassword) {
                setStatus("需要密码", "请输入 AirPlay 密码后重新连接",
                        R.color.warn, false);
            } else {
                setStatus("已断开", reason, R.color.err, false);
            }
            updateCastButton();
            if (audioPage != null) {
                audioPage.refresh(channelPair());
            }
            if (!needPassword) {
                GlassToast.show(MainActivity.this, reason, true);
            }
        });
    }
}
