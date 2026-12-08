package com.shengqiong.glow;

import com.shengqiong.glow.glass.GlassToast;
import com.shengqiong.glow.glass.GlassBinder;

import android.app.Activity;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.ImageView;
import android.widget.TextView;

public final class AudioSettingsActivity extends ThemedActivity {

    public static final String EXTRA_LEFT_NAME = "left_name";
    public static final String EXTRA_RIGHT_NAME = "right_name";
    public static final String EXTRA_LEFT_HOST = "left_host";
    public static final String EXTRA_RIGHT_HOST = "right_host";
    public static final String EXTRA_LEFT_MINI = "left_mini";
    public static final String EXTRA_RIGHT_MINI = "right_mini";

    private SharedPreferences prefs;
    private TextView leftName;
    private TextView rightName;
    private TextView leftModel;
    private TextView rightModel;
    private ImageView leftIcon;
    private ImageView rightIcon;
    private TextView status;
    private View leftColumn;
    private View rightColumn;
    private ImageView swap;

    private String leftHost;
    private String rightHost;
    private boolean leftMini;
    private boolean rightMini;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences("shengqiong", MODE_PRIVATE);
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
        setContentView(R.layout.activity_audio_settings);
        ViewGroup glassBackdrop = findViewById(R.id.glass_backdrop);
        glassBackdrop.post(() -> GlassBinder.bindAll(findViewById(android.R.id.content), glassBackdrop));

        leftName = findViewById(R.id.audio_left_name);
        rightName = findViewById(R.id.audio_right_name);
        leftModel = findViewById(R.id.audio_left_model);
        rightModel = findViewById(R.id.audio_right_model);
        leftIcon = findViewById(R.id.audio_left_icon);
        rightIcon = findViewById(R.id.audio_right_icon);
        status = findViewById(R.id.audio_status);
        leftColumn = findViewById(R.id.audio_left_column);
        rightColumn = findViewById(R.id.audio_right_column);
        swap = findViewById(R.id.audio_swap);

        leftHost = getIntent().getStringExtra(EXTRA_LEFT_HOST);
        rightHost = getIntent().getStringExtra(EXTRA_RIGHT_HOST);
        String left = getIntent().getStringExtra(EXTRA_LEFT_NAME);
        String right = getIntent().getStringExtra(EXTRA_RIGHT_NAME);
        leftMini = getIntent().getBooleanExtra(EXTRA_LEFT_MINI, false);
        rightMini = getIntent().getBooleanExtra(EXTRA_RIGHT_MINI, false);

        if (left == null || left.trim().isEmpty()) {
            left = "HomePod";
        }
        if (right == null || right.trim().isEmpty()) {
            right = "HomePod";
        }
        leftName.setText(left);
        rightName.setText(right);
        applyModel(leftIcon, leftModel, leftMini);
        applyModel(rightIcon, rightModel, rightMini);

        findViewById(R.id.audio_back).setOnClickListener(v -> finish());
        leftColumn.setOnClickListener(v -> identify("左声道", leftName.getText().toString()));
        rightColumn.setOnClickListener(v -> identify("右声道", rightName.getText().toString()));
        swap.setOnClickListener(v -> swapChannels());

        boolean valid = leftHost != null && rightHost != null
                && !leftHost.isEmpty() && !rightHost.isEmpty();
        swap.setEnabled(valid);
        swap.setAlpha(valid ? 1f : 0.4f);
        if (!valid) {
            status.setText("请先在首页选两台 HomePod，再回来设置左右声道。");
        } else {
            status.setText("当前：左 = " + leftName.getText()
                    + "　右 = " + rightName.getText());
        }
    }

    private void applyModel(ImageView icon, TextView label, boolean mini) {
        icon.setImageResource(mini
                ? R.drawable.homepod_mini_glyph : R.drawable.homepod_glyph);
        icon.setImageTintList(ColorStateList.valueOf(
                icon.getContext().getResources().getColor(
                        R.color.text, icon.getContext().getTheme())));
        label.setText(mini ? "HomePod mini" : "HomePod");
    }

    private void identify(String channel, String name) {
        GlassToast.show(this, channel + "：" + name, false);

        View target = "左声道".equals(channel) ? leftColumn : rightColumn;
        target.animate().scaleX(1.06f).scaleY(1.06f).setDuration(110)
                .withEndAction(() -> target.animate().scaleX(1f).scaleY(1f)
                        .setDuration(130).start())
                .start();
    }

    private void swapChannels() {
        if (leftHost == null || rightHost == null
                || leftHost.isEmpty() || rightHost.isEmpty()) {
            GlassToast.show(this, "先在首页选两台 HomePod", false);
            return;
        }
        String oldLeft = leftHost;
        leftHost = rightHost;
        rightHost = oldLeft;

        String oldLeftName = leftName.getText().toString();
        leftName.setText(rightName.getText());
        rightName.setText(oldLeftName);

        boolean oldLeftMini = leftMini;
        leftMini = rightMini;
        rightMini = oldLeftMini;
        applyModel(leftIcon, leftModel, leftMini);
        applyModel(rightIcon, rightModel, rightMini);

        prefs.edit()
                .putString("stereo_left_host", leftHost)
                .putString("stereo_right_host", rightHost)
                .apply();

        swap.animate().rotationBy(180f).setDuration(220).start();
        status.setText("当前：左 = " + leftName.getText()
                + "　右 = " + rightName.getText());
        String note = CastCoordinator.get().isActive()
                ? "已交换。正在投送的会话请停止后重新开始，才会按新声道生效。"
                : "已交换。回到主界面音频页打开「左右声道分离」再开始投送即可。";
        GlassToast.show(this, note, true);
    }
}
