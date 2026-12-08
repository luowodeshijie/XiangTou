package com.shengqiong.glow;

import android.content.SharedPreferences;

final class ChannelLayout {

    static final int MULTI = 0;
    static final int STEREO = 1;
    static final int PANORAMA = 2;
    static final int CUSTOM = 3;

    static final int ROUTE_STEREO = 0;
    static final int ROUTE_LEFT = 1;
    static final int ROUTE_RIGHT = 2;

    static final String PREF_KEY = "channel_layout";
    static final String PREF_CUSTOM_MAP = "channel_custom_map";
    static final String PREF_STEREO_DELAY_MS = "channel_delay_ms";

    static int fromPref(String value) {
        if ("stereo".equals(value)) {
            return STEREO;
        }
        if ("panorama".equals(value)) {
            return PANORAMA;
        }
        if ("custom".equals(value)) {
            return CUSTOM;
        }
        return MULTI;
    }

    static String toPref(int layout) {
        if (layout == STEREO) {
            return "stereo";
        }
        if (layout == PANORAMA) {
            return "panorama";
        }
        if (layout == CUSTOM) {
            return "custom";
        }
        return "multi";
    }

    static boolean supports(int layout, int deviceCount) {
        if (layout == STEREO) {
            return deviceCount == 2;
        }
        if (layout == PANORAMA) {
            return deviceCount == 4;
        }
        return deviceCount > 0 && deviceCount <= 4;
    }

    static String name(int layout) {
        if (layout == STEREO) {
            return "立体声";
        }
        if (layout == PANORAMA) {
            return "全景声";
        }
        if (layout == CUSTOM) {
            return "自定义声道";
        }
        return "独立投送";
    }

    static int customModeFor(SharedPreferences prefs, String host) {
        if (prefs == null || host == null) {
            return ROUTE_STEREO;
        }
        String map = prefs.getString(PREF_CUSTOM_MAP, "");
        if (map == null || map.isEmpty()) {
            return ROUTE_STEREO;
        }
        String prefix = host + "|";
        for (String item : map.split(";")) {
            if (!item.startsWith(prefix)) {
                continue;
            }
            String value = item.substring(prefix.length());
            if ("left".equals(value)) {
                return ROUTE_LEFT;
            }
            if ("right".equals(value)) {
                return ROUTE_RIGHT;
            }
            return ROUTE_STEREO;
        }
        return ROUTE_STEREO;
    }

    static void setCustomMode(SharedPreferences prefs, String host, int mode) {
        if (prefs == null || host == null || host.isEmpty()) {
            return;
        }
        String value = mode == ROUTE_LEFT ? "left" : mode == ROUTE_RIGHT ? "right" : "stereo";
        String map = prefs.getString(PREF_CUSTOM_MAP, "");
        StringBuilder next = new StringBuilder();
        if (map != null && !map.isEmpty()) {
            for (String item : map.split(";")) {
                if (item.isEmpty() || item.startsWith(host + "|")) {
                    continue;
                }
                if (next.length() > 0) {
                    next.append(';');
                }
                next.append(item);
            }
        }
        if (next.length() > 0) {
            next.append(';');
        }
        next.append(host).append('|').append(value);
        prefs.edit().putString(PREF_CUSTOM_MAP, next.toString()).apply();
    }

    static String routeName(int mode) {
        if (mode == ROUTE_LEFT) {
            return "左";
        }
        if (mode == ROUTE_RIGHT) {
            return "右";
        }
        return "立体声";
    }

    private ChannelLayout() {
    }
}
