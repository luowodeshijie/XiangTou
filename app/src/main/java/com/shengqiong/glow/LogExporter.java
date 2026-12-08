package com.shengqiong.glow;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import android.content.Context;
import android.content.ClipData;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.net.Uri;
import android.os.Build;

import com.shengqiong.glow.airplay.ProtocolLog;

public final class LogExporter {

    public static final String AUTHORITY = "com.shengqiong.glow.oss.logs";
    private static final String DIR = "diagnostics";

    private LogExporter() {
    }

    public static File export(Context context) throws IOException {
        File base = context.getExternalFilesDir(null);
        if (base == null) base = context.getFilesDir();
        File dir = new File(base, DIR);
        if (!dir.exists() && !dir.mkdirs()) {
            throw new IOException("无法创建日志目录");
        }
        String stamp = new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(new Date());
        File zip = new File(dir, "shengqiong-logs-" + stamp + ".zip");
        try (ZipOutputStream out = new ZipOutputStream(new FileOutputStream(zip))) {
            put(out, "device.txt", deviceInfo(context));
            put(out, "diagnostics.txt", Diag.dump());
            put(out, "protocol.txt", ProtocolLog.dump());
        }
        return zip;
    }

    public static void share(Context context, File file) {
        Uri uri = Uri.parse("content://" + AUTHORITY + "/" + file.getName());
        Intent send = new Intent(Intent.ACTION_SEND);
        send.setType("application/zip");
        send.putExtra(Intent.EXTRA_STREAM, uri);
        send.setClipData(ClipData.newRawUri("响投诊断日志", uri));
        send.putExtra(Intent.EXTRA_SUBJECT, "响投诊断日志");
        send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        Intent chooser = Intent.createChooser(send, "分享诊断日志");
        chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        context.startActivity(chooser);
    }

    public static File directory(Context context) {
        File base = context.getExternalFilesDir(null);
        if (base == null) base = context.getFilesDir();
        return new File(base, DIR);
    }

    private static String deviceInfo(Context context) {
        StringBuilder sb = new StringBuilder();
        sb.append("app=响投\n");
        sb.append("package=").append(context.getPackageName()).append('\n');
        try {
            PackageInfo info = context.getPackageManager().getPackageInfo(context.getPackageName(), 0);
            sb.append("versionName=").append(info.versionName).append('\n');
            sb.append("versionCode=").append(info.getLongVersionCode()).append('\n');
        } catch (Throwable ignored) {
        }
        sb.append("manufacturer=").append(Build.MANUFACTURER).append('\n');
        sb.append("brand=").append(Build.BRAND).append('\n');
        sb.append("model=").append(Build.MODEL).append('\n');
        sb.append("device=").append(Build.DEVICE).append('\n');
        sb.append("android=").append(Build.VERSION.RELEASE).append('\n');
        sb.append("sdk=").append(Build.VERSION.SDK_INT).append('\n');
        sb.append("time=").append(new SimpleDateFormat("yyyy-MM-dd HH:mm:ss Z", Locale.US)
                .format(new Date())).append('\n');
        sb.append("castActive=").append(CastCoordinator.get().isActive()).append('\n');
        sb.append("castTarget=").append(CastCoordinator.get().targetName()).append('\n');
        return sb.toString();
    }

    private static void put(ZipOutputStream out, String name, String content) throws IOException {
        out.putNextEntry(new ZipEntry(name));
        byte[] bytes = (content == null ? "" : content).getBytes(StandardCharsets.UTF_8);
        out.write(bytes);
        out.closeEntry();
    }

    public static long sizeOf(File file) {
        try (FileInputStream in = new FileInputStream(file)) {
            return in.getChannel().size();
        } catch (Throwable ignored) {
            return file.length();
        }
    }
}
