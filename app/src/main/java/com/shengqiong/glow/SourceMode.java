package com.shengqiong.glow;

import android.content.Context;
import android.content.SharedPreferences;

public final class SourceMode {

    public static final int INTERNAL = 0;
    public static final int MIC = 1;
    public static final int SHIZUKU = 2;
    public static final int ROOT = 3;
    public static final int DIRECT = 4;

    static final String PREF_LAST_SOURCE_MODE = "last_source_mode";
    static final String PREF_SOURCE_MODE_SCHEMA = "source_mode_schema";
    static final int SOURCE_MODE_SCHEMA = 2;

    private SourceMode() {
    }

    static int clamp(int value) {
        return Math.max(INTERNAL, Math.min(DIRECT, value));
    }

    static boolean needsRecordPermission(int mode) {
        return mode == INTERNAL || mode == MIC;
    }

    static String label(int mode) {
        switch (mode) {
            case INTERNAL:
                return "内部音频";
            case MIC:
                return "麦克风";
            case SHIZUKU:
                return "Shizuku";
            case ROOT:
                return "Root";
            case DIRECT:
                return "第三方直通";
            default:
                return "未知";
        }
    }

    static int load(Context context) {
        if (context == null) {
            return INTERNAL;
        }
        SharedPreferences prefs = context.getSharedPreferences("shengqiong",
                Context.MODE_PRIVATE);
        int saved = clamp(prefs.getInt(PREF_LAST_SOURCE_MODE, INTERNAL));
        int schema = prefs.getInt(PREF_SOURCE_MODE_SCHEMA, 1);
        if (schema < SOURCE_MODE_SCHEMA) {
            if (saved == 2) {
                saved = ROOT;
            }
            prefs.edit()
                    .putInt(PREF_LAST_SOURCE_MODE, saved)
                    .putInt(PREF_SOURCE_MODE_SCHEMA, SOURCE_MODE_SCHEMA)
                    .apply();
        }
        return clamp(saved);
    }

    public static void save(Context context, int mode) {
        if (context == null) {
            return;
        }
        context.getSharedPreferences("shengqiong", Context.MODE_PRIVATE)
                .edit()
                .putInt(PREF_LAST_SOURCE_MODE, clamp(mode))
                .putInt(PREF_SOURCE_MODE_SCHEMA, SOURCE_MODE_SCHEMA)
                .apply();
    }
}
