package com.shengqiong.glow;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.concurrent.TimeUnit;

final class RootAccess {

    private static final String TAG = "root";
    private static final long TIMEOUT_MS = 45000L;

    private RootAccess() {
    }

    static Result probe() {
        Process process = null;
        try {
            process = new ProcessBuilder("su", "-c", "id")
                    .redirectErrorStream(true)
                    .start();
            boolean finished = process.waitFor(TIMEOUT_MS, TimeUnit.MILLISECONDS);
            if (!finished) {
                process.destroy();
                Diag.log(TAG, "Root 授权等待超时");
                return Result.failure("等待 root 授权超时");
            }
            String output = readOutput(process.getInputStream()).trim();
            int exit = process.exitValue();
            Diag.log(TAG, "Root 预检 exit=" + exit + " output=" + output);
            if (exit == 0 && output.contains("uid=0")) {
                return Result.success();
            }
            String detail = output.isEmpty() ? "su 返回非零退出码" : shorten(output, 160);
            return Result.failure(detail);
        } catch (Exception e) {
            Diag.log(TAG, "Root 预检失败: " + e);
            String message = e.getMessage();
            if (message == null || message.isEmpty()
                    || message.contains("No such file")
                    || message.contains("Cannot run program")) {
                return Result.failure("未找到 su，设备可能未 root");
            }
            return Result.failure(message);
        } finally {
            if (process != null) {
                process.destroy();
            }
        }
    }

    private static String readOutput(InputStream stream) {
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[256];
            int n;
            while ((n = stream.read(buffer)) >= 0) {
                out.write(buffer, 0, n);
                if (out.size() > 2048) {
                    break;
                }
            }
            return out.toString("UTF-8");
        } catch (Exception ignored) {
            return "";
        }
    }

    private static String shorten(String text, int max) {
        String oneLine = text.replace('\n', ' ').trim();
        return oneLine.length() <= max ? oneLine : oneLine.substring(0, max) + "…";
    }

    static final class Result {
        final boolean granted;
        final String message;

        private Result(boolean granted, String message) {
            this.granted = granted;
            this.message = message;
        }

        static Result success() {
            return new Result(true, "Root 权限已授予");
        }

        static Result failure(String message) {
            return new Result(false, message);
        }
    }
}
