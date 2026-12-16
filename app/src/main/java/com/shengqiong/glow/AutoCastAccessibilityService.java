package com.shengqiong.glow;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.ResolveInfo;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityManager;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class AutoCastAccessibilityService extends AccessibilityService {

    public static final String PREFS = "shengqiong";
    public static final String PREF_AUTO_CAST = "auto_cast_accessibility";

    private static final long ARM_TIMEOUT_MS = 30_000L;
    private static volatile long armedUntil;
    private static volatile long lastAttemptAt;
    private static volatile long lastSelectorClickAt;
    private static volatile long lastEntireClickAt;
    private static volatile long lastNextClickAt;
    private static volatile int entireClickCount;

    private static final String[] SINGLE_APP_TEXTS = {
            "单个应用", "仅此应用", "仅这个应用", "此应用",
            "single app", "this app"
    };

    private static final String[] ENTIRE_SCREEN_TEXTS = {
            "整个屏幕", "全屏", "完整屏幕",
            "entire screen", "full screen"
    };

    private static final String[] NEXT_TEXTS = {
            "下一步", "next"
    };

    private static final String[] BUTTON_IDS = {
            "android:id/button1",
            "android:id/button_positive",
            "android:id/positive",
            "com.android.systemui:id/button1",
            "com.android.systemui:id/positive_button",
            "com.android.systemui:id/positive",
            "com.android.settings:id/positive_button"
    };

    private static final String[] PROJECTION_WORDS = {
            "录制或投放", "录制或投射", "录制屏幕", "屏幕录制", "录屏", "投屏", "投射屏幕",
            "投射", "屏幕共享", "共享屏幕", "屏幕内容",
            "mediaprojection", "record or cast", "recording or casting",
            "start recording or casting", "screen cast", "screen recording",
            "screen capture", "cast your screen"
    };

    private static final String[] POSITIVE_WORDS = {
            "下一步", "开始录制", "开始投屏", "立即开始", "开始投放", "开始录制或投放",
            "开始录制或投射", "开始", "允许", "确定", "投屏", "投放", "共享",
            "next", "start now", "start recording", "start casting", "start",
            "allow", "ok", "cast", "share"
    };

    private static final String[] NEGATIVE_WORDS = {
            "取消", "拒绝", "不允许", "停止", "关闭", "cancel", "deny", "don't allow", "stop", "close"
    };

    private static final String[] CLICK_TEXTS = {
            "下一步", "开始录制", "开始投屏", "立即开始", "开始投放", "开始录制或投放",
            "开始录制或投射", "next", "start now", "start recording", "start casting",
            "allow", "确定", "允许", "ok", "cast", "开始", "投屏", "投放"
    };

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable retryRunnable = this::retryCurrentDialog;

    public static boolean isEnabled(Context context) {
        if (context == null) {
            return false;
        }
        String expected = context.getPackageName() + "/" + AutoCastAccessibilityService.class.getName();
        String shortName = context.getPackageName() + "/.AutoCastAccessibilityService";
        try {
            String enabled = Settings.Secure.getString(context.getContentResolver(),
                    Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            if (enabled != null) {
                for (String component : enabled.split(":")) {
                    if (component.equalsIgnoreCase(expected)
                            || component.equalsIgnoreCase(shortName)) {
                        return true;
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        try {
            AccessibilityManager manager = (AccessibilityManager) context
                    .getSystemService(Context.ACCESSIBILITY_SERVICE);
            if (manager != null) {
                for (AccessibilityServiceInfo info : manager.getEnabledAccessibilityServiceList(
                        AccessibilityServiceInfo.FEEDBACK_ALL_MASK)) {
                    ResolveInfo resolveInfo = info.getResolveInfo();
                    if (resolveInfo != null && resolveInfo.serviceInfo != null
                            && context.getPackageName().equals(resolveInfo.serviceInfo.packageName)
                            && AutoCastAccessibilityService.class.getName()
                            .equals(resolveInfo.serviceInfo.name)) {
                        return true;
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    public static boolean isAutoCastEnabled(Context context) {
        if (context == null) {
            return false;
        }
        SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        return prefs.getBoolean(PREF_AUTO_CAST, false) && isEnabled(context);
    }

    public static boolean armIfEnabled(Context context) {
        if (!isAutoCastEnabled(context)) {
            return false;
        }
        armedUntil = SystemClock.uptimeMillis() + ARM_TIMEOUT_MS;
        lastAttemptAt = 0L;
        lastSelectorClickAt = 0L;
        lastEntireClickAt = 0L;
        lastNextClickAt = 0L;
        entireClickCount = 0;
        Diag.log("accessibility", "已准备自动选择整个屏幕并确认投屏");
        return true;
    }

    public static void disarm() {
        armedUntil = 0L;
    }

    private static boolean isArmed() {
        return armedUntil > 0L && SystemClock.uptimeMillis() <= armedUntil;
    }

    private void scheduleDialogRetry() {
        handler.removeCallbacks(retryRunnable);
        handler.postDelayed(retryRunnable, 260L);
    }

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        try {
            AccessibilityServiceInfo info = getServiceInfo();
            if (info != null) {
                info.flags |= AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS;
                setServiceInfo(info);
            }
        } catch (Throwable ignored) {
        }
        Diag.log("accessibility", "无障碍自动投屏服务已连接");
    }

    @Override
    protected boolean onKeyEvent(KeyEvent event) {
        return VolumeKeyRouter.handle(this, event);
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (!isArmed() || event == null) {
            return;
        }
        int type = event.getEventType();
        if (type != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                && type != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) {
            return;
        }
        CharSequence packageName = event.getPackageName();
        if (packageName == null || getPackageName().contentEquals(packageName)) {
            return;
        }
        long now = SystemClock.uptimeMillis();
        if (now - lastAttemptAt < 180L) {
            return;
        }
        lastAttemptAt = now;

        AccessibilityNodeInfo root = findTargetWindow(event);
        if (root == null) {
            return;
        }
        handleDialog(root, event);
    }

    @Override
    public void onInterrupt() {
    }

    @Override
    public void onDestroy() {
        handler.removeCallbacks(retryRunnable);
        disarm();
        super.onDestroy();
        Diag.log("accessibility", "无障碍自动投屏服务已断开");
    }

    private void retryCurrentDialog() {
        if (!isArmed()) {
            return;
        }
        AccessibilityNodeInfo root = findTargetWindow(null);
        if (root != null) {
            handleDialog(root, null);
        }
    }

    private void handleDialog(AccessibilityNodeInfo root, AccessibilityEvent event) {
        String text = collectText(root);
        boolean single = containsAny(text, SINGLE_APP_TEXTS);
        boolean entire = containsAny(text, ENTIRE_SCREEN_TEXTS);
        long now = SystemClock.uptimeMillis();

        if (single && entire) {
            if (entireClickCount < 4
                    && now - lastEntireClickAt > 220L
                    && clickText(root, ENTIRE_SCREEN_TEXTS)) {
                lastEntireClickAt = now;
                entireClickCount++;
                Diag.log("accessibility", "已选择投屏范围：整个屏幕");
                scheduleDialogRetry();
            }
            return;
        }

        if (isTextSelected(root, ENTIRE_SCREEN_TEXTS)) {
            clickNextOrPositive(root, now);
            return;
        }

        if (isTextSelected(root, SINGLE_APP_TEXTS)) {
            clickSelector(root, now);
            return;
        }

        if (single) {
            clickSelector(root, now);
            return;
        }

        if (entire) {

            clickNextOrPositive(root, now);
            return;
        }

        clickPositive(root);
    }

    private void clickSelector(AccessibilityNodeInfo root, long now) {
        if (now - lastSelectorClickAt < 500L) {
            return;
        }
        if (clickText(root, SINGLE_APP_TEXTS)) {
            lastSelectorClickAt = now;
            Diag.log("accessibility", "展开投屏范围选择");
            scheduleDialogRetry();
        }
    }

    private void clickNextOrPositive(AccessibilityNodeInfo root, long now) {
        if (now - lastNextClickAt < 420L) {
            return;
        }
        if (clickText(root, NEXT_TEXTS) || clickPositive(root)) {
            lastNextClickAt = now;
            Diag.log("accessibility", "已点击系统投屏下一步");
            scheduleDialogRetry();
        }
    }

    private AccessibilityNodeInfo findTargetWindow(AccessibilityEvent event) {
        List<AccessibilityNodeInfo> roots = new ArrayList<>();
        try {
            AccessibilityNodeInfo active = getRootInActiveWindow();
            if (active != null) {
                roots.add(active);
            }
        } catch (Throwable ignored) {
        }
        try {
            List<AccessibilityWindowInfo> windows = getWindows();
            if (windows != null) {
                for (AccessibilityWindowInfo window : windows) {
                    if (window == null) {
                        continue;
                    }
                    AccessibilityNodeInfo root = window.getRoot();
                    if (root != null) {
                        roots.add(root);
                    }
                }
            }
        } catch (Throwable ignored) {
        }

        for (AccessibilityNodeInfo root : roots) {
            if (hasBothRangeOptions(root)) {
                return root;
            }
        }
        for (AccessibilityNodeInfo root : roots) {
            if (matchesProjectionWindow(root, event)) {
                return root;
            }
        }
        return null;
    }

    private boolean hasBothRangeOptions(AccessibilityNodeInfo root) {
        String text = collectText(root);
        return containsAny(text, SINGLE_APP_TEXTS)
                && containsAny(text, ENTIRE_SCREEN_TEXTS);
    }

    private boolean matchesProjectionWindow(AccessibilityNodeInfo root, AccessibilityEvent event) {
        if (root == null) {
            return false;
        }
        String text = collectText(root);
        boolean single = containsAny(text, SINGLE_APP_TEXTS);
        boolean entire = containsAny(text, ENTIRE_SCREEN_TEXTS);

        if (single && entire) {
            return true;
        }

        CharSequence className = event == null ? null : event.getClassName();
        String cls = className == null ? "" : className.toString().toLowerCase(Locale.ROOT);
        boolean classNameLooksProjection = cls.contains("mediaprojection")
                || cls.contains("screencapture") || cls.contains("screenrecord");
        boolean projection = containsAny(text, PROJECTION_WORDS);
        boolean positive = containsAny(text, POSITIVE_WORDS);
        boolean negative = containsAny(text, NEGATIVE_WORDS);
        return (projection && positive && negative)
                || (classNameLooksProjection && positive);
    }

    private boolean clickText(AccessibilityNodeInfo root, String[] candidates) {
        List<AccessibilityNodeInfo> nodes = new ArrayList<>();
        collectNodes(root, nodes, 0, new int[]{0});
        for (String candidate : candidates) {
            String wanted = normalize(candidate);
            for (AccessibilityNodeInfo node : nodes) {
                if (node == null) {
                    continue;
                }
                String label = nodeText(node);
                if (hasExactLabel(node, wanted)
                        && !containsAny(label, NEGATIVE_WORDS)
                        && clickNode(node)) {
                    return true;
                }
            }
        }
        return false;
    }

    private boolean isTextSelected(AccessibilityNodeInfo root, String[] candidates) {
        List<AccessibilityNodeInfo> nodes = new ArrayList<>();
        collectNodes(root, nodes, 0, new int[]{0});
        for (String candidate : candidates) {
            String wanted = normalize(candidate);
            for (AccessibilityNodeInfo node : nodes) {
                if (node == null || !hasExactLabel(node, wanted)) {
                    continue;
                }
                try {
                    if (node.isSelected() || node.isChecked()) {
                        return true;
                    }
                    AccessibilityNodeInfo parent = node.getParent();
                    if (parent != null && (parent.isSelected() || parent.isChecked())) {
                        return true;
                    }
                } catch (Throwable ignored) {
                }
            }
        }
        return false;
    }

    private static boolean hasExactLabel(AccessibilityNodeInfo node, String wanted) {
        if (node == null) {
            return false;
        }
        CharSequence text = node.getText();
        if (text != null && normalize(text.toString()).equals(wanted)) {
            return true;
        }
        CharSequence description = node.getContentDescription();
        return description != null && normalize(description.toString()).equals(wanted);
    }

    private boolean clickPositive(AccessibilityNodeInfo root) {
        for (String id : BUTTON_IDS) {
            try {
                List<AccessibilityNodeInfo> nodes =
                        root.findAccessibilityNodeInfosByViewId(id);
                if (nodes == null) {
                    continue;
                }
                for (AccessibilityNodeInfo node : nodes) {
                    if (node == null || containsAny(nodeText(node), NEGATIVE_WORDS)) {
                        continue;
                    }
                    if (clickNode(node)) {
                        return true;
                    }
                }
            } catch (Throwable ignored) {
            }
        }

        List<AccessibilityNodeInfo> all = new ArrayList<>();
        collectNodes(root, all, 0, new int[]{0});
        for (String candidate : CLICK_TEXTS) {
            String wanted = normalize(candidate);
            for (AccessibilityNodeInfo node : all) {
                if (node == null) {
                    continue;
                }
                if (hasExactLabel(node, wanted) && clickNode(node)) {
                    return true;
                }
            }
        }

        for (AccessibilityNodeInfo node : all) {
            if (node == null) {
                continue;
            }
            String label = normalize(nodeText(node));
            if (label.length() == 0 || label.length() > 20
                    || containsAny(label, NEGATIVE_WORDS)) {
                continue;
            }
            for (String candidate : POSITIVE_WORDS) {
                if (label.contains(normalize(candidate)) && clickNode(node)) {
                    return true;
                }
            }
        }
        return false;
    }

    private boolean clickNode(AccessibilityNodeInfo node) {
        AccessibilityNodeInfo current = node;
        for (int i = 0; i < 4 && current != null; i++) {
            try {
                if (current.isClickable() && current.isEnabled()
                        && current.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                    return true;
                }
                current = current.getParent();
            } catch (Throwable ignored) {
                return false;
            }
        }
        return false;
    }

    private static String collectText(AccessibilityNodeInfo root) {
        StringBuilder builder = new StringBuilder();
        collectNodes(root, new ArrayList<>(), 0, new int[]{0}, builder);
        return builder.toString().toLowerCase(Locale.ROOT);
    }

    private static void collectNodes(AccessibilityNodeInfo node, List<AccessibilityNodeInfo> out,
                                     int depth, int[] count) {
        collectNodes(node, out, depth, count, null);
    }

    private static void collectNodes(AccessibilityNodeInfo node, List<AccessibilityNodeInfo> out,
                                     int depth, int[] count, StringBuilder text) {
        if (node == null || depth > 20 || count[0] >= 500) {
            return;
        }
        count[0]++;
        if (out != null) {
            out.add(node);
        }
        if (text != null) {
            CharSequence label = node.getText();
            if (label != null) {
                text.append(' ').append(label);
            }
            CharSequence description = node.getContentDescription();
            if (description != null) {
                text.append(' ').append(description);
            }
        }
        int children;
        try {
            children = node.getChildCount();
        } catch (Throwable ignored) {
            return;
        }
        for (int i = 0; i < children; i++) {
            try {
                collectNodes(node.getChild(i), out, depth + 1, count, text);
            } catch (Throwable ignored) {
                return;
            }
        }
    }

    private static String nodeText(AccessibilityNodeInfo node) {
        StringBuilder builder = new StringBuilder();
        CharSequence text = node.getText();
        if (text != null) {
            builder.append(text);
        }
        CharSequence description = node.getContentDescription();
        if (description != null) {
            if (builder.length() > 0) {
                builder.append(' ');
            }
            builder.append(description);
        }
        return builder.toString();
    }

    private static boolean containsAny(String text, String[] words) {
        String normalized = normalize(text);
        for (String word : words) {
            if (normalized.contains(normalize(word))) {
                return true;
            }
        }
        return false;
    }

    private static String normalize(String value) {
        if (value == null) {
            return "";
        }
        return value.toLowerCase(Locale.ROOT)
                .replace('\u00A0', ' ')
                .replaceAll("\\s+", "")
                .trim();
    }
}
