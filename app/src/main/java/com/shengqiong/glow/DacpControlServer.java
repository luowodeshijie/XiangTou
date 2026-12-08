package com.shengqiong.glow;

import android.content.Context;
import android.net.nsd.NsdManager;
import android.net.nsd.NsdServiceInfo;

import com.shengqiong.glow.airplay.DacpIdentity;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;

final class DacpControlServer {

    private static final String TAG = "dacp";
    private static final int MAX_REQUEST = 16 * 1024;

    private final Context context;
    private final Object lock = new Object();

    private ServerSocket server;
    private Thread acceptThread;
    private NsdManager nsd;
    private NsdManager.RegistrationListener registrationListener;
    private volatile boolean running;

    DacpControlServer(Context context) {
        this.context = context.getApplicationContext();
    }

    void start() {
        synchronized (lock) {
            if (running) {
                return;
            }
            try {
                server = new ServerSocket(0, 8, InetAddress.getByName("0.0.0.0"));
                server.setReuseAddress(true);
                running = true;
                acceptThread = new Thread(this::acceptLoop, "dacp-accept");
                acceptThread.setDaemon(true);
                acceptThread.start();
                registerMdns(server.getLocalPort());
                Diag.log(TAG, "DACP 已启动 port=" + server.getLocalPort()
                        + " id=" + DacpIdentity.ID);
            } catch (Exception e) {
                running = false;
                closeServer();
                Diag.log(TAG, "DACP 启动失败: " + e);
            }
        }
    }

    void stop() {
        NsdManager.RegistrationListener listener;
        NsdManager manager;
        synchronized (lock) {
            if (!running && server == null) {
                return;
            }
            running = false;
            closeServer();
            listener = registrationListener;
            manager = nsd;
            registrationListener = null;
            nsd = null;
        }
        if (manager != null && listener != null) {
            try {
                manager.unregisterService(listener);
            } catch (Exception ignored) {
            }
        }
        Diag.log(TAG, "DACP 已停止");
    }

    private void closeServer() {
        ServerSocket socket = server;
        server = null;
        if (socket != null) {
            try {
                socket.close();
            } catch (Exception ignored) {
            }
        }
    }

