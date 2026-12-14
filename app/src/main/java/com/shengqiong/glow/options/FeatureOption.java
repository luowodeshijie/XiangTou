package com.shengqiong.glow.options;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

public final class FeatureOption {

    public static final String TYPE_BOOL = "bool";
    public static final String TYPE_INT = "int";
    public static final String TYPE_ENUM = "enum";
    public static final String TYPE_STRING = "string";

    public static final String CATEGORY_SOURCE = "source";
    public static final String CATEGORY_AUDIO = "audio";
    public static final String CATEGORY_CAST = "cast";
    public static final String CATEGORY_NOTIFICATION = "notification";
    public static final String CATEGORY_SYSTEM = "system";
    public static final String CATEGORY_APP = "app";
    public static final String CATEGORY_BACKGROUND = "background";

    private static final String PREFS = "shengqiong";

    private final String id;
    private final String prefKey;
    private final String type;
    private final String category;
    private final Object defaultValue;
    private final String[] values;
    private final int min;
    private final int max;
    private final String title;
    private final String titleEn;
    private final String description;
    private final String descriptionEn;
    private final boolean writable;
    private final boolean restartRequired;

    private FeatureOption(String id, String prefKey, String type, String category,
                          Object defaultValue, String[] values, int min, int max,
                          String title, String titleEn, String description,
                          String descriptionEn, boolean writable,
                          boolean restartRequired) {
        this.id = id;
        this.prefKey = prefKey;
        this.type = type;
        this.category = category;
        this.defaultValue = defaultValue;
        this.values = values;
        this.min = min;
        this.max = max;
        this.title = title;
        this.titleEn = titleEn;
        this.description = description;
        this.descriptionEn = descriptionEn;
        this.writable = writable;
        this.restartRequired = restartRequired;
    }

    static FeatureOption bool(String id, String prefKey, String category,
                              boolean defaultValue, String title, String titleEn,
                              String description, String descriptionEn,
                              boolean writable, boolean restartRequired) {
        return new FeatureOption(id, prefKey, TYPE_BOOL, category, defaultValue,
                null, 0, 0, title, titleEn, description, descriptionEn,
                writable, restartRequired);
    }

    static FeatureOption integer(String id, String prefKey, String category,
                                 int defaultValue, int min, int max,
                                 String title, String titleEn,
                                 String description, String descriptionEn,
                                 boolean writable, boolean restartRequired) {
        return new FeatureOption(id, prefKey, TYPE_INT, category, defaultValue,
                null, min, max, title, titleEn, description, descriptionEn,
                writable, restartRequired);
    }

    static FeatureOption enumInt(String id, String prefKey, String category,
                                 int defaultIndex, String[] values,
                                 String title, String titleEn,
                                 String description, String descriptionEn,
                                 boolean writable, boolean restartRequired) {
        return new FeatureOption(id, prefKey, TYPE_ENUM, category, defaultIndex,
                values, 0, values.length - 1, title, titleEn, description,
                descriptionEn, writable, restartRequired);
    }

    static FeatureOption stringEnum(String id, String prefKey, String category,
                                    String defaultValue, String[] values,
                                    String title, String titleEn,
                                    String description, String descriptionEn,
                                    boolean writable, boolean restartRequired) {
        return new FeatureOption(id, prefKey, TYPE_STRING, category, defaultValue,
                values, 0, 0, title, titleEn, description, descriptionEn,
                writable, restartRequired);
    }

    public String id() {
        return id;
    }

    public String prefKey() {
        return prefKey;
    }

    public String type() {
        return type;
    }

    public String category() {
        return category;
    }

    public boolean writable() {
        return writable;
    }

    public boolean restartRequired() {
        return restartRequired;
    }

    public Object defaultValue() {
        return defaultValue;
    }

