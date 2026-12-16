package com.shengqiong.glow;

import android.content.Context;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

final class RootAudioSource {

    private static final String TAG = "root";
    private static final long HEADER_TIMEOUT_MS = 15000L;
    private static final int MAX_HEADER_PREAMBLE = 2048;

    private final Context context;
    private final AudioPipeline bus;

    private volatile boolean running;
    private volatile boolean stopped;
    private Process process;
    private InputStream input;
    private Thread reader;
    private ErrorCollector errorCollector;
    private final CaptureGain captureGain = new CaptureGain();

    RootAudioSource(Context context, AudioPipeline bus) {
        this.context = context;
        this.bus = bus;
    }

    void start() throws Exception {
        stopped = false;
        String apk = context.getPackageCodePath();

        String runtimeApk = "/data/local/tmp/xiangtou-root.apk";
        if (stopped) {
            throw new IOException("已取消 Root 采集");
        }
        boolean copied = prepareRuntimeApk(apk, runtimeApk);
        if (stopped) {
            throw new IOException("已取消 Root 采集");
        }
        String classpath = copied ? runtimeApk : apk;
        String parentArg = " " + android.os.Process.myPid();
        String envHelper = "env CLASSPATH=" + shellQuote(classpath)
                + " /system/bin/app_process /system/bin com.shengqiong.glow.RootAudioCapture"
                + parentArg;

        String propertyHelper = "/system/bin/app_process -Djava.class.path="
                + shellQuote(classpath)
                + " /system/bin com.shengqiong.glow.RootAudioCapture"
                + parentArg;

        Exception failure = null;
        Exception lastFailure = null;

        String[][] commands = new String[][]{
                {"su", "-c", envHelper},
                {"su", "-c", propertyHelper},
                {"su", "2000", "-c", envHelper},
                {"su", "2000", "-c", propertyHelper}
        };
        String[] labels = new String[]{"root UID", "root UID/JVM 参数",
                "shell UID", "shell UID/JVM 参数"};
        for (int i = 0; i < commands.length; i++) {
            String[] command = commands[i];
            Process candidate = null;
            ErrorCollector errors = null;
            try {
                candidate = new ProcessBuilder(command)
                        .redirectErrorStream(false)
                        .start();
                errors = new ErrorCollector(candidate.getErrorStream());
                errors.start();
                if (!readHeader(candidate)) {
                    String detail = errors.text();
                    throw new IOException("Root 采集未返回 PCM 头"
                            + (detail.isEmpty() ? "" : "：" + detail));
                }
                if (stopped) {
                    destroy(candidate);
                    throw new IOException("已取消 Root 采集");
                }
                process = candidate;
                input = candidate.getInputStream();
                errorCollector = errors;
                running = true;
                reader = new Thread(this::readLoop, "root-capture-reader");
                reader.start();
                Diag.log(TAG, "Root 采集启动成功（" + labels[i] + "）");
                return;
            } catch (Exception e) {
                failure = e;
                lastFailure = e;
                Diag.log(TAG, "Root 采集尝试失败（" + labels[i] + "）: " + e.getMessage());
                destroy(candidate);
            }
        }
        if (lastFailure instanceof IOException) {
            throw lastFailure;
        }
        throw new IOException("Root 模式不可用。请确认设备已 root 并允许 su，"
                + "或改用「内部音频」模式。", failure);
    }

    private boolean prepareRuntimeApk(String apk, String runtimeApk) {
        Process copy = null;
        try {
            String command = "cp " + shellQuote(apk) + " " + runtimeApk
                    + " && chmod 644 " + runtimeApk;
            copy = new ProcessBuilder("su", "-c", command)
                    .redirectErrorStream(true)
                    .start();
            boolean finished = copy.waitFor(20, TimeUnit.SECONDS);
            if (finished && copy.exitValue() == 0) {
                Diag.log(TAG, "Root helper APK 已准备: " + runtimeApk);
                return true;
            }
            Diag.log(TAG, "Root helper APK 复制失败，回退原 APK 路径");
        } catch (Throwable e) {
            Diag.log(TAG, "Root helper APK 复制异常: " + e.getMessage());
        } finally {
            destroy(copy);
        }
        return false;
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
                            Diag.log(TAG, "Root 输出头前有 " + preamble + " 字节附加内容，已跳过");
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
            Diag.log(TAG, "Root 采集流结束");
        } catch (Throwable e) {
            if (running) {
                Diag.log(TAG, "Root 采集读取失败: " + e.getMessage());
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

        killOrphanHelpers();
        AudioRouteRecovery.restore(context);
    }

    private static void killOrphanHelpers() {
        Process kill = null;
        try {
            kill = new ProcessBuilder("su", "-c",
                    "pkill -TERM -f com.shengqiong.glow.RootAudioCapture 2>/dev/null; "
                            + "pkill -TERM -f xiangtou-root.apk 2>/dev/null; true")
                    .redirectErrorStream(true)
                    .start();
            kill.waitFor(1200, TimeUnit.MILLISECONDS);
        } catch (Throwable e) {
            Diag.log(TAG, "清理 Root helper 失败: " + e.getMessage());
        } finally {
            destroy(kill);
        }
        try {
            Thread.sleep(120);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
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

    private static String shellQuote(String value) {
        return "'" + value.replace("'", "'\\''") + "'";
    }

    private static final class ErrorCollector extends Thread {
        private final StringBuilder lines = new StringBuilder();

        ErrorCollector(InputStream stream) {
            super("root-capture-stderr");
            setDaemon(true);
            this.stream = stream;
        }

        private final InputStream stream;

        @Override
        public void run() {
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(stream))) {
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