    private void registerMdns(int port) {
        NsdServiceInfo info = new NsdServiceInfo();
        info.setServiceName("iTunes_Ctrl_" + DacpIdentity.ID);
        info.setServiceType("_dacp._tcp");
        info.setPort(port);
        try {
            info.setAttribute("txtvers", "1");
            info.setAttribute("Ver", "131075");
        } catch (Exception ignored) {
        }
        NsdManager manager = (NsdManager) context.getSystemService(Context.NSD_SERVICE);
        if (manager == null) {
            Diag.log(TAG, "NsdManager 不可用");
            return;
        }
        NsdManager.RegistrationListener listener = new NsdManager.RegistrationListener() {
            @Override
            public void onServiceRegistered(NsdServiceInfo serviceInfo) {
                Diag.log(TAG, "DACP mDNS 已注册 " + serviceInfo.getServiceName());
            }

            @Override
            public void onRegistrationFailed(NsdServiceInfo serviceInfo, int errorCode) {
                Diag.log(TAG, "DACP mDNS 注册失败 " + serviceInfo.getServiceName()
                        + " code=" + errorCode);
            }

            @Override
            public void onServiceUnregistered(NsdServiceInfo serviceInfo) {
                Diag.log(TAG, "DACP mDNS 已注销 " + serviceInfo.getServiceName());
            }

            @Override
            public void onUnregistrationFailed(NsdServiceInfo serviceInfo, int errorCode) {
                Diag.log(TAG, "DACP mDNS 注销失败 code=" + errorCode);
            }
        };
        nsd = manager;
        registrationListener = listener;
        try {
            manager.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener);
        } catch (Exception e) {
            Diag.log(TAG, "DACP mDNS 注册异常: " + e);
        }
    }

    private void acceptLoop() {
        while (running) {
            ServerSocket socket = server;
            if (socket == null) {
                return;
            }
            try (Socket client = socket.accept()) {
                client.setSoTimeout(3000);
                handle(client);
            } catch (SocketException e) {
                if (running) {
                    Diag.log(TAG, "DACP accept 结束: " + e.getMessage());
                }
                return;
            } catch (Exception e) {
                if (running) {
                    Diag.log(TAG, "DACP 请求异常: " + e.getMessage());
                }
            }
        }
    }

    private void handle(Socket socket) throws Exception {
        InputStream in = socket.getInputStream();
        OutputStream out = socket.getOutputStream();
        byte[] data = new byte[MAX_REQUEST];
        int size = 0;
        while (size < data.length) {
            int n = in.read(data, size, data.length - size);
            if (n <= 0) {
                break;
            }
            size += n;
            if (endsWithHeader(data, size)) {
                break;
            }
        }
        if (size <= 0) {
            return;
        }
        String request = new String(data, 0, size, "ISO-8859-1");
        String[] lines = request.split("\r\n");
        if (lines.length == 0) {
            respond(out, 400);
            return;
        }
        String[] first = lines[0].split(" ");
        if (first.length < 2) {
            respond(out, 400);
            return;
        }
        String method = first[0];
        String target = first[1];
        Map<String, String> headers = new LinkedHashMap<>();
        for (int i = 1; i < lines.length; i++) {
            int colon = lines[i].indexOf(':');
            if (colon > 0) {
                headers.put(lines[i].substring(0, colon).trim().toLowerCase(Locale.US),
                        lines[i].substring(colon + 1).trim());
            }
        }
        String token = headers.get("active-remote");
        if (token == null || !token.equals(DacpIdentity.ACTIVE_REMOTE)) {
            Diag.log(TAG, "拒绝 DACP 请求：Active-Remote 不匹配");
            respond(out, 403);
            return;
        }
        if (!"GET".equalsIgnoreCase(method)) {
            respond(out, 405);
            return;
        }

        String path = target;
        String query = "";
        int q = path.indexOf('?');
        if (q >= 0) {
            query = path.substring(q + 1);
            path = path.substring(0, q);
        }
        String prefix = "/ctrl-int/1/";
        if (!path.startsWith(prefix)) {
            respond(out, 404);
            return;
        }
        String command = path.substring(prefix.length());
        CastCoordinator coordinator = CastCoordinator.get();
        boolean ok = true;
        switch (command) {
            case "play":
                ok = coordinator.playSource();
                break;
            case "pause":
                ok = coordinator.pauseSource();
                break;
            case "playpause":
                ok = coordinator.togglePlayPause();
                break;
            case "stop":
                ok = coordinator.pauseSource();
                break;
            case "nextitem":
                ok = coordinator.skipToNext();
                break;
            case "previtem":
                ok = coordinator.skipToPrevious();
                break;
            case "volumeup":
                coordinator.setVolume(coordinator.volumePercent() + 5);
                break;
            case "volumedown":
                coordinator.setVolume(coordinator.volumePercent() - 5);
                break;
            case "setproperty":
                ok = handleSetProperty(coordinator, query);
                break;
            case "getproperty":
                Diag.log(TAG, "DACP getproperty " + query);
                break;
            default:
                Diag.log(TAG, "忽略未知 DACP 命令 " + command);
                break;
        }
        Diag.log(TAG, "DACP " + command + " -> " + (ok ? "已执行" : "未执行"));
        respond(out, 204);
    }

    private boolean handleSetProperty(CastCoordinator coordinator, String query) {
        Map<String, String> values = new LinkedHashMap<>();
        if (query != null && !query.isEmpty()) {
            for (String part : query.split("&")) {
                int eq = part.indexOf('=');
                if (eq > 0) {
                    try {
                        values.put(java.net.URLDecoder.decode(part.substring(0, eq), "UTF-8"),
                                java.net.URLDecoder.decode(part.substring(eq + 1), "UTF-8"));
                    } catch (Exception ignored) {
                    }
                }
            }
        }
        String dbText = values.get("dmcp.device-volume");
        if (dbText != null) {
            try {
                float db = Float.parseFloat(dbText.trim());
                int percent = Math.max(0, Math.min(100,
                        Math.round((db + 30.0f) / 0.3f)));
                coordinator.setVolume(percent);
                return true;
            } catch (NumberFormatException ignored) {
            }
        }
        String timeText = values.get("dacp.playingtime");
        if (timeText != null) {
            try {
                long ms = Long.parseLong(timeText.trim());
                return coordinator.seekSource(Math.max(0L, ms));
            } catch (NumberFormatException ignored) {
            }
        }
        String playStatus = values.get("dmcp.playstatus");
        if (playStatus != null) {
            if ("1".equals(playStatus) || "playing".equalsIgnoreCase(playStatus)) {
                return coordinator.playSource();
            }
            if ("2".equals(playStatus) || "paused".equalsIgnoreCase(playStatus)) {
                return coordinator.pauseSource();
            }
        }
        return true;
    }

    private static boolean endsWithHeader(byte[] data, int size) {
        if (size < 4) {
            return false;
        }
        return data[size - 4] == '\r' && data[size - 3] == '\n'
                && data[size - 2] == '\r' && data[size - 1] == '\n';
    }

    private static void respond(OutputStream out, int status) throws Exception {
        String reason;
        if (status == 204) {
            reason = "No Content";
        } else if (status == 403) {
            reason = "Forbidden";
        } else if (status == 404) {
            reason = "Not Found";
        } else if (status == 405) {
            reason = "Method Not Allowed";
        } else {
            reason = "Bad Request";
        }
        SimpleDateFormat date = new SimpleDateFormat(
                "EEE, dd MMM yyyy HH:mm:ss 'GMT'", Locale.US);
        date.setTimeZone(TimeZone.getTimeZone("GMT"));
        String response = "HTTP/1.1 " + status + " " + reason + "\r\n"
                + "Date: " + date.format(new Date()) + "\r\n"
                + "DAAP-Server: iTunes/10.6 (Mac OS X)\r\n"
                + "Content-Type: application/x-dmap-tagged\r\n"
                + "Content-Length: 0\r\n"
                + "Connection: close\r\n"
                + "\r\n";
        out.write(response.getBytes("ISO-8859-1"));
        out.flush();
    }
}