    Object read(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS,
                Context.MODE_PRIVATE);
        if ("audio.latency_mode".equals(id)) {
            if (prefs.getBoolean("ultra_mode", false)) {
                return "ultra";
            }
            if (prefs.getBoolean("performance_mode", false)) {
                return "performance";
            }
            if (prefs.getBoolean("weak_network_mode", false)) {
                return "weak";
            }
            return "native";
        }
        if (TYPE_BOOL.equals(type)) {
            return prefs.getBoolean(prefKey, Boolean.TRUE.equals(defaultValue));
        }
        if (TYPE_INT.equals(type)) {
            return Math.max(min, Math.min(max,
                    prefs.getInt(prefKey, ((Integer) defaultValue).intValue())));
        }
        if (TYPE_ENUM.equals(type)) {
            int index = prefs.getInt(prefKey, ((Integer) defaultValue).intValue());
            if (values == null || values.length == 0) {
                return "";
            }
            return values[Math.max(0, Math.min(values.length - 1, index))];
        }
        return prefs.getString(prefKey, String.valueOf(defaultValue));
    }

    boolean write(Context context, Object value) {
        if (!writable) {
            return false;
        }
        SharedPreferences.Editor editor = context.getSharedPreferences(PREFS,
                Context.MODE_PRIVATE).edit();
        if ("audio.latency_mode".equals(id)) {
            String token = enumToken(value);
            if (token == null) {
                return false;
            }
            editor.putBoolean("native_mode", "native".equals(token));
            editor.putBoolean("weak_network_mode", "weak".equals(token));
            editor.putBoolean("performance_mode", "performance".equals(token));
            editor.putBoolean("ultra_mode", "ultra".equals(token));
            return editor.commit();
        }
        if (TYPE_BOOL.equals(type)) {
            boolean parsed;
            if (value instanceof Boolean) {
                parsed = (Boolean) value;
            } else {
                String text = String.valueOf(value);
                if (!"true".equalsIgnoreCase(text) && !"false".equalsIgnoreCase(text)) {
                    return false;
                }
                parsed = Boolean.parseBoolean(text);
            }
            return editor.putBoolean(prefKey, parsed).commit();
        }
        if (TYPE_INT.equals(type)) {
            int parsed;
            try {
                parsed = value instanceof Number
                        ? ((Number) value).intValue()
                        : Integer.parseInt(String.valueOf(value));
            } catch (Exception e) {
                return false;
            }
            parsed = Math.max(min, Math.min(max, parsed));
            return editor.putInt(prefKey, parsed).commit();
        }
        if (TYPE_ENUM.equals(type)) {
            String token = enumToken(value);
            if (token == null) {
                return false;
            }
            return editor.putInt(prefKey, tokenIndex(token)).commit();
        }
        if (TYPE_STRING.equals(type)) {
            String text = String.valueOf(value);
            if (values != null && values.length > 0 && tokenIndex(text) < 0) {
                return false;
            }
            return editor.putString(prefKey, text).commit();
        }
        return false;
    }

    private String enumToken(Object value) {
        if (values == null || values.length == 0) {
            return null;
        }
        if (value instanceof Number) {
            int index = ((Number) value).intValue();
            if (index < 0 || index >= values.length) {
                return null;
            }
            return values[index];
        }
        String text = String.valueOf(value);
        return tokenIndex(text) >= 0 ? values[tokenIndex(text)] : null;
    }

    private int tokenIndex(String token) {
        if (values == null || token == null) {
            return -1;
        }
        if ("average".equals(token)) {
            token = "native";
        }
        for (int i = 0; i < values.length; i++) {
            if (values[i].equals(token)) {
                return i;
            }
        }
        return -1;
    }

    public Object publicValue(Context context) {
        Object value = read(context);
        if (TYPE_ENUM.equals(type) && value instanceof Integer
                && values != null && values.length > 0) {
            int index = Math.max(0, Math.min(values.length - 1,
                    ((Integer) value).intValue()));
            return values[index];
        }
        return value;
    }

    public JSONObject toJson(Context context, boolean includeValue) {
        JSONObject object = new JSONObject();
        try {
            object.put("id", id);
            object.put("key", prefKey);
            object.put("type", type);
            object.put("category", category);
            if (TYPE_ENUM.equals(type) && defaultValue instanceof Integer
                    && values != null && values.length > 0) {
                int index = Math.max(0, Math.min(values.length - 1,
                        ((Integer) defaultValue).intValue()));
                object.put("default", values[index]);
            } else {
                object.put("default", defaultValue);
            }
            object.put("title", title);
            object.put("titleEn", titleEn);
            object.put("description", description);
            object.put("descriptionEn", descriptionEn);
            object.put("writable", writable);
            object.put("restartRequired", restartRequired);
            if (values != null) {
                JSONArray array = new JSONArray();
                for (String value : values) {
                    array.put(value);
                }
                object.put("values", array);
            }
            if (TYPE_INT.equals(type)) {
                object.put("min", min);
                object.put("max", max);
            }
            if (includeValue) {
                object.put("value", publicValue(context));
            }
        } catch (Exception ignored) {
        }
        return object;
    }
}
