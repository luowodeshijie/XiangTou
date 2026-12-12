package com.shengqiong.glow;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.LinkAddress;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.wifi.WifiManager;
import android.os.SystemClock;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.MulticastSocket;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class DlnaRenderer {

    interface Listener {
        void onTransport(String state, String title, String artist, long durationMs);

        void onError(String message);

        int getVolume();

        void setVolume(int percent);
    }

    static final String AVT = "urn:schemas-upnp-org:service:AVTransport:1";
    static final String RCS = "urn:schemas-upnp-org:service:RenderingControl:1";
    static final String CMS = "urn:schemas-upnp-org:service:ConnectionManager:1";
    static final String DEVICE_TYPE = "urn:schemas-upnp-org:device:MediaRenderer:1";

    private static final String PREF_UUID = "dlna_uuid";
    private static final String FRIENDLY_NAME = "响投 (HomePod)";
    private static final int MAX_AGE_SECONDS = 1800;
    private static final String SERVER_HEADER = "Android/10 UPnP/1.1 XiangTou/1.7.0";

    private final Context context;
    private final PcmSink bus;
    private final Listener listener;
    private final DlnaPlayer player;

    private volatile boolean started;
    private ServerSocket serverSocket;
    private MulticastSocket multicastSocket;
    private WifiManager.MulticastLock multicastLock;
    private Thread httpThread;
    private Thread ssdpThread;

    private NetworkInterface primaryIface;
    private volatile int searchCount;
    private volatile int descCount;
    private String uuid = "";
    private String localIp = "127.0.0.1";
    private int port;
    private String location = "";

    private String currentUri = "";
    private String currentMeta = "";
    private String trackTitle = "";
    private String trackArtist = "";
    private String trackAlbum = "";
    private String trackArtwork = "";

    DlnaRenderer(Context context, PcmSink bus, Listener listener) {
        this.context = context.getApplicationContext();
        this.bus = bus;
        this.listener = listener;
        this.player = new DlnaPlayer(bus, new DlnaPlayer.Listener() {
            @Override
            public void onState(String state) {
                notifyTransport();
            }

            @Override
            public void onError(String message) {
                Listener l = DlnaRenderer.this.listener;
                if (l != null) {
                    l.onError(message);
                }
            }

            @Override
            public void onProgress(long positionMs, long durationMs) {
            }
        });
    }

    void start() {
        if (started) {
            return;
        }
        uuid = loadUuid();
        LocalLink link = resolveLocalLink();
        localIp = link.ip;
        primaryIface = link.iface;
        try {
            serverSocket = new ServerSocket();
            serverSocket.setReuseAddress(true);
            serverSocket.bind(new InetSocketAddress(0));
            port = serverSocket.getLocalPort();
        } catch (IOException e) {
            Diag.log("dlna", "无法监听本地端口: " + e.getMessage());
            return;
        }
        location = "http://" + localIp + ":" + port + "/dd.xml";
        started = true;
        player.start();

        httpThread = new Thread(this::serveHttp, "dlna-http");
        httpThread.start();
        ssdpThread = new Thread(this::serveSsdp, "dlna-ssdp");
        ssdpThread.start();

        Diag.log("dlna", "DLNA 接收端已启动，地址=" + location + "，名称=" + FRIENDLY_NAME);
    }

    String title() {
        return trackTitle;
    }

    String artist() {
        return trackArtist;
    }

    long position() {
        return player.position();
    }

    long duration() {
        return player.duration();
    }

    boolean playing() {
        return player.playing();
    }

    boolean hasSource() {
        return player.sourceLoaded();
    }

    void togglePause() {
        player.togglePause();
    }

    void seek(long ms) {
        player.seekTo(ms);
    }

    String describe() {
        return (started ? "DLNA 运行中" : "DLNA 未启动") + " · " + location
                + " · 收到搜索 " + searchCount + " 次"
                + " · 描述请求 " + descCount + " 次";
    }

    void disconnectSource() {
        player.stop();
    }

    void stop() {
        if (!started) {
            return;
        }
        started = false;
        sendByeBye();
        player.stop();
        closeQuietly(serverSocket);
        closeQuietly(multicastSocket);
        if (multicastLock != null && multicastLock.isHeld()) {
            try {
                multicastLock.release();
            } catch (Throwable ignored) {
            }
        }
        multicastLock = null;
        serverSocket = null;
        multicastSocket = null;
        currentUri = "";
        currentMeta = "";
        trackTitle = "";
        trackArtist = "";
        trackAlbum = "";
        trackArtwork = "";
        Diag.log("dlna", "DLNA 接收端已停止");
    }

    boolean isStarted() {
        return started;
    }

    private String loadUuid() {
        String saved = context.getSharedPreferences("shengqiong", Context.MODE_PRIVATE)
                .getString(PREF_UUID, "");
        if (saved != null && !saved.trim().isEmpty()) {
            return saved;
        }
        String generated = "uuid:" + UUID.randomUUID().toString();
        context.getSharedPreferences("shengqiong", Context.MODE_PRIVATE)
                .edit().putString(PREF_UUID, generated).apply();
        return generated;
    }

    private void notifyTransport() {
        Listener l = listener;
        if (l == null) {
            return;
        }
        l.onTransport(player.getState(), trackTitle, trackArtist, player.getDurationMs());
    }

    private void serveHttp() {
        while (started) {
            Socket client = null;
            try {
                client = serverSocket.accept();
            } catch (Throwable e) {
                if (started) {
                    Diag.log("dlna", "HTTP 接收失败: " + e.getMessage());
                }
                continue;
            }
            final Socket socket = client;
            Thread worker = new Thread(() -> handleHttp(socket), "dlna-http-client");
            worker.setDaemon(true);
            worker.start();
        }
    }

    private void handleHttp(Socket client) {
        try {
            client.setSoTimeout(10000);
            InputStream rawIn = client.getInputStream();
            BufferedInputStream in = new BufferedInputStream(rawIn);
            String head = readHead(in);
            if (head == null || head.isEmpty()) {
                return;
            }
            String[] lines = head.split("\r\n");
            String requestLine = lines[0];
            String[] parts = requestLine.split(" ");
            if (parts.length < 2) {
                return;
            }
            String method = parts[0].toUpperCase(Locale.ROOT);
            String path = parts[1];
            int query = path.indexOf('?');
            if (query >= 0) {
                path = path.substring(0, query);
            }
            Map<String, String> headers = new LinkedHashMap<>();
            int contentLength = 0;
            for (int i = 1; i < lines.length; i++) {
                int colon = lines[i].indexOf(':');
                if (colon <= 0) {
                    continue;
                }
                String key = lines[i].substring(0, colon).trim().toLowerCase(Locale.ROOT);
                String value = lines[i].substring(colon + 1).trim();
                headers.put(key, value);
                if ("content-length".equals(key)) {
                    try {
                        contentLength = Integer.parseInt(value);
                    } catch (Throwable ignored) {
                    }
                }
            }
            byte[] body = new byte[Math.min(Math.max(contentLength, 0), 65536)];
            int read = 0;
            while (read < body.length) {
                int n = in.read(body, read, body.length - read);
                if (n <= 0) {
                    break;
                }
                read += n;
            }
            String bodyText = new String(body, 0, read, "UTF-8");
            boolean headOnly = "HEAD".equals(method);

            if (path.equals("/dd.xml") || path.equals("/")) {
                descCount++;
                Diag.log("dlna", "设备描述请求 UA=" + headers.get("user-agent")
                        + "，来自 " + client.getInetAddress().getHostAddress());
                respond(client, 200, "OK", "text/xml; charset=\"utf-8\"",
                        descriptionXml(), headOnly);
                return;
            }
            if (path.equals("/AVTransport.xml")) {
                respond(client, 200, "OK", "text/xml; charset=\"utf-8\"",
                        AVT_SCPD, headOnly);
                return;
            }
            if (path.equals("/RenderingControl.xml")) {
                respond(client, 200, "OK", "text/xml; charset=\"utf-8\"",
                        RCS_SCPD, headOnly);
                return;
            }
            if (path.equals("/ConnectionManager.xml")) {
                respond(client, 200, "OK", "text/xml; charset=\"utf-8\"",
                        CMS_SCPD, headOnly);
                return;
            }
            if (path.startsWith("/event/") && ("SUBSCRIBE".equals(method)
                    || "UNSUBSCRIBE".equals(method))) {
                String sid = "uuid:" + UUID.randomUUID().toString();
                String extra = "SUBSCRIBE".equals(method)
                        ? "SID: " + sid + "\r\nTIMEOUT: Second-1800\r\n" : "";
                respond(client, 200, "OK", "text/xml; charset=\"utf-8\"", "", headOnly, extra);
                return;
            }
            String soapAction = headers.get("soapaction");
            String action = soapAction == null ? "" : soapAction.replace("\"", "");
            int hash = action.indexOf('#');
            if (hash >= 0) {
                action = action.substring(hash + 1);
            }
            if (action.isEmpty()) {
                action = soapActionOf(bodyText);
            }
            if (path.startsWith("/AVTransport/control") && "POST".equals(method)) {
                String reply = avTransport(action, bodyText);
                if (reply == null) {
                    respondFault(client, 401, "Invalid Action");
                } else {
                    respond(client, 200, "OK", "text/xml; charset=\"utf-8\"", reply, false);
                }
                return;
            }
            if (path.startsWith("/RenderingControl/control") && "POST".equals(method)) {
                String reply = renderingControl(action, bodyText);
                if (reply == null) {
                    respondFault(client, 401, "Invalid Action");
                } else {
                    respond(client, 200, "OK", "text/xml; charset=\"utf-8\"", reply, false);
                }
                return;
            }
            if (path.startsWith("/ConnectionManager/control") && "POST".equals(method)) {
                String reply = connectionManager(action);
                if (reply == null) {
                    respondFault(client, 401, "Invalid Action");
                } else {
                    respond(client, 200, "OK", "text/xml; charset=\"utf-8\"", reply, false);
                }
                return;
            }
            respond(client, 404, "Not Found", "text/plain", "not found", headOnly);
        } catch (Throwable e) {
            Diag.log("dlna", "处理请求失败: " + e.getMessage());
        } finally {
            try {
                client.close();
            } catch (Throwable ignored) {
            }
        }
    }

    private String descriptionXml() {
        StringBuilder sb = new StringBuilder(2048);
        sb.append("<?xml version=\"1.0\" encoding=\"utf-8\"?>\n");
        sb.append("<root xmlns=\"urn:schemas-upnp-org:device-1-0\"")
                .append(" xmlns:dlna=\"urn:schemas-dlna-org:device-1-0\">")
                .append("<specVersion><major>1</major><minor>0</minor></specVersion>")
                .append("<device>")
                .append("<deviceType>").append(DEVICE_TYPE).append("</deviceType>")
                .append("<friendlyName>").append(escapeXml(FRIENDLY_NAME)).append("</friendlyName>")
                .append("<manufacturer>XiangTou</manufacturer>")
                .append("<manufacturerURL>https://github.com/luowodeshijie/XiangTou</manufacturerURL>")
                .append("<modelDescription>HomePod DLNA audio renderer</modelDescription>")
                .append("<modelName>XiangTou DLNA</modelName>")
                .append("<modelNumber>1.7.0</modelNumber>")
                .append("<modelURL>https://github.com/luowodeshijie/XiangTou</modelURL>")
                .append("<serialNumber>").append(uuid.replace("uuid:", "")).append("</serialNumber>")
                .append("<UDN>").append(uuid).append("</UDN>")
                .append("<UPC>000000000000</UPC>")
                .append("<presentationURL>/</presentationURL>")
                .append("<dlna:X_DLNADOC>DMR-1.50</dlna:X_DLNADOC>")
                .append("<serviceList>");
        appendService(sb, AVT, "urn:upnp-org:serviceId:AVTransport", "/AVTransport.xml",
                "/AVTransport/control", "/event/AVTransport");
        appendService(sb, RCS, "urn:upnp-org:serviceId:RenderingControl", "/RenderingControl.xml",
                "/RenderingControl/control", "/event/RenderingControl");
        appendService(sb, CMS, "urn:upnp-org:serviceId:ConnectionManager", "/ConnectionManager.xml",
                "/ConnectionManager/control", "/event/ConnectionManager");
        sb.append("</serviceList></device></root>");
        return sb.toString();
    }

    private void appendService(StringBuilder sb, String type, String id, String scpd,
                               String control, String event) {
        sb.append("<service><serviceType>").append(type).append("</serviceType>")
                .append("<serviceId>").append(id).append("</serviceId>")
                .append("<SCPDURL>").append(scpd).append("</SCPDURL>")
                .append("<controlURL>").append(control).append("</controlURL>")
                .append("<eventSubURL>").append(event).append("</eventSubURL>")
                .append("</service>");
    }

    private void serveSsdp() {
        try {
            WifiManager wifi = (WifiManager) context.getApplicationContext()
                    .getSystemService(Context.WIFI_SERVICE);
            if (wifi != null) {
                multicastLock = wifi.createMulticastLock("xiangtou-dlna");
                multicastLock.setReferenceCounted(false);
                multicastLock.acquire();
            }
        } catch (Throwable e) {
            Diag.log("dlna", "获取多播锁失败: " + e.getMessage());
        }
        MulticastSocket socket = null;
        try {
            InetAddress group = InetAddress.getByName("239.255.255.250");
            socket = new MulticastSocket((java.net.SocketAddress) null);
            socket.setReuseAddress(true);
            socket.bind(new InetSocketAddress(1900));
            socket.setTimeToLive(4);
            List<NetworkInterface> ifaces = wifiInterfaces();
            StringBuilder joinedNames = new StringBuilder();
            int joined = 0;
            for (NetworkInterface iface : ifaces) {
                try {
                    socket.joinGroup(new InetSocketAddress(group, 1900), iface);
                    joined++;
                    if (joinedNames.length() > 0) {
                        joinedNames.append(',');
                    }
                    joinedNames.append(iface.getName());
                } catch (Throwable e) {
                    Diag.log("dlna", "加入组播失败 " + iface.getName() + ": " + e.getMessage());
                }
            }
            if (joined == 0) {
                try {
                    socket.joinGroup(group);
                    joined = 1;
                    joinedNames.append("default");
                } catch (Throwable e) {
                    Diag.log("dlna", "默认组播加入失败: " + e.getMessage());
                }
            }
            if (primaryIface != null) {
                try {
                    socket.setNetworkInterface(primaryIface);
                } catch (Throwable e) {
                    Diag.log("dlna", "设置组播出口失败: " + e.getMessage());
                }
            }
            socket.setSoTimeout(3000);
            multicastSocket = socket;
            Diag.log("dlna", "SSDP 已监听 1900，接口=" + joinedNames
                    + "，LOCATION=" + location);
            sendAlive();
            long lastAlive = SystemClock.elapsedRealtime();
            byte[] buffer = new byte[4096];
            while (started) {
                if (SystemClock.elapsedRealtime() - lastAlive > MAX_AGE_SECONDS * 1000L / 2L) {
                    sendAlive();
                    lastAlive = SystemClock.elapsedRealtime();
                }
                java.net.DatagramPacket packet = new java.net.DatagramPacket(buffer,
                        buffer.length);
                try {
                    socket.receive(packet);
                } catch (java.net.SocketTimeoutException timeout) {
                    continue;
                } catch (Throwable e) {
                    if (started) {
                        Diag.log("dlna", "SSDP 接收失败: " + e.getMessage());
                    }
                    continue;
                }
                String text = new String(packet.getData(), 0, packet.getLength(), "UTF-8");
                if (!text.regionMatches(true, 0, "M-SEARCH", 0, 8)) {
                    continue;
                }
                String st = headerOf(text, "ST");
                if (st == null) {
                    continue;
                }
                st = st.trim();
                searchCount++;
                if (searchCount <= 30) {
                    Diag.log("dlna", "收到搜索 ST=" + st + "，来自 "
                            + packet.getAddress().getHostAddress() + ":" + packet.getPort()
                            + "，MX=" + headerOf(text, "MX")
                            + "，MAN=" + headerOf(text, "MAN"));
                }
                if (matchesSearchTarget(st)) {
                    sendSearchResponse(socket, packet, st);
                }
            }
        } catch (Throwable e) {
            Diag.log("dlna", "SSDP 启动失败: " + e.getMessage());
        } finally {
            closeQuietly(socket);
        }
    }

    private boolean matchesSearchTarget(String st) {
        String value = normalizeTarget(st);
        if (value.isEmpty()) {
            return false;
        }
        String lower = value.toLowerCase(Locale.ROOT);
        return "ssdp:all".equals(lower)
                || "upnp:all".equals(lower)
                || "upnp:rootdevice".equals(lower)
                || DEVICE_TYPE.equalsIgnoreCase(value)
                || lower.startsWith("urn:schemas-upnp-org:device:mediarenderer:")
                || uuid.equalsIgnoreCase(value)
                || (uuid + "::" + DEVICE_TYPE).equalsIgnoreCase(value)
                || (uuid + "::upnp:rootdevice").equalsIgnoreCase(value)
                || AVT.equalsIgnoreCase(value)
                || RCS.equalsIgnoreCase(value)
                || CMS.equalsIgnoreCase(value);
    }

    private static String normalizeTarget(String st) {
        String value = st == null ? "" : st.trim();
        if (value.length() >= 2 && value.startsWith("\"") && value.endsWith("\"")) {
            value = value.substring(1, value.length() - 1).trim();
        }
        return value;
    }

    private void sendSearchResponse(MulticastSocket socket, java.net.DatagramPacket request,
                                    String st) {
        String value = normalizeTarget(st);
        String lower = value.toLowerCase(Locale.ROOT);
        List<String[]> targets = new ArrayList<>();
        if ("ssdp:all".equals(lower) || "upnp:all".equals(lower)) {
            targets.add(new String[]{"upnp:rootdevice", uuid + "::upnp:rootdevice"});
            targets.add(new String[]{uuid, uuid});
            targets.add(new String[]{DEVICE_TYPE, uuid + "::" + DEVICE_TYPE});
            targets.add(new String[]{AVT, uuid + "::" + AVT});
            targets.add(new String[]{RCS, uuid + "::" + RCS});
            targets.add(new String[]{CMS, uuid + "::" + CMS});
        } else if ("upnp:rootdevice".equals(lower)) {
            targets.add(new String[]{"upnp:rootdevice", uuid + "::upnp:rootdevice"});
        } else if (DEVICE_TYPE.equalsIgnoreCase(value)) {
            targets.add(new String[]{DEVICE_TYPE, uuid + "::" + DEVICE_TYPE});
        } else if (lower.startsWith("urn:schemas-upnp-org:device:mediarenderer:")) {
            targets.add(new String[]{value, uuid + "::" + value});
        } else if (AVT.equalsIgnoreCase(value) || RCS.equalsIgnoreCase(value)
                || CMS.equalsIgnoreCase(value)) {
            targets.add(new String[]{value, uuid + "::" + value});
        } else if (uuid.equalsIgnoreCase(value)) {
            targets.add(new String[]{uuid, uuid});
        }
        if (targets.isEmpty()) {
            return;
        }
        for (String[] target : targets) {
            StringBuilder sb = new StringBuilder();
            sb.append("HTTP/1.1 200 OK\r\n")
                    .append("CACHE-CONTROL: max-age=").append(MAX_AGE_SECONDS).append("\r\n")
                    .append("DATE: ").append(httpDate()).append("\r\n")
                    .append("EXT:\r\n")
                    .append("LOCATION: ").append(location).append("\r\n")
                    .append("SERVER: ").append(SERVER_HEADER).append("\r\n")
                    .append("ST: ").append(target[0]).append("\r\n")
                    .append("USN: ").append(target[1]).append("\r\n")
                    .append("BOOTID.UPNP.ORG: 1\r\n")
                    .append("CONFIGID.UPNP.ORG: 1337\r\n")
                    .append("\r\n");
            byte[] data = sb.toString().getBytes(java.nio.charset.Charset.forName("UTF-8"));
            try {
                socket.send(new java.net.DatagramPacket(data, data.length,
                        request.getAddress(), request.getPort()));
            } catch (Throwable e) {
                Diag.log("dlna", "SSDP 响应失败: " + e.getMessage());
            }
        }
        Diag.log("dlna", "响应 SSDP 搜索，ST=" + value + "，条数=" + targets.size());
    }

    private static String httpDate() {
        java.text.SimpleDateFormat format = new java.text.SimpleDateFormat(
                "EEE, dd MMM yyyy HH:mm:ss 'GMT'", Locale.US);
        format.setTimeZone(java.util.TimeZone.getTimeZone("GMT"));
        return format.format(new java.util.Date());
    }

    private void sendAlive() {
        sendNotify("ssdp:alive");
    }

    private void sendByeBye() {
        sendNotify("ssdp:byebye");
    }

    private void sendNotify(String nts) {
        MulticastSocket socket = multicastSocket;
        if (socket == null) {
            return;
        }
        List<String> targets = new ArrayList<>();
        targets.add("upnp:rootdevice");
        targets.add(DEVICE_TYPE);
        targets.add(uuid);
        targets.add(AVT);
        targets.add(RCS);
        targets.add(CMS);
        InetAddress group;
        try {
            group = InetAddress.getByName("239.255.255.250");
        } catch (Throwable e) {
            return;
        }
        for (String nt : targets) {
            String usn = nt.equals(uuid) ? uuid : uuid + "::" + nt;
            StringBuilder sb = new StringBuilder();
            sb.append("NOTIFY * HTTP/1.1\r\n")
                    .append("HOST: 239.255.255.250:1900\r\n");
            if ("ssdp:alive".equals(nts)) {
                sb.append("CACHE-CONTROL: max-age=").append(MAX_AGE_SECONDS).append("\r\n")
                        .append("LOCATION: ").append(location).append("\r\n")
                        .append("SERVER: ").append(SERVER_HEADER).append("\r\n");
            }
            sb.append("NT: ").append(nt).append("\r\n")
                    .append("NTS: ").append(nts).append("\r\n")
                    .append("USN: ").append(usn).append("\r\n")
                    .append("\r\n");
            byte[] data = sb.toString().getBytes(java.nio.charset.Charset.forName("UTF-8"));
            try {
                socket.send(new java.net.DatagramPacket(data, data.length, group, 1900));
            } catch (Throwable ignored) {
            }
        }
    }

    private String avTransport(String action, String body) {
        if ("SetAVTransportURI".equals(action)
                || "SetNextAVTransportURI".equals(action)) {
            String uri = argument(body, "CurrentURI");
            String meta = unescape(argument(body, "CurrentURIMetaData"));
            if (uri == null || uri.trim().isEmpty()) {
                return null;
            }
            TrackMeta track = parseMetadata(meta);
            currentUri = uri.trim();
            currentMeta = meta == null ? "" : meta;
            trackTitle = track.title;
            trackArtist = track.artist;
            trackAlbum = track.album;
            trackArtwork = track.artwork;
            Map<String, String> headers = new LinkedHashMap<>();
            headers.put("User-Agent", "Android/10 XiangTou/1.7.0");
            headers.put("Accept", "*/*");
            if (!track.artwork.isEmpty()) {
                headers.put("Icy-MetaData", "0");
            }
            Diag.log("dlna", "收到投送地址: " + trimForLog(currentUri)
                    + "，标题=" + trackTitle);
            player.setSource(currentUri, headers, track.durationMs);
            notifyTransport();
            return emptyResponse(action);
        }
        if ("Play".equals(action)) {
            player.play();
            notifyTransport();
            return emptyResponse(action);
        }
        if ("Pause".equals(action)) {
            player.pause();
            notifyTransport();
            return emptyResponse(action);
        }
        if ("Stop".equals(action)) {
            player.clearSource();
            notifyTransport();
            return emptyResponse(action);
        }
        if ("Seek".equals(action)) {
            String unit = argument(body, "Unit");
            String target = argument(body, "Target");
            player.seekTo(parseTime(target, unit));
            notifyTransport();
            return emptyResponse(action);
        }
        if ("GetTransportInfo".equals(action)) {
            return response(action,
                    tag("CurrentTransportState", player.getState())
                            + tag("CurrentTransportStatus", "OK")
                            + tag("CurrentSpeed", "1"));
        }
        if ("GetPositionInfo".equals(action)) {
            String time = formatTime(player.getPositionMs());
            String duration = formatTime(player.getDurationMs());
            return response(action,
                    tag("Track", player.hasSource() ? "1" : "0")
                            + tag("TrackDuration", duration)
                            + tag("TrackMetaData", escapeXml(currentMeta))
                            + tag("TrackURI", escapeXml(currentUri))
                            + tag("RelTime", time)
                            + tag("AbsTime", time)
                            + tag("RelCount", "2147483647")
                            + tag("AbsCount", "2147483647"));
        }
        if ("GetMediaInfo".equals(action)) {
            String duration = formatTime(player.getDurationMs());
            return response(action,
                    tag("NrTracks", player.hasSource() ? "1" : "0")
                            + tag("MediaDuration", duration)
                            + tag("CurrentURI", escapeXml(currentUri))
                            + tag("CurrentURIMetaData", escapeXml(currentMeta))
                            + tag("NextURI", "")
                            + tag("NextURIMetaData", "")
                            + tag("PlayMedium", "NONE")
                            + tag("RecordMedium", "NOT_IMPLEMENTED")
                            + tag("WriteStatus", "NOT_IMPLEMENTED"));
        }
        if ("GetTransportSettings".equals(action)) {
            return response(action, tag("PlayMode", "NORMAL")
                    + tag("RecMode", "NOT_IMPLEMENTED"));
        }
        if ("GetCurrentTransportActions".equals(action)) {
            String actions = player.getState().equals(DlnaPlayer.STATE_STOPPED)
                    ? "Play,Stop,Seek" : "Play,Pause,Stop,Seek";
            return response(action, tag("Actions", actions));
        }
        if ("GetDeviceCapabilities".equals(action)) {
            return response(action,
                    tag("PlayMedia", "NONE")
                            + tag("RecMedia", "NOT_IMPLEMENTED")
                            + tag("RecQualityModes", "NOT_IMPLEMENTED"));
        }
        if ("SetPlayMode".equals(action) || "SetNextAVTransportURI".equals(action)
                || "Next".equals(action) || "Previous".equals(action)
                || "SetRecordQualityMode".equals(action)
                || "Record".equals(action)) {
            return emptyResponse(action);
        }
        if ("GetDRMState".equals(action)) {
            return response(action, tag("CurrentDRMState", "OK"));
        }
        if ("GetStateVariables".equals(action)) {
            return response(action, tag("StateVariableValuePairs", ""));
        }
        if ("SetStateVariables".equals(action)) {
            return response(action, tag("StateVariableValuePairs", ""));
        }
        return null;
    }

    private String renderingControl(String action, String body) {
        if ("GetVolume".equals(action)) {
            int volume = 50;
            Listener l = listener;
            if (l != null) {
                volume = l.getVolume();
            }
            return response(action, tag("CurrentVolume", String.valueOf(volume)));
        }
        if ("SetVolume".equals(action)) {
            String desired = argument(body, "DesiredVolume");
            int volume = 50;
            try {
                volume = Integer.parseInt(desired == null ? "50" : desired.trim());
            } catch (Throwable ignored) {
            }
            Listener l = listener;
            if (l != null) {
                l.setVolume(Math.max(0, Math.min(100, volume)));
            }
            return emptyResponse(action);
        }
        if ("GetMute".equals(action)) {
            return response(action, tag("CurrentMute", "0"));
        }
        if ("SetMute".equals(action)) {
            return emptyResponse(action);
        }
        if ("ListPresets".equals(action)) {
            return response(action, tag("CurrentPresetNameList", "FactoryDefaults"));
        }
        if ("SelectPreset".equals(action)) {
            return emptyResponse(action);
        }
        return null;
    }

    private String connectionManager(String action) {
        if ("GetProtocolInfo".equals(action)) {
            return response(action,
                    tag("Source", "")
                            + tag("Sink", protocolSinkList()));
        }
        if ("GetCurrentConnectionIDs".equals(action)) {
            return response(action, tag("ConnectionIDs", "0"));
        }
        if ("GetCurrentConnectionInfo".equals(action)) {
            return response(action,
                    tag("RcsID", "0")
                            + tag("AVTransportID", "0")
                            + tag("ProtocolInfo", "")
                            + tag("PeerConnectionManager", "")
                            + tag("PeerConnectionID", "-1")
                            + tag("Direction", "Input")
                            + tag("Status", "OK"));
        }
        return null;
    }

    private static String protocolSinkList() {
        StringBuilder sb = new StringBuilder();
        String[] types = {"audio/mpeg", "audio/mp3", "audio/mp4", "audio/aac",
                "audio/x-aac", "audio/flac", "audio/x-flac", "audio/wav",
                "audio/x-wav", "audio/L16", "audio/ogg"};
        for (String type : types) {
            if (sb.length() > 0) {
                sb.append(',');
            }
            sb.append("http-get:*:").append(type).append(":*");
        }
        return sb.toString();
    }

    private String response(String action, String inner) {
        StringBuilder sb = new StringBuilder(1024);
        sb.append("<?xml version=\"1.0\" encoding=\"utf-8\"?>")
                .append("<s:Envelope s:encodingStyle=\"http://schemas.xmlsoap.org/soap/encoding/\"")
                .append(" xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\">")
                .append("<s:Body><u:").append(action).append("Response")
                .append(" xmlns:u=\"").append(serviceFor(action)).append("\">")
                .append(inner)
                .append("</u:").append(action).append("Response></s:Body></s:Envelope>");
        return sb.toString();
    }

    private String emptyResponse(String action) {
        return response(action, "");
    }

    private String serviceFor(String action) {
        if (action.startsWith("GetVolume") || action.startsWith("SetVolume")
                || action.startsWith("GetMute") || action.startsWith("SetMute")
                || action.contains("Preset")) {
            return RCS;
        }
        if (action.startsWith("GetProtocolInfo")
                || action.startsWith("GetCurrentConnection")) {
            return CMS;
        }
        return AVT;
    }

    private static String tag(String name, String value) {
        return "<" + name + ">" + (value == null ? "" : escapeXml(value))
                + "</" + name + ">";
    }

    private static String escapeXml(String value) {
        if (value == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder(value.length() + 16);
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '&':
                    sb.append("&amp;");
                    break;
                case '<':
                    sb.append("&lt;");
                    break;
                case '>':
                    sb.append("&gt;");
                    break;
                case '"':
                    sb.append("&quot;");
                    break;
                case '\'':
                    sb.append("&#39;");
                    break;
                default:
                    sb.append(c);
                    break;
            }
        }
        return sb.toString();
    }

    private static String unescape(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("&lt;", "<").replace("&gt;", ">")
                .replace("&quot;", "\"").replace("&#39;", "'")
                .replace("&apos;", "'").replace("&amp;", "&");
    }

    private static final class TrackMeta {
        String title = "";
        String artist = "";
        String album = "";
        String artwork = "";
        long durationMs;
    }

    private static TrackMeta parseMetadata(String didl) {
        TrackMeta meta = new TrackMeta();
        if (didl == null || didl.trim().isEmpty()) {
            return meta;
        }
        meta.title = textOf(didl, "dc:title");
        meta.artist = textOf(didl, "upnp:artist");
        if (meta.artist.isEmpty()) {
            meta.artist = textOf(didl, "dc:creator");
        }
        meta.album = textOf(didl, "upnp:album");
        meta.artwork = textOf(didl, "upnp:albumArtURI");
        Matcher m = Pattern.compile("(?is)duration\\s*=\\s*\"([^\"]+)\"").matcher(didl);
        if (m.find()) {
            meta.durationMs = parseTime(m.group(1), "REL_TIME");
        }
        if (meta.title.isEmpty()) {
            meta.title = "";
        }
        return meta;
    }

    private static String textOf(String xml, String tagName) {
        if (xml == null || xml.isEmpty()) {
            return "";
        }
        String local = tagName;
        int colon = local.indexOf(':');
        if (colon >= 0) {
            local = local.substring(colon + 1);
        }
        String regex = "(?is)<(?:[\\w.-]+:)?" + Pattern.quote(local)
                + "(?:\\s[^>]*)?>(.*?)</(?:[\\w.-]+:)?" + Pattern.quote(local) + ">";
        Matcher m = Pattern.compile(regex).matcher(xml);
        String value = "";
        if (m.find()) {
            value = m.group(1);
        }
        return unescape(unescape(value)).trim();
    }

    private static String argument(String body, String name) {
        String regex = "(?is)<(?:[\\w.-]+:)?" + Pattern.quote(name)
                + "(?:\\s[^>]*)?>(.*?)</(?:[\\w.-]+:)?" + Pattern.quote(name) + ">";
        Matcher m = Pattern.compile(regex).matcher(body == null ? "" : body);
        if (m.find()) {
            return m.group(1).trim();
        }
        return null;
    }

    private static String soapActionOf(String body) {
        Matcher m = Pattern.compile("(?is)<(?:[\\w.-]+:)?Body[^>]*>\\s*<(?:[\\w.-]+:)?([\\w.-]+)")
                .matcher(body == null ? "" : body);
        if (m.find()) {
            return m.group(1);
        }
        return "";
    }

    private static long parseTime(String value, String unit) {
        if (value == null) {
            return 0L;
        }
        String text = value.trim();
        try {
            if ("REL_TIME".equals(unit) || "ABS_TIME".equals(unit) || unit == null
                    || text.indexOf(':') >= 0) {
                String[] parts = text.split(":");
                if (parts.length == 3) {
                    long hours = Long.parseLong(parts[0].trim());
                    long minutes = Long.parseLong(parts[1].trim());
                    double seconds = Double.parseDouble(parts[2].trim());
                    return hours * 3600000L + minutes * 60000L + (long) (seconds * 1000);
                }
                if (parts.length == 2) {
                    long minutes = Long.parseLong(parts[0].trim());
                    double seconds = Double.parseDouble(parts[1].trim());
                    return minutes * 60000L + (long) (seconds * 1000);
                }
                return (long) (Double.parseDouble(text) * 1000);
            }
            long frames = Long.parseLong(text);
            return frames * 1000L / 30L;
        } catch (Throwable ignored) {
            return 0L;
        }
    }

    private static String formatTime(long ms) {
        long total = Math.max(0L, ms) / 1000L;
        return String.format(Locale.US, "%d:%02d:%02d",
                total / 3600L, (total % 3600L) / 60L, total % 60L);
    }

    private static String trimForLog(String uri) {
        if (uri == null) {
            return "";
        }
        int query = uri.indexOf('?');
        String base = query > 0 ? uri.substring(0, query) : uri;
        return base.length() > 120 ? base.substring(0, 120) + "…" : base;
    }

    private static String headerOf(String text, String name) {
        String[] lines = text.split("\r\n");
        for (String line : lines) {
            int colon = line.indexOf(':');
            if (colon > 0 && line.substring(0, colon).trim().equalsIgnoreCase(name)) {
                return line.substring(colon + 1).trim();
            }
        }
        return null;
    }

    private static String readHead(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream(512);
        int value;
        while ((value = in.read()) >= 0) {
            out.write(value);
            byte[] data = out.toByteArray();
            int size = data.length;
            if (size >= 2 && data[size - 1] == '\n' && data[size - 2] == '\n') {
                break;
            }
            if (size >= 4 && data[size - 1] == '\n' && data[size - 2] == '\r'
                    && data[size - 3] == '\n' && data[size - 4] == '\r') {
                break;
            }
            if (size > 8192) {
                break;
            }
        }
        if (out.size() == 0) {
            return null;
        }
        String text = new String(out.toByteArray(), "UTF-8");
        int crlf = text.indexOf("\r\n\r\n");
        if (crlf >= 0) {
            return text.substring(0, crlf);
        }
        int lf = text.indexOf("\n\n");
        if (lf >= 0) {
            return text.substring(0, lf);
        }
        return text.trim();
    }

    private static void respond(Socket client, int code, String reason, String contentType,
                                String body, boolean headOnly) throws IOException {
        respond(client, code, reason, contentType, body, headOnly, "");
    }

    private static void respond(Socket client, int code, String reason, String contentType,
                                String body, boolean headOnly, String extraHeaders)
            throws IOException {
        byte[] payload = body == null ? new byte[0]
                : body.getBytes(java.nio.charset.Charset.forName("UTF-8"));
        StringBuilder sb = new StringBuilder();
        sb.append("HTTP/1.1 ").append(code).append(' ').append(reason).append("\r\n")
                .append("Content-Type: ").append(contentType).append("\r\n")
                .append("Content-Length: ").append(payload.length).append("\r\n")
                .append("Connection: close\r\n")
                .append("Server: ").append(SERVER_HEADER).append("\r\n")
                .append("EXT:\r\n");
        if (extraHeaders != null && !extraHeaders.isEmpty()) {
            sb.append(extraHeaders);
        }
        sb.append("\r\n");
        OutputStream out = client.getOutputStream();
        out.write(sb.toString().getBytes("UTF-8"));
        if (!headOnly && payload.length > 0) {
            out.write(payload);
        }
        out.flush();
    }

    private static void respondFault(Socket client, int errorCode, String description)
            throws IOException {
        String body = "<?xml version=\"1.0\" encoding=\"utf-8\"?>"
                + "<s:Envelope s:encodingStyle=\"http://schemas.xmlsoap.org/soap/encoding/\""
                + " xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\">"
                + "<s:Body><s:Fault><faultcode>s:Client</faultcode>"
                + "<faultstring>UPnPError</faultstring><detail>"
                + "<UPnPError xmlns=\"urn:schemas-upnp-org:control-1-0\">"
                + "<errorCode>" + errorCode + "</errorCode>"
                + "<errorDescription>" + description + "</errorDescription>"
                + "</UPnPError></detail></s:Fault></s:Body></s:Envelope>";
        respond(client, 500, "Internal Server Error",
                "text/xml; charset=\"utf-8\"", body, false);
    }

    private static void closeQuietly(java.io.Closeable closeable) {
        if (closeable == null) {
            return;
        }
        try {
            closeable.close();
        } catch (Throwable ignored) {
        }
    }

    private static final class LocalLink {
        NetworkInterface iface;
        String ip;
    }

    private LocalLink resolveLocalLink() {
        LocalLink link = new LocalLink();
        try {
            ConnectivityManager manager = (ConnectivityManager) context
                    .getSystemService(Context.CONNECTIVITY_SERVICE);
            if (manager != null) {
                int bestScore = -1;
                String bestName = null;
                for (Network network : manager.getAllNetworks()) {
                    NetworkCapabilities caps = manager.getNetworkCapabilities(network);
                    if (caps == null) {
                        continue;
                    }
                    int score = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ? 3
                            : caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) ? 2 : -1;
                    if (score < 0) {
                        continue;
                    }
                    LinkProperties properties = manager.getLinkProperties(network);
                    if (properties == null) {
                        continue;
                    }
                    String ip = firstIpv4(properties);
                    if (ip == null) {
                        continue;
                    }
                    if (score > bestScore) {
                        bestScore = score;
                        bestName = properties.getInterfaceName();
                        link.ip = ip;
                    }
                }
                if (bestName != null) {
                    link.iface = NetworkInterface.getByName(bestName);
                }
            }
        } catch (Throwable ignored) {
        }
        if (link.iface == null) {
            link.iface = pickInterface();
        }
        if (link.ip == null) {
            link.ip = findLocalIp(link.iface);
        }
        return link;
    }

    private List<NetworkInterface> wifiInterfaces() {
        List<NetworkInterface> result = new ArrayList<>();
        try {
            ConnectivityManager manager = (ConnectivityManager) context
                    .getSystemService(Context.CONNECTIVITY_SERVICE);
            if (manager != null) {
                for (Network network : manager.getAllNetworks()) {
                    NetworkCapabilities caps = manager.getNetworkCapabilities(network);
                    if (caps == null) {
                        continue;
                    }
                    if (!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                            && !caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) {
                        continue;
                    }
                    LinkProperties properties = manager.getLinkProperties(network);
                    if (properties == null || firstIpv4(properties) == null) {
                        continue;
                    }
                    NetworkInterface iface = NetworkInterface
                            .getByName(properties.getInterfaceName());
                    if (iface != null && !result.contains(iface)) {
                        result.add(iface);
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        if (result.isEmpty()) {
            NetworkInterface fallback = primaryIface != null ? primaryIface : pickInterface();
            if (fallback != null) {
                result.add(fallback);
            }
        }
        return result;
    }

    private static String firstIpv4(LinkProperties properties) {
        for (LinkAddress address : properties.getLinkAddresses()) {
            InetAddress value = address.getAddress();
            if (value instanceof Inet4Address && !value.isLoopbackAddress()
                    && !value.isLinkLocalAddress()) {
                return value.getHostAddress();
            }
        }
        return null;
    }

    private static String findLocalIp(NetworkInterface iface) {
        if (iface == null) {
            return "127.0.0.1";
        }
        Enumeration<InetAddress> addresses = iface.getInetAddresses();
        while (addresses.hasMoreElements()) {
            InetAddress address = addresses.nextElement();
            if (address instanceof Inet4Address && !address.isLoopbackAddress()
                    && !address.isLinkLocalAddress()) {
                return address.getHostAddress();
            }
        }
        return "127.0.0.1";
    }

    private static String findLocalIp() {
        NetworkInterface iface = pickInterface();
        if (iface == null) {
            return "127.0.0.1";
        }
        Enumeration<InetAddress> addresses = iface.getInetAddresses();
        while (addresses.hasMoreElements()) {
            InetAddress address = addresses.nextElement();
            if (address instanceof Inet4Address && !address.isLoopbackAddress()) {
                return address.getHostAddress();
            }
        }
        return "127.0.0.1";
    }

    private static NetworkInterface pickInterface() {
        try {
            Enumeration<NetworkInterface> all = NetworkInterface.getNetworkInterfaces();
            NetworkInterface fallback = null;
            while (all.hasMoreElements()) {
                NetworkInterface iface = all.nextElement();
                if (iface == null || !iface.isUp() || iface.isLoopback()) {
                    continue;
                }
                String name = iface.getName();
                boolean wireless = name != null
                        && (name.startsWith("wlan") || name.startsWith("ap")
                        || name.startsWith("eth") || name.startsWith("en"));
                Enumeration<InetAddress> addresses = iface.getInetAddresses();
                boolean hasIpv4 = false;
                while (addresses.hasMoreElements()) {
                    InetAddress address = addresses.nextElement();
                    if (address instanceof Inet4Address && !address.isLoopbackAddress()) {
                        hasIpv4 = true;
                        break;
                    }
                }
                if (!hasIpv4) {
                    continue;
                }
                if (wireless) {
                    return iface;
                }
                if (fallback == null) {
                    fallback = iface;
                }
            }
            return fallback;
        } catch (Throwable ignored) {
            return null;
        }
    }


    private static final String AVT_SCPD = buildAvtScpd();
    private static final String RCS_SCPD = buildRcsScpd();
    private static final String CMS_SCPD = buildCmsScpd();

    private static String buildAvtScpd() {
        String in = "in";
        StringBuilder sb = new StringBuilder(4096);
        sb.append(scpdHead());
        sb.append("<actionList>");
        sb.append(action("SetAVTransportURI",
                arg("InstanceID", in, "A_ARG_TYPE_InstanceID"),
                arg("CurrentURI", in, "AVTransportURI"),
                arg("CurrentURIMetaData", in, "AVTransportURIMetaData")));
        sb.append(action("SetNextAVTransportURI",
                arg("InstanceID", in, "A_ARG_TYPE_InstanceID"),
                arg("NextURI", in, "NextAVTransportURI"),
                arg("NextURIMetaData", in, "NextAVTransportURIMetaData")));
        sb.append(action("GetMediaInfo",
                arg("InstanceID", in, "A_ARG_TYPE_InstanceID"),
                out("NrTracks", "NumberOfTracks"),
                out("MediaDuration", "CurrentMediaDuration"),
                out("CurrentURI", "AVTransportURI"),
                out("CurrentURIMetaData", "AVTransportURIMetaData"),
                out("NextURI", "NextAVTransportURI"),
                out("NextURIMetaData", "NextAVTransportURIMetaData"),
                out("PlayMedium", "PlaybackStorageMedium"),
                out("RecordMedium", "RecordStorageMedium"),
                out("WriteStatus", "RecordMediumWriteStatus")));
        sb.append(action("GetTransportInfo",
                arg("InstanceID", in, "A_ARG_TYPE_InstanceID"),
                out("CurrentTransportState", "TransportState"),
                out("CurrentTransportStatus", "TransportStatus"),
                out("CurrentSpeed", "TransportPlaySpeed")));
        sb.append(action("GetPositionInfo",
                arg("InstanceID", in, "A_ARG_TYPE_InstanceID"),
                out("Track", "CurrentTrack"),
                out("TrackDuration", "CurrentTrackDuration"),
                out("TrackMetaData", "CurrentTrackMetaData"),
                out("TrackURI", "CurrentTrackURI"),
                out("RelTime", "RelativeTimePosition"),
                out("AbsTime", "AbsoluteTimePosition"),
                out("RelCount", "RelativeCounterPosition"),
                out("AbsCount", "AbsoluteCounterPosition")));
        sb.append(action("GetDeviceCapabilities",
                arg("InstanceID", in, "A_ARG_TYPE_InstanceID"),
                out("PlayMedia", "PossiblePlaybackStorageMedia"),
                out("RecMedia", "PossibleRecordStorageMedia"),
                out("RecQualityModes", "PossibleRecordQualityModes")));
        sb.append(action("GetTransportSettings",
                arg("InstanceID", in, "A_ARG_TYPE_InstanceID"),
                out("PlayMode", "CurrentPlayMode"),
                out("RecQualityMode", "CurrentRecordQualityMode")));
        sb.append(action("Stop", arg("InstanceID", in, "A_ARG_TYPE_InstanceID")));
        sb.append(action("Play",
                arg("InstanceID", in, "A_ARG_TYPE_InstanceID"),
                arg("Speed", in, "TransportPlaySpeed")));
        sb.append(action("Pause", arg("InstanceID", in, "A_ARG_TYPE_InstanceID")));
        sb.append(action("Seek",
                arg("InstanceID", in, "A_ARG_TYPE_InstanceID"),
                arg("Unit", in, "A_ARG_TYPE_SeekMode"),
                arg("Target", in, "A_ARG_TYPE_SeekTarget")));
        sb.append(action("Next", arg("InstanceID", in, "A_ARG_TYPE_InstanceID")));
        sb.append(action("Previous", arg("InstanceID", in, "A_ARG_TYPE_InstanceID")));
        sb.append(action("SetPlayMode",
                arg("InstanceID", in, "A_ARG_TYPE_InstanceID"),
                arg("NewPlayMode", in, "CurrentPlayMode")));
        sb.append(action("GetCurrentTransportActions",
                arg("InstanceID", in, "A_ARG_TYPE_InstanceID"),
                out("Actions", "CurrentTransportActions")));
        sb.append("</actionList><serviceStateTable>");
        sb.append(variableRange("A_ARG_TYPE_InstanceID", "ui4", "0", "4294967295"));
        sb.append(variable("A_ARG_TYPE_SeekMode", "string", "REL_TIME,ABS_TIME"));
        sb.append(variable("A_ARG_TYPE_SeekTarget", "string", null));
        sb.append(variable("TransportState", "string",
                "STOPPED,PLAYING,PAUSED_PLAYBACK,TRANSITIONING"));
        sb.append(variable("TransportStatus", "string", "OK,ERROR_OCCURRED"));
        sb.append(variable("TransportPlaySpeed", "string", "1"));
        sb.append(variableRange("NumberOfTracks", "ui4", "0", "1"));
        sb.append(variableRange("CurrentTrack", "ui4", "0", "1"));
        sb.append(variable("CurrentMediaDuration", "string", null));
        sb.append(variable("CurrentTrackDuration", "string", null));
        sb.append(variable("CurrentTrackMetaData", "string", null));
        sb.append(variable("CurrentTrackURI", "string", null));
        sb.append(variable("AVTransportURI", "string", null));
        sb.append(variable("AVTransportURIMetaData", "string", null));
        sb.append(variable("NextAVTransportURI", "string", null));
        sb.append(variable("NextAVTransportURIMetaData", "string", null));
        sb.append(variable("RelativeTimePosition", "string", null));
        sb.append(variable("AbsoluteTimePosition", "string", null));
        sb.append(variable("RelativeCounterPosition", "i4", null));
        sb.append(variable("AbsoluteCounterPosition", "i4", null));
        sb.append(variable("CurrentTransportActions", "string", null));
        sb.append(variable("LastChange", "string", null));
        sb.append(variable("PlaybackStorageMedium", "string", "NONE,NETWORK"));
        sb.append(variable("RecordStorageMedium", "string", "NOT_IMPLEMENTED"));
        sb.append(variable("PossiblePlaybackStorageMedia", "string", null));
        sb.append(variable("PossibleRecordStorageMedia", "string", null));
        sb.append(variable("CurrentPlayMode", "string", "NORMAL"));
        sb.append(variable("RecordMediumWriteStatus", "string", "NOT_IMPLEMENTED"));
        sb.append(variable("CurrentRecordQualityMode", "string", "NOT_IMPLEMENTED"));
        sb.append(variable("PossibleRecordQualityModes", "string", null));
        sb.append("</serviceStateTable></scpd>");
        return sb.toString();
    }

    private static String buildRcsScpd() {
        String in = "in";
        StringBuilder sb = new StringBuilder(2048);
        sb.append(scpdHead());
        sb.append("<actionList>");
        sb.append(action("ListPresets",
                arg("InstanceID", in, "A_ARG_TYPE_InstanceID"),
                out("CurrentPresetNameList", "PresetNameList")));
        sb.append(action("SelectPreset",
                arg("InstanceID", in, "A_ARG_TYPE_InstanceID"),
                arg("PresetName", in, "A_ARG_TYPE_PresetName")));
        sb.append(action("GetMute",
                arg("InstanceID", in, "A_ARG_TYPE_InstanceID"),
                arg("Channel", in, "A_ARG_TYPE_Channel"),
                out("CurrentMute", "Mute")));
        sb.append(action("SetMute",
                arg("InstanceID", in, "A_ARG_TYPE_InstanceID"),
                arg("Channel", in, "A_ARG_TYPE_Channel"),
                arg("DesiredMute", in, "Mute")));
        sb.append(action("GetVolume",
                arg("InstanceID", in, "A_ARG_TYPE_InstanceID"),
                arg("Channel", in, "A_ARG_TYPE_Channel"),
                out("CurrentVolume", "Volume")));
        sb.append(action("SetVolume",
                arg("InstanceID", in, "A_ARG_TYPE_InstanceID"),
                arg("Channel", in, "A_ARG_TYPE_Channel"),
                arg("DesiredVolume", in, "Volume")));
        sb.append("</actionList><serviceStateTable>");
        sb.append(variableRange("A_ARG_TYPE_InstanceID", "ui4", "0", "4294967295"));
        sb.append(variable("A_ARG_TYPE_Channel", "string", "Master"));
        sb.append(variable("A_ARG_TYPE_PresetName", "string", "FactoryDefaults"));
        sb.append(variable("PresetNameList", "string", null));
        sb.append(variableRange("Volume", "ui2", "0", "100"));
        sb.append(variable("Mute", "boolean", "0,1"));
        sb.append(variable("LastChange", "string", null));
        sb.append("</serviceStateTable></scpd>");
        return sb.toString();
    }

    private static String buildCmsScpd() {
        String in = "in";
        StringBuilder sb = new StringBuilder(1024);
        sb.append(scpdHead());
        sb.append("<actionList>");
        sb.append(action("GetProtocolInfo",
                out("Source", "SourceProtocolInfo"),
                out("Sink", "SinkProtocolInfo")));
        sb.append(action("GetCurrentConnectionIDs",
                out("ConnectionIDs", "CurrentConnectionIDs")));
        sb.append(action("GetCurrentConnectionInfo",
                arg("ConnectionID", in, "A_ARG_TYPE_ConnectionID"),
                out("RcsID", "A_ARG_TYPE_RcsID"),
                out("AVTransportID", "A_ARG_TYPE_AVTransportID"),
                out("ProtocolInfo", "A_ARG_TYPE_ProtocolInfo"),
                out("PeerConnectionManager", "A_ARG_TYPE_ConnectionManager"),
                out("PeerConnectionID", "A_ARG_TYPE_ConnectionID"),
                out("Direction", "A_ARG_TYPE_Direction"),
                out("Status", "A_ARG_TYPE_ConnectionStatus")));
        sb.append("</actionList><serviceStateTable>");
        sb.append(variable("SourceProtocolInfo", "string", null));
        sb.append(variable("SinkProtocolInfo", "string", null));
        sb.append(variable("CurrentConnectionIDs", "string", null));
        sb.append(variable("A_ARG_TYPE_ConnectionStatus", "string",
                "OK,ContentFormatMismatch,InsufficientBandwidth,UnreliableChannel,Unknown"));
        sb.append(variable("A_ARG_TYPE_ConnectionManager", "string", null));
        sb.append(variable("A_ARG_TYPE_Direction", "string", "Input,Output"));
        sb.append(variable("A_ARG_TYPE_ProtocolInfo", "string", null));
        sb.append(variable("A_ARG_TYPE_ConnectionID", "i4", null));
        sb.append(variable("A_ARG_TYPE_AVTransportID", "i4", null));
        sb.append(variable("A_ARG_TYPE_RcsID", "i4", null));
        sb.append("</serviceStateTable></scpd>");
        return sb.toString();
    }

    private static String scpdHead() {
        return "<?xml version=\"1.0\" encoding=\"utf-8\"?>"
                + "<scpd xmlns=\"urn:schemas-upnp-org:service-1-0\">"
                + "<specVersion><major>1</major><minor>0</minor></specVersion>";
    }

    private static String action(String name, String... arguments) {
        StringBuilder sb = new StringBuilder();
        sb.append("<action><name>").append(name).append("</name><argumentList>");
        for (String argument : arguments) {
            sb.append(argument);
        }
        sb.append("</argumentList></action>");
        return sb.toString();
    }

    private static String arg(String name, String direction, String stateVariable) {
        return "<argument><name>" + name + "</name><direction>" + direction
                + "</direction><relatedStateVariable>" + stateVariable
                + "</relatedStateVariable></argument>";
    }

    private static String out(String name, String stateVariable) {
        return arg(name, "out", stateVariable);
    }

    private static String variableRange(String name, String type, String minimum,
                                        String maximum) {
        return "<stateVariable sendEvents=\"no\"><name>" + name + "</name><dataType>" + type
                + "</dataType><allowedValueRange><minimum>" + minimum + "</minimum><maximum>"
                + maximum + "</maximum></allowedValueRange></stateVariable>";
    }

    private static String variable(String name, String type, String allowed) {
        StringBuilder sb = new StringBuilder();
        sb.append("<stateVariable sendEvents=\"no\"><name>").append(name)
                .append("</name><dataType>").append(type).append("</dataType>");
        if (allowed != null && !allowed.isEmpty()) {
            sb.append("<allowedValueList>");
            for (String value : allowed.split(",")) {
                sb.append("<allowedValue>").append(value).append("</allowedValue>");
            }
            sb.append("</allowedValueList>");
        }
        sb.append("</stateVariable>");
        return sb.toString();
    }
}
