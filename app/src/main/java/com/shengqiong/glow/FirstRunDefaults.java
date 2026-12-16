package com.shengqiong.glow;

import android.content.SharedPreferences;

final class FirstRunDefaults {

    private static final String MARKER = "first_run_defaults_v1";

    private static final String[] OPTIONS = {
            "glow_enabled",
            CastingService.PREF_NOTIFICATION_VOLUME,
            CastingService.PREF_NOTIFICATION_VOLUME_ALL,
            CastingService.PREF_LOCKSCREEN_VOLUME,
            CastingService.PREF_VOLUME_KEY_CONTROL,
            CastingService.PREF_ALAC_COMPRESSION,
            CastCoordinator.PREF_VOLUME_MEMORY,
            CastCoordinator.PREF_AUTO_SYNC_COMPENSATION,
            CastCoordinator.PREF_REDUNDANT_PACKETS,
            SettingsPage.PREF_HIDE_BACKGROUND,
            SettingsPage.PREF_KEEP_ALIVE,
    };

    private FirstRunDefaults() {
    }

    static void apply(SharedPreferences prefs) {
        if (prefs.getBoolean(MARKER, false)) {
            return;
        }
        boolean freshInstall = prefs.getAll().isEmpty();
        SharedPreferences.Editor editor = prefs.edit();
        if (freshInstall) {
            for (String key : OPTIONS) {
                editor.putBoolean(key, false);
            }
        }
        editor.putBoolean(MARKER, true);
        editor.apply();
    }
}
