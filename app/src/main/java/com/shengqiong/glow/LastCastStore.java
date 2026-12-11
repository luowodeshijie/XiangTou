package com.shengqiong.glow;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

public final class LastCastStore {

    private static final String PREFS = "shengqiong";
    private static final String KEY = "last_cast_devices_json";

    private LastCastStore() {
    }

    public static void save(Context context, List<DeviceScanner.Device> devices) {
        if (context == null) {
            return;
        }
        JSONArray array = new JSONArray();
        if (devices != null) {
            for (DeviceScanner.Device d : devices) {
                if (d == null || d.host == null || d.host.isEmpty()) {
                    continue;
                }
                try {
                    JSONObject o = new JSONObject();
                    o.put("name", d.name == null ? "" : d.name);
                    o.put("host", d.host);
                    o.put("port", d.port);
                    o.put("model", d.model == null ? "" : d.model);
                    o.put("codecs", d.codecs == null ? "" : d.codecs);
                    o.put("encryption", d.encryption == null ? "" : d.encryption);
                    o.put("txt", d.txtSummary == null ? "" : d.txtSummary);
                    o.put("group", d.groupMember);
                    o.put("pw", d.requiresPassword);
                    array.put(o);
                } catch (Exception ignored) {
                }
            }
        }
        prefs(context).edit().putString(KEY, array.toString()).apply();
    }

    public static List<DeviceScanner.Device> load(Context context) {
        List<DeviceScanner.Device> result = new ArrayList<>();
        if (context == null) {
            return result;
        }
        String raw = prefs(context).getString(KEY, "");
        if (raw == null || raw.isEmpty()) {
            return result;
        }
        try {
            JSONArray array = new JSONArray(raw);
            for (int i = 0; i < array.length(); i++) {
                JSONObject o = array.optJSONObject(i);
                if (o == null) {
                    continue;
                }
                String host = o.optString("host", "");
                if (host.isEmpty()) {
                    continue;
                }
                result.add(new DeviceScanner.Device(
                        o.optString("name", "HomePod"),
                        host,
                        o.optInt("port", 5000),
                        o.optString("model", ""),
                        o.optString("codecs", ""),
                        o.optString("encryption", ""),
                        o.optString("txt", ""),
                        o.optBoolean("group", false),
                        o.optBoolean("pw", false)));
            }
        } catch (Exception ignored) {
        }
        return result;
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext()
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
