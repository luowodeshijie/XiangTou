package com.shengqiong.glow;

import android.app.Activity;
import android.content.Context;
import android.os.Bundle;

public class ThemedActivity extends Activity {
    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(ThemeMode.wrap(newBase));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        ThemeMode.applyTheme(this);
        super.onCreate(savedInstanceState);
    }
}
