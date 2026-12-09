package com.shengqiong.glow;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.view.ViewGroup;

import com.shengqiong.glow.glass.GlassDialog;
import com.shengqiong.glow.glass.GlassToast;

public final class UpdateCenter {
    public interface Listener {
        void onResult(UpdateChecker.Result result);
    }

    private static boolean manualChecking;

    private UpdateCenter() {
    }

    public static void checkManual(Activity activity, ViewGroup backdrop, Listener listener) {
        if (activity == null || activity.isFinishing()) {
            return;
        }
        if (manualChecking) {
            GlassToast.show(activity, "正在检查更新，请稍候", false);
            return;
        }
        manualChecking = true;
        GlassToast.show(activity, "正在检查更新…", false);
        UpdateChecker.check(activity, true, result -> {
            manualChecking = false;
            if (activity.isFinishing() || activity.isDestroyed()) {
                return;
            }
            if (listener != null) {
                listener.onResult(result);
            }
            showResult(activity, backdrop, result, listener);
        });
    }

    private static void showResult(Activity activity, ViewGroup backdrop,
                                   UpdateChecker.Result result, Listener listener) {
        if (!result.success) {
            new GlassDialog.Builder(activity, backdrop)
                    .title("检查更新")
                    .message("暂时无法连接更新服务器。\n\n" + result.error
                            + "\n\n请检查网络后重试。")
                    .positive("重试", () -> checkManual(activity, backdrop, listener))
                    .negative("关闭", null)
                    .show();
            return;
        }

        if (result.available) {
            StringBuilder message = new StringBuilder();
            message.append("当前版本：").append(result.installedVersion)
                    .append("\n线上版本：").append(result.latestVersion);
            if (!result.notes.trim().isEmpty()) {
                message.append("\n\n").append(result.notes.trim());
            } else {
                message.append("\n\n更新内容请查看 GitHub Release 页面。");
            }
            message.append("\n\n下载后直接覆盖安装即可，应用数据会保留。");
            String url = result.apkUrl == null || result.apkUrl.trim().isEmpty()
                    ? result.releaseUrl : result.apkUrl;
            GlassDialog.Builder builder = new GlassDialog.Builder(activity, backdrop)
                    .title("发现新版本")
                    .message(message.toString())
                    .negative("稍后", null);
            if (url != null && !url.trim().isEmpty()) {
                builder.positive("下载更新", () -> openUrl(activity, url));
            } else {
                builder.positive("知道了", null);
            }
            builder.show();
            return;
        }

        String message = "当前版本：" + result.installedVersion
                + "\n线上版本：" + (result.latestVersion.isEmpty() ? "未知" : result.latestVersion);
        if (result.newerThanRemote) {
            message += "\n\n你当前使用的版本比线上 Release 更新，可能是本地构建或开发版。";
        } else {
            message += "\n\n已经是最新版本，无需更新。";
        }
        new GlassDialog.Builder(activity, backdrop)
                .title("已是最新版本")
                .message(message)
                .positive("知道了", null)
                .show();
    }

    private static void openUrl(Activity activity, String url) {
        try {
            Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            intent.addCategory(Intent.CATEGORY_BROWSABLE);
            activity.startActivity(intent);
        } catch (Throwable e) {
            GlassToast.show(activity, "无法打开下载页面，请手动访问 GitHub Releases", true);
        }
    }
}
