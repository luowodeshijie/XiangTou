package com.shengqiong.glow;

import android.content.Context;
import android.content.pm.PackageManager;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import rikka.shizuku.Shizuku;

final class ShizukuAudioSource {

    private static final String TAG = "shizuku";
    private static final long HEADER_TIMEOUT_MS = 15000L;
    private static final int MAX_HEADER_PREAMBLE = 2048;
    private static final String CAPTURE_AUDIO_OUTPUT =
            "android.permission.CAPTURE_AUDIO_OUTPUT";

    private final Context context;
    private final AudioPipeline bus;

    private volatile boolean running;
    private volatile boolean stopped;
    private Process process;
    private InputStream input;
    private Thread reader;
    private ErrorCollector errorCollector;
    private final CaptureGain captureGain = new CaptureGain();

    ShizukuAudioSource(Context context, AudioPipeline bus) {
        this.context = context.getApplicationContext();
        this.bus = bus;
    }

    void start() throws Exception {
        stopped = false;
        if (!ShizukuAccess.isBinderAvailable()) {
            throw new IOException("未检测到 Shizuku。请先安装并启动 Shizuku，再选择「Shizuku」。");
        }
        if (!ShizukuAccess.hasPermission()) {
            throw new IOException("Shizuku 尚未授权给响投，请允许后再试。");
        }

        int uid = Shizuku.getUid();
        if (uid != 0) {
            int capturePermission = Shizuku.checkRemotePermission(CAPTURE_AUDIO_OUTPUT);
            if (capturePermission != PackageManager.PERMISSION_GRANTED) {
                throw new IOException("当前系统的 ADB shell 没有 CAPTURE_AUDIO_OUTPUT 权限，"
                        + "无法采集系统混音。请改用「内部音频」或「Root」。");
            }
        }

        String apk = context.getPackageCodePath();
        String parentArg = String.valueOf(android.os.Process.myPid());
        String[] captureEnvironment = captureEnvironment(apk);
        String propertyArg = "-Djava.class.path=" + apk;

        String[][] commands = new String[][]{
                {"/system/bin/app_process", "/system/bin",
                        "com.shengqiong.glow.RootAudioCapture", parentArg},
                {"/system/bin/app_process", propertyArg, "/system/bin",
                        "com.shengqiong.glow.RootAudioCapture", parentArg}
        };
        String[][] environments = new String[][]{
                captureEnvironment,
                null
        };
        String[] labels = new String[]{"Shizuku shell", "Shizuku shell/JVM 参数"};

        Exception lastFailure = null;
        for (int i = 0; i < commands.length; i++) {
            Process candidate = null;
            ErrorCollector errors = null;
            try {
                candidate = newShizukuProcess(commands[i], environments[i]);
                errors = new ErrorCollector(candidate.getErrorStream());
                errors.start();
                if (!readHeader(candidate)) {
                    String detail = errors.text();
                    throw new IOException("Shizuku 采集端未返回 PCM 头"
                            + (detail.isEmpty() ? "" : "：" + detail));
                }
                if (stopped) {
                    destroy(candidate);
                    throw new IOException("已取消 Shizuku 采集");
                }
                process = candidate;
                input = candidate.getInputStream();
                errorCollector = errors;
                running = true;
                reader = new Thread(this::readLoop, "shizuku-capture-reader");
                reader.start();
                Diag.log(TAG, "Shizuku/ADB 采集启动成功（" + labels[i]
                        + "，uid=" + uid + "，classpath=" + apk + "）");
                return;
            } catch (Exception e) {
                lastFailure = e;
                Diag.log(TAG, "Shizuku 采集尝试失败（" + labels[i] + "）: " + e.getMessage());
                destroy(candidate);
            }
        }

        String detail = lastFailure == null ? "" : lastFailure.getMessage();
        throw new IOException("Shizuku 音频不可用"
                + (detail == null || detail.isEmpty() ? "" : "：" + detail)
                + "。请确认 Shizuku 正在运行、已授权，并改用「内部音频」作为备选。",
                lastFailure);
    }

    private static String[] captureEnvironment(String apk) {
        Map<String, String> values = new LinkedHashMap<>();
        try {
            values.putAll(System.getenv());
        } catch (Throwable ignored) {
        }
        values.put("CLASSPATH", apk);
        String[] environment = new String[values.size()];
        int i = 0;
        for (Map.Entry<String, String> entry : values.entrySet()) {
            environment[i++] = entry.getKey() + "=" + entry.getValue();
        }
        return environment;
    }

    private static Process newShizukuProcess(String[] command, String[] environment)
            throws Exception {
        try {
            Method method = Shizuku.class.getDeclaredMethod(
                    "newProcess", String[].class, String[].class, String.class);
            method.setAccessible(true);
            Object result = method.invoke(null, command, environment, null);
            if (!(result instanceof Process)) {
                throw new IOException("Shizuku 未返回可用的远程进程");
            }
            return (Process) result;
        } catch (InvocationTargetException e) {
            Throwable cause = e.getCause();
            if (cause instanceof Exception) {
                throw (Exception) cause;
            }
            throw new IOException("Shizuku 启动采集进程失败", cause);
        }
    }

