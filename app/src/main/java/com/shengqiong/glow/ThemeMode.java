package com.shengqiong.glow;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;

public final class ThemeMode {
    public static final int SYSTEM = 0;
    public static final int LIGHT = 1;
    public static final int DARK = 2;

    private static final String PREFS = "shengqiong";
    private static final String KEY = "theme_mode";

    private ThemeMode() {
    }

    public static int get(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        int value = prefs.getInt(KEY, SYSTEM);
        return value == LIGHT || value == DARK ? value : SYSTEM;
    }

    public static void set(Context context, int mode) {
        int value = mode == LIGHT || mode == DARK ? mode : SYSTEM;
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putInt(KEY, value).apply();
    }

    public static boolean isDark(Context context) {
        int mode = get(context);
        if (mode == DARK) {
            return true;
        }
        if (mode == LIGHT) {
            return false;
        }
        return (context.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
    }

    public static String label(Context context) {
        switch (get(context)) {
            case LIGHT:
                return "浅色";
            case DARK:
                return "深色";
            default:
                return "跟随系统";
        }
    }

    public static Context wrap(Context base) {
        int mode = get(base);
        if (mode == SYSTEM) {
            return base;
        }
        Configuration configuration = new Configuration(base.getResources().getConfiguration());
        int night = mode == DARK
                ? Configuration.UI_MODE_NIGHT_YES : Configuration.UI_MODE_NIGHT_NO;
        configuration.uiMode = (configuration.uiMode & ~Configuration.UI_MODE_NIGHT_MASK) | night;
        return base.createConfigurationContext(configuration);
    }

    public static void applyTheme(Activity activity) {
        activity.setTheme(isDark(activity) ? R.style.AppThemeDark : R.style.AppTheme);
    }
}
