package com.shengqiong.glow;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;

import java.util.Locale;

public final class AppLanguage {
    public static final int SYSTEM = 0;
    public static final int CHINESE = 1;
    public static final int ENGLISH = 2;

    private static final String PREFS = "shengqiong";
    private static final String KEY = "app_language";
    public static final String PREF_LANGUAGE_SETUP = "language_setup_v1";

    private AppLanguage() {
    }

    public static int get(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        if (!prefs.getBoolean(PREF_LANGUAGE_SETUP, false)) {
            return CHINESE;
        }
        int value = prefs.getInt(KEY, CHINESE);
        return value == CHINESE || value == ENGLISH || value == SYSTEM ? value : CHINESE;
    }

    public static void set(Context context, int language) {
        int value = language == CHINESE || language == ENGLISH ? language : SYSTEM;
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putInt(KEY, value)
                .putBoolean(PREF_LANGUAGE_SETUP, true).apply();
    }

    public static String label(Context context) {
        switch (get(context)) {
            case CHINESE:
                return "简体中文";
            case ENGLISH:
                return "English";
            default:
                return "跟随系统";
        }
    }

    public static Context wrap(Context base) {
        int language = get(base);
        if (language == SYSTEM) {
            return base;
        }
        Locale locale = language == ENGLISH ? Locale.ENGLISH : Locale.SIMPLIFIED_CHINESE;
        Configuration configuration = new Configuration(base.getResources().getConfiguration());
        configuration.setLocale(locale);
        configuration.setLayoutDirection(locale);
        return base.createConfigurationContext(configuration);
    }
}
