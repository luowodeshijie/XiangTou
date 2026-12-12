package com.shengqiong.glow;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.os.Handler;
import android.os.Looper;
import android.text.Html;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class UpdateChecker {
    public static final String PREF = "shengqiong";
    public static final String KEY_LAST_CHECK = "update_last_check_ms";
    public static final String KEY_LAST_ERROR = "update_last_error";
    public static final String KEY_LATEST_VERSION = "update_latest_version";
    public static final String KEY_LATEST_URL = "update_latest_url";
    public static final String KEY_LATEST_APK_URL = "update_latest_apk_url";
    public static final String KEY_LATEST_NOTES = "update_latest_notes";

    private static final String REPO = "luowodeshijie/XiangTou";
    private static final String ATOM_URL = "https://github.com/" + REPO + "/releases.atom";
    private static final String API_URL = "https://api.github.com/repos/" + REPO + "/releases/latest";
    private static final long AUTO_INTERVAL_MS = 12L * 60L * 60L * 1000L;
    private static final int MAX_BODY_BYTES = 512 * 1024;

    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor();
    private static final AtomicBoolean CHECKING = new AtomicBoolean(false);
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final Pattern ENTRY = Pattern.compile("<entry>(.*?)</entry>", Pattern.DOTALL);
    private static final Pattern LINK = Pattern.compile(
            "<link[^>]*rel=\"alternate\"[^>]*href=\"([^\"]+)\"");
    private static final Pattern TITLE = Pattern.compile("<title>(.*?)</title>", Pattern.DOTALL);
    private static final Pattern VERSION = Pattern.compile(
            "(?<![\\d.])(\\d{1,3}(?:\\.\\d{1,3}){1,2})(?![\\d.])");

    public interface Callback {
        void onResult(Result result);
    }

    public static final class Result {
        public final boolean success;
        public final boolean available;
        public final boolean newerThanRemote;
        public final String installedVersion;
        public final String latestVersion;
        public final String releaseUrl;
        public final String apkUrl;
        public final String notes;
        public final String error;

        Result(boolean success, boolean available, boolean newerThanRemote,
               String installedVersion, String latestVersion, String releaseUrl,
               String apkUrl, String notes, String error) {
            this.success = success;
            this.available = available;
            this.newerThanRemote = newerThanRemote;
            this.installedVersion = installedVersion == null ? "" : installedVersion;
            this.latestVersion = latestVersion == null ? "" : latestVersion;
            this.releaseUrl = releaseUrl == null ? "" : releaseUrl;
            this.apkUrl = apkUrl == null ? "" : apkUrl;
            this.notes = notes == null ? "" : notes;
            this.error = error == null ? "" : error;
        }
    }

    private UpdateChecker() {
    }

    public static void check(Context context, boolean force, Callback callback) {
        Context app = context.getApplicationContext();
        Installed installed = installed(app);
        SharedPreferences prefs = prefs(app);
        long now = System.currentTimeMillis();
        long last = prefs.getLong(KEY_LAST_CHECK, 0L);

        if (!force && now - last >= 0L && now - last < AUTO_INTERVAL_MS) {
            Result cached = cached(app, installed);
            if (cached != null) {
                post(callback, cached);
                return;
            }
        }

        if (!CHECKING.compareAndSet(false, true)) {
            post(callback, error(installed, "正在检查更新，请稍候再试"));
            return;
        }

        EXECUTOR.execute(() -> {
            Result result;
            try {
                result = fetch(app, installed);
            } catch (Throwable t) {
                String message = friendlyError(t);
                prefs.edit().putString(KEY_LAST_ERROR, message).apply();
                result = error(installed, message);
            }
            if (result.success) {
                prefs.edit()
                        .putLong(KEY_LAST_CHECK, System.currentTimeMillis())
                        .putString(KEY_LATEST_VERSION, result.latestVersion)
                        .putString(KEY_LATEST_URL, result.releaseUrl)
                        .putString(KEY_LATEST_APK_URL, result.apkUrl)
                        .putString(KEY_LATEST_NOTES, result.notes)
                        .remove(KEY_LAST_ERROR)
                        .apply();
            } else if (!result.error.isEmpty()) {
                prefs.edit().putString(KEY_LAST_ERROR, result.error).apply();
            }
            CHECKING.set(false);
            final Result delivered = result;
            MAIN.post(() -> {
                if (callback != null) {
                    callback.onResult(delivered);
                }
            });
        });
    }

    public static Result cached(Context context) {
        Context app = context.getApplicationContext();
        return cached(app, installed(app));
    }

    public static String statusLabel(Context context) {
        Context app = context.getApplicationContext();
        Installed installed = installed(app);
        SharedPreferences prefs = prefs(app);
        String latest = prefs.getString(KEY_LATEST_VERSION, "");
        if (latest == null || latest.trim().isEmpty()) {
            String error = prefs.getString(KEY_LAST_ERROR, "");
            if (error != null && !error.trim().isEmpty()) {
                return "当前 " + installed.versionName + " · 检查失败";
            }
            return "当前 " + installed.versionName + " · 点按检查";
        }
        int compare = compareVersions(latest, installed.versionName);
        if (compare > 0) {
            return "发现 " + latest + " · 点按更新";
        }
        return "当前 " + installed.versionName + " · 已是最新";
    }

    private static Result cached(Context app, Installed installed) {
        SharedPreferences prefs = prefs(app);
        String latest = prefs.getString(KEY_LATEST_VERSION, "");
        if (latest == null || latest.trim().isEmpty()) {
            return null;
        }
        String url = prefs.getString(KEY_LATEST_URL, "");
        String apk = prefs.getString(KEY_LATEST_APK_URL, "");
        String notes = prefs.getString(KEY_LATEST_NOTES, "");
        int compare = compareVersions(latest, installed.versionName);
        return new Result(true, compare > 0, compareVersions(installed.versionName, latest) > 0,
                installed.versionName, latest, url, apk, notes, "");
    }

    private static Result fetch(Context app, Installed installed) throws Exception {
        Exception atomError = null;
        try {
            return fetchAtom(installed);
        } catch (Exception e) {
            atomError = e;
        }
        try {
            return fetchApi(installed);
        } catch (Exception e) {
            String detail = friendlyError(e);
            if (atomError != null && !detail.contains(friendlyError(atomError))) {
                detail = detail + "（Atom：" + friendlyError(atomError) + "）";
            }
            throw new Exception(detail, e);
        }
    }

    private static Result fetchAtom(Installed installed) throws Exception {
        String body = readUrl(ATOM_URL, "application/atom+xml");
        Matcher entry = ENTRY.matcher(body);
        if (!entry.find()) {
            throw new Exception("更新源没有返回版本条目");
        }
        String block = entry.group(1);
        String title = xmlText(firstGroup(TITLE, block));
        String releaseUrl = firstGroup(LINK, block).replace("&amp;", "&").trim();
        if (releaseUrl.isEmpty()) {
            throw new Exception("更新源没有返回发布页地址");
        }
        String version = versionFromText(title);
        if (version.isEmpty()) {
            version = versionFromText(releaseUrl);
        }
        if (version.isEmpty()) {
            throw new Exception("无法识别线上版本号");
        }
        int compare = compareVersions(version, installed.versionName);
        return new Result(true, compare > 0,
                compareVersions(installed.versionName, version) > 0,
                installed.versionName, version, releaseUrl, "", "", "");
    }

    private static Result fetchApi(Installed installed) throws Exception {
        String body = readUrl(API_URL, "application/vnd.github+json");
        JSONObject root = new JSONObject(body);
        String tag = root.optString("tag_name", "");
        String releaseUrl = root.optString("html_url", "");
        String notes = root.optString("body", "");
        String apkUrl = "";
        JSONArray assets = root.optJSONArray("assets");
        if (assets != null) {
            for (int i = 0; i < assets.length(); i++) {
                JSONObject asset = assets.optJSONObject(i);
                if (asset == null) {
                    continue;
                }
                String name = asset.optString("name", "");
                String url = asset.optString("browser_download_url", "");
                if (name.toLowerCase().endsWith(".apk") && url.startsWith("https://")) {
                    apkUrl = url;
                    break;
                }
            }
        }
        String version = versionFromText(tag);
        if (version.isEmpty()) {
            version = versionFromText(root.optString("name", ""));
        }
        if (version.isEmpty()) {
            throw new Exception("无法识别线上版本号");
        }
        int compare = compareVersions(version, installed.versionName);
        return new Result(true, compare > 0,
                compareVersions(installed.versionName, version) > 0,
                installed.versionName, version, releaseUrl, apkUrl,
                cleanNotes(notes), "");
    }

    private static String readUrl(String address, String accept) throws Exception {
        HttpURLConnection connection = null;
        InputStream input = null;
        try {
            connection = (HttpURLConnection) new URL(address).openConnection();
            connection.setConnectTimeout(6500);
            connection.setReadTimeout(8000);
            connection.setInstanceFollowRedirects(true);
            connection.setRequestProperty("User-Agent",
                    "XiangTou/" + installedVersionName(null) + " (Android)");
            connection.setRequestProperty("Accept", accept);
            int code = connection.getResponseCode();
            if (code < 200 || code >= 300) {
                throw new Exception("更新服务器返回 HTTP " + code);
            }
            input = connection.getInputStream();
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int read;
            int total = 0;
            while ((read = input.read(buffer)) != -1) {
                total += read;
                if (total > MAX_BODY_BYTES) {
                    throw new Exception("更新信息过大");
                }
                output.write(buffer, 0, read);
            }
            return output.toString("UTF-8");
        } finally {
            if (input != null) {
                try {
                    input.close();
                } catch (Throwable ignored) {
                }
            }
            if (connection != null) {
                connection.disconnect();
            }
        }
    }

    private static String installedVersionName(Context context) {
        if (context == null) {
            return "1.7.0";
        }
        try {
            PackageInfo info = context.getPackageManager()
                    .getPackageInfo(context.getPackageName(), 0);
            String name = info.versionName;
            return name == null || name.trim().isEmpty() ? "1.6.0" : name;
        } catch (Throwable ignored) {
            return "1.7.0";
        }
    }

    private static Installed installed(Context context) {
        int code = 115;
        String name = "1.6.0";
        try {
            PackageInfo info = context.getPackageManager()
                    .getPackageInfo(context.getPackageName(), 0);
            if (info.versionName != null && !info.versionName.trim().isEmpty()) {
                name = info.versionName;
            }
            code = (int) info.getLongVersionCode();
        } catch (Throwable ignored) {
        }
        return new Installed(name, code);
    }

    private static String versionFromText(String text) {
        if (text == null) {
            return "";
        }
        Matcher matcher = VERSION.matcher(text);
        return matcher.find() ? matcher.group(1) : "";
    }

    static int compareVersions(String left, String right) {
        int[] a = parseVersion(left);
        int[] b = parseVersion(right);
        for (int i = 0; i < 3; i++) {
            int compare = Integer.compare(a[i], b[i]);
            if (compare != 0) {
                return compare;
            }
        }
        return 0;
    }

    private static int[] parseVersion(String value) {
        int[] result = new int[]{0, 0, 0};
        if (value == null) {
            return result;
        }
        Matcher matcher = VERSION.matcher(value);
        if (!matcher.find()) {
            return result;
        }
        String[] parts = matcher.group(1).split("\\.");
        for (int i = 0; i < result.length && i < parts.length; i++) {
            try {
                result[i] = Integer.parseInt(parts[i]);
            } catch (NumberFormatException ignored) {
            }
        }
        return result;
    }

    private static String firstGroup(Pattern pattern, String text) {
        if (text == null) {
            return "";
        }
        Matcher matcher = pattern.matcher(text);
        return matcher.find() ? matcher.group(1) : "";
    }

    private static String xmlText(String value) {
        if (value == null) {
            return "";
        }
        try {
            return Html.fromHtml(value, Html.FROM_HTML_MODE_LEGACY).toString().trim();
        } catch (Throwable ignored) {
            return value.trim();
        }
    }

    private static String cleanNotes(String value) {
        if (value == null) {
            return "";
        }
        String notes = value.replace("\r", "").trim();
        notes = notes.replaceAll("(?m)^#{1,6}\\s*", "")
                .replace("**", "")
                .replace("__", "")
                .replace("`", "")
                .replaceAll("(?m)^[-*]\\s+", "· ");
        if (notes.length() > 1800) {
            notes = notes.substring(0, 1800) + "…";
        }
        return notes;
    }

    private static Result error(Installed installed, String message) {
        return new Result(false, false, false, installed.versionName, "", "", "",
                "", message == null ? "检查更新失败" : message);
    }

    private static String friendlyError(Throwable throwable) {
        if (throwable == null) {
            return "检查更新失败";
        }
        String message = throwable.getMessage();
        if (message == null || message.trim().isEmpty()) {
            message = throwable.getClass().getSimpleName();
        }
        if (message.contains("timed out") || message.contains("timeout")) {
            return "连接更新服务器超时";
        }
        if (message.contains("Unable to resolve host")
                || message.contains("UnknownHost")) {
            return "无法连接更新服务器，请检查网络";
        }
        return message;
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    private static void post(Callback callback, Result result) {
        MAIN.post(() -> {
            if (callback != null) {
                callback.onResult(result);
            }
        });
    }

    private static final class Installed {
        final String versionName;
        final int versionCode;

        Installed(String versionName, int versionCode) {
            this.versionName = versionName;
            this.versionCode = versionCode;
        }
    }
}
