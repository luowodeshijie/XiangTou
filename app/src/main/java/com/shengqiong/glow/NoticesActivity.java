package com.shengqiong.glow;

import android.graphics.Color;
import android.os.Bundle;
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

public final class NoticesActivity extends ThemedActivity {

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

        GlassButton back = findViewById(R.id.notices_back);
        back.setImageResource(R.drawable.ic_back);
        back.setIconTint(getColor(R.color.text));
        back.setContentGravity(Gravity.CENTER);
        back.setOnClickListener(v -> finish());

        TextView text = findViewById(R.id.notices_text);
        text.setText(readText(R.raw.third_party_licenses));
    }

    private String readText(int resId) {
        StringBuilder out = new StringBuilder();
        try (InputStream in = getResources().openRawResource(resId);
             BufferedReader reader = new BufferedReader(
                     new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                out.append(line).append('\n');
            }
        } catch (IOException e) {
            return "声明文本读取失败。";
        }
        return out.toString();
    }
}