    private boolean readHeader(Process candidate) throws Exception {
        ExecutorService executor = Executors.newSingleThreadExecutor();
        Future<Boolean> future = executor.submit(() -> {
            InputStream stream = candidate.getInputStream();
            int matched = 0;
            int preamble = 0;
            while (preamble <= MAX_HEADER_PREAMBLE) {
                int b = stream.read();
                if (b < 0) {
                    return false;
                }
                if ((byte) b == RootAudioCapture.MAGIC[matched]) {
                    matched++;
                    if (matched == RootAudioCapture.MAGIC.length) {
                        if (preamble > 0) {
                            Diag.log(TAG, "Shizuku 输出头前有 " + preamble
                                    + " 字节附加内容，已跳过");
                        }
                        return true;
                    }
                } else {
                    preamble++;
                    matched = ((byte) b == RootAudioCapture.MAGIC[0]) ? 1 : 0;
                }
            }
            return false;
        });
        try {
            return future.get(HEADER_TIMEOUT_MS, TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            return false;
        } finally {
            executor.shutdownNow();
        }
    }

    private void readLoop() {
        byte[] raw = new byte[4096];
        short[] pcm = new short[raw.length / 2 + 2];
        int carry = -1;
        short pendingSample = 0;
        boolean hasPendingSample = false;
        try {
            while (running) {
                int n = input.read(raw);
                if (n < 0) {
                    break;
                }
                if (n == 0) {
                    continue;
                }
                int offset = 0;
                int count = 0;
                if (hasPendingSample) {
                    pcm[count++] = pendingSample;
                    hasPendingSample = false;
                }
                if (carry >= 0) {
                    pcm[count++] = (short) ((carry & 0xFF) | ((raw[0] & 0xFF) << 8));
                    offset = 1;
                    carry = -1;
                }
                for (int i = offset; i + 1 < n; i += 2) {
                    pcm[count++] = (short) ((raw[i] & 0xFF) | ((raw[i + 1] & 0xFF) << 8));
                }
                if (((n - offset) & 1) == 1) {
                    carry = raw[n - 1] & 0xFF;
                }
                if ((count & 1) == 1) {
                    pendingSample = pcm[count - 1];
                    count--;
                    hasPendingSample = true;
                }
                if (count > 0) {
                    captureGain.apply(pcm, count);
                    bus.write(pcm, count);
                }
            }
            Diag.log(TAG, "Shizuku 采集流结束");
        } catch (Throwable e) {
            if (running) {
                Diag.log(TAG, "Shizuku 采集读取失败: " + e.getMessage());
            }
        }
    }

    void stop() {
        stopped = true;
        running = false;
        Process p = process;
        process = null;
        if (p != null) {
            try {
                OutputStream stdin = p.getOutputStream();
                stdin.write('q');
                stdin.flush();
            } catch (Throwable ignored) {
            }
            boolean exited = false;
            try {
                exited = p.waitFor(1600, TimeUnit.MILLISECONDS);
            } catch (Throwable ignored) {
            }
            if (!exited) {
                p.destroy();
                try {
                    p.waitFor(600, TimeUnit.MILLISECONDS);
                } catch (Throwable ignored) {
                }
            }
        }
        Thread t = reader;
        reader = null;
        if (t != null) {
            try {
                t.join(700);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        InputStream in = input;
        input = null;
        if (in != null) {
            try {
                in.close();
            } catch (Throwable ignored) {
            }
        }
        ErrorCollector errors = errorCollector;
        errorCollector = null;
        if (errors != null) {
            errors.interrupt();
        }
        AudioRouteRecovery.restore(context);
    }

    private static void destroy(Process process) {
        if (process == null) {
            return;
        }
        try {
            OutputStream stdin = process.getOutputStream();
            stdin.write('q');
            stdin.flush();
        } catch (Throwable ignored) {
        }
        process.destroy();
    }

    private static final class ErrorCollector extends Thread {
        private final StringBuilder lines = new StringBuilder();
        private final InputStream stream;

        ErrorCollector(InputStream stream) {
            super("shizuku-capture-stderr");
            setDaemon(true);
            this.stream = stream;
        }

        @Override
        public void run() {
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(stream))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    synchronized (lines) {
                        if (lines.length() < 3000) {
                            lines.append(line).append('\n');
                        }
                    }
                    Diag.log(TAG, line);
                }
            } catch (Throwable ignored) {
            }
        }

        String text() {
            synchronized (lines) {
                String value = lines.toString().trim();
                return value.length() > 300 ? value.substring(0, 300) : value;
            }
        }
    }
}
