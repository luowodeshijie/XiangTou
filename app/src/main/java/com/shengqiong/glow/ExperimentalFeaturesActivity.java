package com.shengqiong.glow;

import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.TextView;

import com.shengqiong.glow.glass.GlassBinder;
import com.shengqiong.glow.glass.GlassButton;
import com.shengqiong.glow.glass.GlassSwitch;
import com.shengqiong.glow.glass.GlassToast;

public final class ExperimentalFeaturesActivity extends ThemedActivity {

    private SharedPreferences prefs;
    private GlassSwitch systemSwitch;
    private GlassButton rootButton;
    private TextView rootState;
    private TextView systemHint;

    private boolean rootGranted;
    private boolean syncing;
    private boolean checkingRoot;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences("shengqiong", MODE_PRIVATE);
        rootGranted = prefs.getBoolean("root_ever_granted", false);

        Window w = getWindow();
        w.setStatusBarColor(Color.TRANSPARENT);
        w.setNavigationBarColor(Color.TRANSPARENT);
        int uiFlags = View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN;
        if (!ThemeMode.isDark(this)) {
            uiFlags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
                    | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        }
        w.getDecorView().setSystemUiVisibility(uiFlags);
        setContentView(R.layout.activity_experimental);
        ViewGroup glassBackdrop = findViewById(R.id.glass_backdrop);
        glassBackdrop.post(() -> GlassBinder.bindAll(
                findViewById(android.R.id.content), glassBackdrop));

        rootState = findViewById(R.id.experimental_root_state);
        systemHint = findViewById(R.id.experimental_system_hint);
        rootButton = findViewById(R.id.experimental_root_request);
        systemSwitch = findViewById(R.id.experimental_system_switch);

        GlassButton back = findViewById(R.id.experimental_back);

        back.setImageResource(R.drawable.ic_back);
        back.setIconTint(getColor(R.color.text));
        back.setContentGravity(Gravity.CENTER);
        back.setAlpha(1f);
        back.setOnClickListener(v -> finish());
        rootButton.setOnClickListener(v -> requestRoot());
        systemSwitch.setOnCheckedChangeListener((button, checked) -> {
            if (syncing) {
                return;
            }
            if (!rootGranted) {
                syncing = true;
                systemSwitch.setChecked(false);
                syncing = false;
                GlassToast.show(this, "系统媒体输出需要 Root 权限", true);
                return;
            }
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
                syncing = true;
                systemSwitch.setChecked(false);
                syncing = false;
                GlassToast.show(this, "系统媒体输出需要 Android 11 及以上", true);
                return;
            }
            prefs.edit().putBoolean(CastingService.PREF_SYSTEM_MEDIA_OUTPUT, checked).apply();
            boolean active = CastCoordinator.get().isActive();
            if (active) {
                startService(new Intent(this, CastingService.class)
                        .setAction(CastingService.ACTION_SET_SYSTEM_ROUTE)
                        .putExtra(CastingService.EXTRA_SYSTEM_ROUTE, checked));
            }
            GlassToast.show(this, checked
                    ? (active ? "系统媒体输出已开启" : "已开启；开始投送后生效")
                    : "系统媒体输出已关闭", false);
            updateUi();
        });

        updateUi();
    }

    private void requestRoot() {
        if (checkingRoot) {
            return;
        }
        checkingRoot = true;
        updateUi();
        GlassToast.show(this, "正在请求 Root 权限，请在 root 管理器中允许", false);
        new Thread(() -> {
            RootAccess.Result result = RootAccess.probe();
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                checkingRoot = false;
                rootGranted = result.granted;
                prefs.edit().putBoolean("root_ever_granted", rootGranted).apply();
                updateUi();
                GlassToast.show(ExperimentalFeaturesActivity.this,
                        rootGranted ? "Root 权限已获取" : "Root 授权失败：" + result.message,
                        !rootGranted);
            });
        }, "experimental-root").start();
    }

    private void updateUi() {
        if (rootState == null || systemSwitch == null) {
            return;
        }
        boolean supported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R;
        boolean enabled = prefs.getBoolean(CastingService.PREF_SYSTEM_MEDIA_OUTPUT, false);
        boolean usable = rootGranted && supported && !checkingRoot;

        rootState.setText(checkingRoot ? "检测中…" : (rootGranted ? "已获取" : "未获取"));
        rootState.setTextColor(getColor(rootGranted ? R.color.ok : R.color.warn));
        rootButton.setText(rootGranted ? "重新检测" : "获取权限");
        rootButton.setEnabled(!checkingRoot);
        rootButton.setAlpha(checkingRoot ? 0.55f : 1f);

        syncing = true;
        systemSwitch.setChecked(rootGranted && enabled);
        syncing = false;
        systemSwitch.setEnabled(usable);
        systemSwitch.setAlpha(usable ? 1f : 0.55f);

        if (checkingRoot) {
            systemHint.setText("正在检测 Root…");
        } else if (!rootGranted) {
            systemHint.setText("需要 Root 权限");
        } else if (!supported) {
            systemHint.setText("需要 Android 11 及以上");
        } else if (!enabled) {
            systemHint.setText("开启后生效");
        } else if (CastCoordinator.get().isActive()) {
            systemHint.setText("已开启");
        } else {
            systemHint.setText("已开启，投送后生效");
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        rootGranted = prefs.getBoolean("root_ever_granted", false);
        updateUi();
    }
}
