package com.shengqiong.glow;

import android.content.Context;

final class DlnaBridge {

    private static final ProxySink SINK = new ProxySink();
    private static DlnaRenderer renderer;
    private static Context appContext;
    private static volatile Runnable attachListener;

    private DlnaBridge() {
    }

    static void setAttachListener(Runnable listener) {
        attachListener = listener;
    }

    static synchronized boolean isRunning() {
        return renderer != null;
    }

    static synchronized String describe() {
        return renderer == null ? "" : renderer.describe();
    }

    static String title() {
        DlnaRenderer value = renderer;
        return value == null ? "" : value.title();
    }

    static String artist() {
        DlnaRenderer value = renderer;
        return value == null ? "" : value.artist();
    }

    static long position() {
        DlnaRenderer value = renderer;
        return value == null ? 0L : value.position();
    }

    static long duration() {
        DlnaRenderer value = renderer;
        return value == null ? 0L : value.duration();
    }

    static boolean playing() {
        DlnaRenderer value = renderer;
        return value != null && value.playing();
    }

    static boolean hasSource() {
        DlnaRenderer value = renderer;
        return value != null && value.hasSource();
    }

    static void togglePause() {
        DlnaRenderer value = renderer;
        if (value != null) {
            value.togglePause();
        }
    }

    static synchronized void disconnect() {
        DlnaRenderer value = renderer;
        if (value != null) {
            value.disconnectSource();
        }
        SINK.detach();
    }

    static void seek(long ms) {
        DlnaRenderer value = renderer;
        if (value != null) {
            value.seek(ms);
        }
    }

    static synchronized void start(Context context, DlnaRenderer.Listener listener) {
        if (renderer != null) {
            return;
        }
        appContext = context.getApplicationContext();
        renderer = new DlnaRenderer(appContext, SINK, listener);
        renderer.start();
        Diag.log("dlna", "待机接收端已启动 " + renderer.describe());
    }

    static synchronized void stop() {
        DlnaRenderer value = renderer;
        renderer = null;
        SINK.detach();
        if (value != null) {
            new Thread(value::stop, "dlna-idle-stop").start();
        }
    }

    static void attach(AudioPipeline bus) {
        if (bus == null) {
            return;
        }
        SINK.attach(bus);
        Runnable listener = attachListener;
        if (listener != null) {
            try {
                listener.run();
            } catch (Throwable ignored) {
            }
        }
    }

    static void detach() {
        SINK.detach();
        Runnable listener = attachListener;
        if (listener != null) {
            try {
                listener.run();
            } catch (Throwable ignored) {
            }
        }
    }

    static final class ProxySink implements PcmSink {

        private volatile AudioPipeline target;

        void attach(AudioPipeline bus) {
            target = bus;
        }

        void detach() {
            target = null;
        }

        @Override
        public void write(short[] src, int samples) {
            AudioPipeline sink = target;
            if (sink != null) {
                sink.write(src, samples);
            }
        }
    }
}
