package com.shengqiong.glow;

import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.text.method.LinkMovementMethod;
import android.text.util.Linkify;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.TextView;

import com.shengqiong.glow.glass.GlassBinder;
import com.shengqiong.glow.glass.GlassButton;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

public final class LegalTextActivity extends ThemedActivity {

    private static final String EXTRA_TITLE = "title";
    private static final String EXTRA_ASSET = "asset";

    public static Intent intent(Context context, String title, String asset) {
        return new Intent(context, LegalTextActivity.class)
                .putExtra(EXTRA_TITLE, title)
                .putExtra(EXTRA_ASSET, asset);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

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

        setContentView(R.layout.activity_notices);
        ViewGroup glassBackdrop = findViewById(R.id.glass_backdrop);
        glassBackdrop.post(() -> GlassBinder.bindAll(
                findViewById(android.R.id.content), glassBackdrop));

        String title = getIntent().getStringExtra(EXTRA_TITLE);
        String asset = getIntent().getStringExtra(EXTRA_ASSET);
        TextView titleView = findViewById(R.id.notices_title);
        TextView text = findViewById(R.id.notices_text);
        if (title != null && !title.isEmpty()) {
            titleView.setText(title);
        }
        text.setAutoLinkMask(Linkify.WEB_URLS | Linkify.EMAIL_ADDRESSES);
        text.setText(readText(asset));
        text.setMovementMethod(LinkMovementMethod.getInstance());

        GlassButton back = findViewById(R.id.notices_back);
        back.setImageResource(R.drawable.ic_back);
        back.setIconTint(getColor(R.color.text));
        back.setContentGravity(Gravity.CENTER);
        back.setOnClickListener(v -> finish());
    }

    private String readText(String asset) {
        if (asset == null || asset.isEmpty()) {
            return "";
        }
        StringBuilder out = new StringBuilder();
        String name = asset.contains(".")
                ? asset.substring(0, asset.lastIndexOf('.')) : asset;
        int resId = getResources().getIdentifier(name, "raw", getPackageName());
        if (I18n.isEnglish(this)) {
            int englishId = getResources().getIdentifier(name + "_en", "raw", getPackageName());
            if (englishId != 0) {
                resId = englishId;
            }
        }
        try (InputStream in = getResources().openRawResource(resId);
             BufferedReader reader = new BufferedReader(
                     new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                out.append(line).append('\n');
            }
        } catch (IOException | RuntimeException e) {
            return "文本读取失败。";
        }
        String text = out.toString();
        return text.replace("{{VERSION}}", ComplianceConfig.PRIVACY_VERSION);
    }
}
