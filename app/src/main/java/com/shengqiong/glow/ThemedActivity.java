package com.shengqiong.glow;

import android.app.Activity;
import android.content.Context;
import android.os.Bundle;
import android.view.View;

public class ThemedActivity extends Activity {
    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(AppLanguage.wrap(ThemeMode.wrap(newBase)));
    }

    @Override
    public void setContentView(int layoutResID) {
        super.setContentView(layoutResID);
        I18n.attach(getWindow().getDecorView());
    }

    @Override
    public void setContentView(View view) {
        super.setContentView(view);
        I18n.attach(getWindow().getDecorView());
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        ThemeMode.applyTheme(this);
        super.onCreate(savedInstanceState);
    }
}
