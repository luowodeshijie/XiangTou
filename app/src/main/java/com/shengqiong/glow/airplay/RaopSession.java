package com.shengqiong.glow.airplay;

import android.util.Base64;

import com.shengqiong.glow.Diag;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.Socket;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.PublicKey;
import java.security.SecureRandom;
import java.security.spec.RSAPublicKeySpec;
import java.util.Collections;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;

public final class RaopSession {

    public static final int SAMPLE_RATE = 44100;
    public static final int CHANNELS = 2;
    public static final int FRAME_LEN = 352;
    public static final int BYTES_PER_FRAME = 4;

    private static final String UA_ITUNES =
            "iTunes/11.3.1 (Macintosh; OS X 10.9.4) AppleWebKit/537.77.4";
    private static final String UA_AIRPLAY = "AirPlay/550.10";

    private static final String AIRPORT_RSA_MODULUS =
            "59dE8qLieItsH1WgjrcFRKj6eUWqi+bGLOX1HL3U3GhC/j0Qg90u3sG/1CUtwC5vOYvfDmFI6oSFXi5ELabWJmT2dKHzBJKa3k9ok+8t9ucRqMd6DZHJ2YCCLlDRKSKv6kDqnw4UwPdpOMXziC/AMj3Z/lUVX1G7WSHCAWKf1zNS1eLvqr+boEjXuBOitnZ/bDzPHrTOZz0Dew0uowxf/+sG+NCK3eQJVxqcaJ/vEHKIVd2M+5qL71yJQ+87X6oV3eaYvt3zWZYD6z5vYTcrtij2VZ9Zmni/UAaHqn9JdsBWLUEpVviYnhimNVvYFZeCXg/IdTQ+x4IRdiXNv5hEew==";

    public interface Listener {
        void onLog(String line);

        void onStatus(String main, String sub);

        void onEnded(String reason);
    }

    private final String host;
    private final int port;
    private final String deviceName;
    private final Listener listener;
    private boolean useAlac;
    private final int latencyFrames;
    private boolean requiresEncryption;
    private boolean sendChallenge = true;
    private boolean itunesUa = true;
    private String userAgent = UA_ITUNES;
    private Cipher aesCipher;
    private String rsaAesKeyB64;
    private String aesIvB64;
    private final String appleChallenge;
    private final String rtspUri;
    private final PcmRing ring = new PcmRing(SAMPLE_RATE * 2 * 8);

    private final SecureRandom random = new SecureRandom();
    private final String clientInstance = String.format(Locale.US, "%016X", random.nextLong());
    private final int activeRemote = random.nextInt();

    private Socket cmd;
    private InputStream cmdIn;
    private OutputStream cmdOut;

    private DatagramSocket audioSock;
    private DatagramSocket controlSock;
    private DatagramSocket timingSock;
    private InetAddress remoteAddr;

    private int serverPort;
    private int controlPort;
    private int timingPort;
    private int cseq = 1;
    private final String sessionId;
    private int rtspSession;
    private int seq;
    private int ssrc;
    private long startTs;
    private long t0Nanos;
    private volatile long headTs;
    private int latency;

    private volatile boolean running;
    private volatile boolean paused;
    private Thread pumpThread;
    private Thread controlThread;
    private Thread timingThread;
    private Thread syncThread;
    private Thread keepAliveThread;

    private final short[] frameBuf = new short[FRAME_LEN * 2];
    private final byte[] l16Buf = new byte[FRAME_LEN * BYTES_PER_FRAME];

    private long packetsSent;
    private long underruns;
    private int sendErrors;
    private long lastStatLog;
    private int lastVolume = -1;

    private final Map<Integer, byte[]> backlog = Collections.synchronizedMap(
            new LinkedHashMap<Integer, byte[]>(600, 0.75f, false) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<Integer, byte[]> eldest) {
                    return size() > 500;
                }
            });

    public RaopSession(String host, int port, String deviceName, boolean useAlac,
                       int latencyFrames, boolean encryptionRequired, Listener listener) {
        if (latencyFrames < 8000) {
            latencyFrames = 8000;
        }
        this.host = host;
        this.port = port;
        this.deviceName = deviceName;
        this.useAlac = useAlac;
        this.latencyFrames = latencyFrames;
        this.listener = listener;
        this.sessionId = String.format(Locale.US, "%010d", random.nextInt(1_000_000_000));
        this.ssrc = random.nextInt();
        this.seq = random.nextInt(8192);
        this.requiresEncryption = encryptionRequired;
        if (encryptionRequired) {
            setupEncryption();
        }
        this.rtspUri = "rtsp://" + uriHost(host) + "/" + sessionId;
        byte[] challenge = new byte[16];
        random.nextBytes(challenge);
        this.appleChallenge = Base64.encodeToString(challenge, Base64.NO_WRAP | Base64.NO_PADDING);
    }

    private static String uriHost(String host) {
        return host != null && host.contains(":") ? "[" + host + "]" : host;
    }

    private boolean setupEncryption() {
        try {
            byte[] key = new byte[16];
            byte[] iv = new byte[16];
            random.nextBytes(key);
            random.nextBytes(iv);
            PublicKey pub = KeyFactory.getInstance("RSA").generatePublic(
                    new RSAPublicKeySpec(
                            new BigInteger(1, Base64.decode(AIRPORT_RSA_MODULUS, Base64.DEFAULT)),
                            BigInteger.valueOf(65537)));
            Cipher rsa = Cipher.getInstance("RSA/ECB/OAEPWithSHA-1AndMGF1Padding");
            rsa.init(Cipher.ENCRYPT_MODE, pub);
            byte[] wrapped = rsa.doFinal(key);
            this.rsaAesKeyB64 = Base64.encodeToString(wrapped, Base64.NO_WRAP);
            this.aesIvB64 = Base64.encodeToString(iv, Base64.NO_WRAP);
            Cipher aes = Cipher.getInstance("AES/CBC/NoPadding");
            aes.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"), new IvParameterSpec(iv));
            this.aesCipher = aes;
            Diag.log("raop", "已启用 RAOP 加密（RSA-OAEP + AES-128-CBC）");
            return true;
        } catch (Exception e) {
            Diag.log("raop", "加密初始化失败，回退明文: " + e);
            return false;
        }
    }

    public PcmRing ring() {
        return ring;
    }

    public void start() throws IOException {
        running = true;
        try {
            boolean baseEnc = requiresEncryption;
            boolean baseAlac = useAlac;

            boolean[] encs  = {baseEnc, !baseEnc, baseEnc, baseEnc, baseEnc};
            boolean[] chals = {true, true, false, true, true};
            boolean[] uas   = {true, true, true, false, true};
            boolean[] alacs = {false, false, false, false, false};

            Resp announce = null;
            for (int attempt = 0; attempt < encs.length; attempt++) {
                if (attempt > 0) {
                    closeQuietly();
                    cseq = 1;
                }
                applyProfile(encs[attempt], chals[attempt], uas[attempt], alacs[attempt]);
                connectTcp();
                log("握手尝试 #" + (attempt + 1) + " · " + profileDesc());
                listener.onStatus("正在握手", "与 " + deviceName + " 建立 AirPlay 会话");
                announce = announce(rtspUri);
                log("ANNOUNCE -> " + announce.code);
                if (announce.code == 200) {
                    break;
                }
                if (announce.code != 403 && announce.code != 401) {
                    throw new IOException("ANNOUNCE 被拒绝（" + announce.code + "）");
                }
            }
            if (announce == null || announce.code != 200) {
                throw new IOException("ANNOUNCE 被拒绝（403）：5 组兼容参数都被拒，日志里有每一组的配置");
            }
            log("握手成功 · " + profileDesc());

            openUdpSockets();
            Resp setup = doSetup(rtspUri);
            if (setup.code != 200) {
                throw new IOException("SETUP 被拒绝（" + setup.code + "）");
            }
            parseTransport(setup);
            String sessionHeader = setup.headers.get("session");
            rtspSession = parseInt(sessionHeader, 0);
            if (rtspSession == 0) {
                rtspSession = 1;
            }
            log("SETUP 完成 server=" + serverPort + " control=" + controlPort
                    + " timing=" + timingPort + " session=" + rtspSession);

            remoteAddr = InetAddress.getByName(host);
            audioSock = new DatagramSocket();
            audioSock.setSendBufferSize(512 * 1024);
            audioSock.connect(remoteAddr, serverPort);

            startTs = 308700 + random.nextInt(88200);
            t0Nanos = System.nanoTime();
            headTs = startTs;
            latency = latencyFrames;

            Resp record = doRecord(rtspUri);
            log("RECORD -> " + record.code);
            if (record.code != 200) {
                throw new IOException("RECORD 被拒绝（" + record.code + "）");
            }

            startControlLoop();
            startTimingLoop();
            startSyncLoop();
            startKeepAlive();
            startPump();
            listener.onStatus("正在投送", deviceName + " · " + (useAlac ? "ALAC" : "L16")
                    + " 44.1kHz");
        } catch (IOException e) {
            stop();
            throw e;
        }
    }

    private void applyProfile(boolean encrypt, boolean challenge, boolean itunes, boolean alac) {
        this.useAlac = false;
        this.sendChallenge = challenge;
        this.itunesUa = itunes;
        this.userAgent = itunes ? UA_ITUNES : UA_AIRPLAY;
        if (encrypt) {
            if (aesCipher == null) {
                setupEncryption();
            }
            this.requiresEncryption = aesCipher != null;
        } else {
            this.requiresEncryption = false;
            this.aesCipher = null;
            this.rsaAesKeyB64 = null;
            this.aesIvB64 = null;
        }
    }

    private String profileDesc() {
        return "加密=" + (requiresEncryption ? "RSA/AES" : "关")
                + " · Challenge=" + (sendChallenge ? "有" : "无")
                + " · UA=" + (itunesUa ? "iTunes" : "AirPlay")
                + " · 编码=" + (useAlac ? "ALAC" : "L16");
    }

    public void setPaused(boolean value) {
        if (paused && !value) {
            t0Nanos = System.nanoTime() - (headTs - startTs) * 1_000_000_000L / SAMPLE_RATE;
            ring.clear();
        }
        paused = value;
    }

    public void stop() {
        if (!running) {
            closeQuietly();
            return;
        }
        running = false;
        log("结束会话，已发送 " + packetsSent + " 包，欠载 " + underruns + " 次");
        try {
            if (cmdOut != null && cmd != null && !cmd.isClosed()) {
                request("TEARDOWN", rtspUri, null,
                        "Session: " + rtspSession + "\r\n", null);
            }
        } catch (Exception ignored) {
        }
        closeQuietly();
        join(pumpThread);
        join(controlThread);
        join(timingThread);
        join(syncThread);
        join(keepAliveThread);
        pumpThread = null;
        controlThread = null;
        timingThread = null;
        syncThread = null;
        keepAliveThread = null;
    }

    private void closeQuietly() {
        closeSocket(cmd);
        cmd = null;
        closeDatagram(audioSock);
        audioSock = null;
        closeDatagram(controlSock);
        controlSock = null;
        closeDatagram(timingSock);
        timingSock = null;
    }

    private static void closeSocket(Socket s) {
        if (s != null) {
            try {
                s.close();
            } catch (IOException ignored) {
            }
        }
    }

    private static void closeDatagram(DatagramSocket s) {
        if (s != null) {
            s.close();
        }
    }

    private static void join(Thread t) {
        if (t == null) {
            return;
        }
        try {
            t.join(400);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private void connectTcp() throws IOException {
        cmd = new Socket();
        cmd.setTcpNoDelay(true);
        cmd.connect(new InetSocketAddress(host, port), 6000);
        cmd.setSoTimeout(8000);
        cmdIn = new BufferedInputStream(cmd.getInputStream());
        cmdOut = cmd.getOutputStream();
        log("TCP 已连接 " + host + ":" + port);
    }

    private Resp announce(String uri) throws IOException {
        String sdp = buildSdp();
        log("SDP:\n" + sdp);
        String extra = sendChallenge ? "Apple-Challenge: " + appleChallenge + "\r\n" : null;
        return request("ANNOUNCE", uri, "application/sdp", extra,
                sdp.getBytes(StandardCharsets.UTF_8));
    }

    private String buildSdp() {
        String local = localIp();
        String ipVer = local.contains(":") ? "IP6" : "IP4";
        String rtpmap = useAlac ? "AppleLossless" : "L16/44100/2";
        StringBuilder sb = new StringBuilder();
        sb.append("v=0\r\n")
                .append("o=iTunes ").append(sessionId).append(" 0 IN ").append(ipVer)
                .append(' ').append(host).append("\r\n")
                .append("s=iTunes\r\n")
                .append("c=IN ").append(ipVer).append(' ').append(local).append("\r\n")
                .append("t=0 0\r\n")
                .append("m=audio 0 RTP/AVP 96\r\n")
                .append("a=rtpmap:96 ").append(rtpmap).append("\r\n")
                .append("a=fmtp:96 ").append(FRAME_LEN).append(" 0 16 40 10 14 2 255 0 0 ")
                .append(SAMPLE_RATE).append("\r\n");
        if (requiresEncryption && rsaAesKeyB64 != null) {
            sb.append("a=rsaaeskey:").append(rsaAesKeyB64).append("\r\n")
                    .append("a=aesiv:").append(aesIvB64).append("\r\n");
        }
        return sb.toString();
    }

    private Resp doSetup(String uri) throws IOException {
        String transport = "RTP/AVP/UDP;unicast;interleaved=0-1;mode=record"
                + ";control_port=" + controlSock.getLocalPort()
                + ";timing_port=" + timingSock.getLocalPort();
        return request("SETUP", uri, null, "Transport: " + transport + "\r\n", null);
    }

    private Resp doRecord(String uri) throws IOException {
        String headers = "Session: " + rtspSession + "\r\n"
                + "Range: npt=0-\r\n"
                + "RTP-Info: seq=" + seq + ";rtptime=" + rtpTime() + "\r\n";
        return request("RECORD", uri, null, headers, null);
    }

    private void openUdpSockets() throws IOException {
        controlSock = new DatagramSocket(0);
        controlSock.setSoTimeout(0);
        timingSock = new DatagramSocket(0);
        timingSock.setSoTimeout(0);
        log("本地控制端口 " + controlSock.getLocalPort() + "，时序端口 "
                + timingSock.getLocalPort());
    }

    private void parseTransport(Resp resp) throws IOException {
        String transport = resp.headers.get("transport");
        if (transport == null) {
            throw new IOException("SETUP 响应缺少 Transport 头");
        }
        Map<String, String> params = new HashMap<>();
        for (String part : transport.split(";")) {
            int eq = part.indexOf('=');
            if (eq > 0) {
                params.put(part.substring(0, eq).trim().toLowerCase(Locale.US),
                        part.substring(eq + 1).trim());
            }
        }
        serverPort = parseInt(params.get("server_port"), 0);
        controlPort = parseInt(params.get("control_port"), 0);
        timingPort = parseInt(params.get("timing_port"), 0);
        if (serverPort == 0) {
            throw new IOException("SETUP 响应里没有 server_port: " + transport);
        }
        if (controlPort == 0) {
            controlPort = serverPort;
        }
        if (timingPort == 0) {
            timingPort = serverPort;
        }
    }

    private synchronized Resp request(String method, String uri, String contentType,
                         String extraHeaders, byte[] body) throws IOException {
        if (cmd == null || cmdOut == null) {
            throw new IOException("RTSP 未连接");
        }
        int myCseq = cseq++;
        StringBuilder sb = new StringBuilder();
        sb.append(method).append(' ').append(uri).append(" RTSP/1.0\r\n");
        sb.append("CSeq: ").append(myCseq).append("\r\n");
        sb.append("User-Agent: ").append(userAgent).append("\r\n");
        sb.append("Client-Instance: ").append(clientInstance).append("\r\n");
        if (contentType != null) {
            sb.append("Content-Type: ").append(contentType).append("\r\n");
        }
        if (body != null) {
            sb.append("Content-Length: ").append(body.length).append("\r\n");
        } else if (!"OPTIONS".equals(method)) {
            sb.append("Content-Length: 0\r\n");
        }
        if (extraHeaders != null) {
            sb.append(extraHeaders);
        }
        sb.append("\r\n");
        synchronized (this) {
            cmdOut.write(sb.toString().getBytes(StandardCharsets.UTF_8));
            if (body != null) {
                cmdOut.write(body);
            }
            cmdOut.flush();
        }
        Resp resp = readResponse();
        if (resp.code != 200) {
            log(method + " " + resp.code + " " + resp.firstLine);
        }
        return resp;
    }

    private Resp readResponse() throws IOException {
        String first = readLine(cmdIn);
        if (first == null || first.isEmpty()) {
            throw new IOException("RTSP 连接被对端关闭");
        }
        Resp resp = new Resp();
        resp.firstLine = first;
        String[] parts = first.split(" ");
        if (parts.length >= 2) {
            resp.code = parseInt(parts[1], 0);
        }
        while (true) {
            String line = readLine(cmdIn);
            if (line == null) {
                throw new IOException("RTSP 响应头被截断");
            }
            if (line.isEmpty()) {
                break;
            }
            int colon = line.indexOf(':');
            if (colon > 0) {
                resp.headers.put(line.substring(0, colon).trim().toLowerCase(Locale.US),
                        line.substring(colon + 1).trim());
            }
        }
        String cl = resp.headers.get("content-length");
        int len = parseInt(cl, 0);
        if (len > 0) {
            byte[] body = new byte[len];
            int off = 0;
            while (off < len) {
                int n = cmdIn.read(body, off, len - off);
                if (n < 0) {
                    break;
                }
                off += n;
            }
            resp.body = body;
        }
        return resp;
    }

    private static String readLine(InputStream in) throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream(96);
        int c;
        while ((c = in.read()) != -1) {
            if (c == '\n') {
                break;
            }
            if (c != '\r') {
                bos.write(c);
            }
        }
        if (c == -1 && bos.size() == 0) {
            return null;
        }
        return new String(bos.toByteArray(), StandardCharsets.UTF_8);
    }

    private void startControlLoop() {
        controlThread = new Thread(() -> {
            byte[] buf = new byte[2048];
            while (running) {
                try {
                    DatagramPacket p = new DatagramPacket(buf, buf.length);
                    controlSock.receive(p);
                    handleControl(p.getData(), p.getLength());
                } catch (IOException e) {
                    if (running) {
                        log("控制通道异常: " + e.getMessage());
                    }
                } catch (Exception e) {
                    log("控制包解析失败: " + e);
                }
            }
        }, "raop-control");
        controlThread.start();
    }

    private void handleControl(byte[] data, int len) {
        if (len < 8) {
            return;
        }
        int type = data[1] & 0x7F;
        if (type == 0x55) {
            int lostSeq = ((data[4] & 0xFF) << 8) | (data[5] & 0xFF);
            int count = ((data[6] & 0xFF) << 8) | (data[7] & 0xFF);
            int resent = 0;
            for (int i = 0; i < count; i++) {
                byte[] pkt = backlog.get((lostSeq + i) & 0xFFFF);
                if (pkt != null) {
                    byte[] out = new byte[pkt.length + 4];
                    out[0] = (byte) 0x80;
                    out[1] = (byte) 0xD6;
                    out[2] = pkt[2];
                    out[3] = pkt[3];
                    System.arraycopy(pkt, 0, out, 4, pkt.length);
                    sendUdp(out);
                    resent++;
                }
            }
            if (resent > 0) {
                Diag.log("raop", "重传 " + resent + "/" + count + " 包（重传请求 seq=" + lostSeq + "）");
            }
        }
    }

    private void startTimingLoop() {
        timingThread = new Thread(() -> {
            byte[] buf = new byte[128];
            while (running) {
                try {
                    DatagramPacket p = new DatagramPacket(buf, buf.length);
                    timingSock.receive(p);
                    if (p.getLength() >= 32 && (p.getData()[1] & 0x7F) == 0x53) {
                        byte[] resp = new byte[32];
                        resp[0] = p.getData()[0];
                        resp[1] = (byte) 0xD3;
                        resp[2] = 0;
                        resp[3] = 7;

                        System.arraycopy(p.getData(), 24, resp, 8, 8);
                        long ntp = ntpNow();
                        writeInt(resp, 16, (int) (ntp >>> 32));
                        writeInt(resp, 20, (int) ntp);
                        writeInt(resp, 24, (int) (ntp >>> 32));
                        writeInt(resp, 28, (int) ntp);
                        timingSock.send(new DatagramPacket(resp, resp.length,
                                p.getAddress(), p.getPort()));
                    }
                } catch (IOException e) {
                    if (running) {
                        log("时序通道异常: " + e.getMessage());
                    }
                }
            }
        }, "raop-timing");
        timingThread.start();
    }

    private void startSyncLoop() {
        syncThread = new Thread(() -> {
            boolean first = true;
            while (running) {
                try {
                    long ntp = ntpNow();
                    int rtptime = rtpTime();
                    byte[] pkt = new byte[20];
                    pkt[0] = (byte) (first ? 0x90 : 0x80);
                    pkt[1] = (byte) 0xD4;
                    pkt[2] = 0;
                    pkt[3] = 7;
                    writeInt(pkt, 4, rtptime - latency);
                    writeInt(pkt, 8, (int) (ntp >>> 32));
                    writeInt(pkt, 12, (int) ntp);
                    writeInt(pkt, 16, rtptime);
                    sendUdpTo(pkt, controlPort);
                    first = false;
                } catch (Exception e) {
                    if (running) {
                        log("同步包发送失败: " + e.getMessage());
                    }
                }
                sleepQuiet(1000);
            }
        }, "raop-sync");
        syncThread.start();
    }

    private void startKeepAlive() {
        keepAliveThread = new Thread(() -> {
            while (running) {
                sleepQuiet(15000);
                if (!running) {
                    break;
                }
                try {
                    Resp r = request("OPTIONS", "*", null,
                            "Session: " + rtspSession + "\r\n", null);
                    Diag.log("raop", "keep-alive OPTIONS -> " + r.code);
                } catch (Exception e) {
                    Diag.log("raop", "keep-alive 失败: " + e.getMessage());
                }
            }
        }, "raop-keepalive");
        keepAliveThread.start();
    }

    private void startPump() {
        pumpThread = new Thread(this::pumpLoop, "raop-audio");
        pumpThread.start();
    }

    private void pumpLoop() {

        long waitStart = System.currentTimeMillis();
        while (running && ring.bufferedFrames() < SAMPLE_RATE / 4
                && System.currentTimeMillis() - waitStart < 700) {
            sleepQuiet(20);
        }
        long base = startTs;
        lastStatLog = System.currentTimeMillis();
        boolean firstPacket = true;

        while (running) {
            if (paused) {
                sleepQuiet(20);
                continue;
            }
            long elapsedNs = System.nanoTime() - t0Nanos;
            long targetFrames = elapsedNs * SAMPLE_RATE / 1_000_000_000L;
            long targetHead = base + targetFrames;

            int guard = 0;
            while (running && headTs < targetHead && guard++ < 64) {
                int got = ring.read(frameBuf, FRAME_LEN);
                if (got < FRAME_LEN) {
                    for (int i = got * 2; i < FRAME_LEN * 2; i++) {
                        frameBuf[i] = 0;
                    }
                    if (got == 0) {
                        underruns++;
                    }
                }
                sendAudioFrame(firstPacket);
                firstPacket = false;
            }

            if (targetHead - headTs > 3L * SAMPLE_RATE) {
                log("落后 " + ((targetHead - headTs) / SAMPLE_RATE) + "s，跳帧对齐");
                headTs = targetHead;
                ring.clear();
            }

            long now = System.currentTimeMillis();
            if (now - lastStatLog > 5000) {
                lastStatLog = now;
                Diag.log("raop", "已发送 " + packetsSent + " 包，缓冲 "
                        + (ring.bufferedFrames() * 1000 / SAMPLE_RATE) + "ms，欠载 "
                        + underruns);
            }
            sleepQuiet(3);
        }
    }

    private void sendAudioFrame(boolean marker) {
        int k = 0;
        for (int i = 0; i < FRAME_LEN * 2; i++) {
            short v = frameBuf[i];
            l16Buf[k++] = (byte) (v >> 8);
            l16Buf[k++] = (byte) v;
        }
        byte[] payload = l16Buf;

        byte[] pkt = new byte[12 + payload.length];
        pkt[0] = (byte) 0x80;
        pkt[1] = (byte) (marker ? 0xE0 : 0x60);
        pkt[2] = (byte) (seq >> 8);
        pkt[3] = (byte) seq;
        writeInt(pkt, 4, rtpTime());
        writeInt(pkt, 8, ssrc);
        System.arraycopy(payload, 0, pkt, 12, payload.length);

        if (requiresEncryption && aesCipher != null) {
            int n = payload.length - (payload.length % 16);
            if (n > 0) {
                try {
                    byte[] enc = new byte[n];
                    aesCipher.doFinal(pkt, 12, n, enc);
                    System.arraycopy(enc, 0, pkt, 12, n);
                } catch (Exception e) {
                    Diag.log("raop", "AES 加密失败: " + e);
                }
            }
        }

        backlog.put(seq & 0xFFFF, pkt);
        sendUdp(pkt);

        seq = (seq + 1) & 0xFFFF;
        headTs += FRAME_LEN;
        packetsSent++;
    }

    private void fail(String reason) {
        if (!running) {
            return;
        }
        running = false;
        log(reason);
        listener.onEnded(reason);
    }

    private void sendUdp(byte[] data) {
        DatagramSocket s = audioSock;
        if (s == null || s.isClosed()) {
            return;
        }
        try {
            s.send(new DatagramPacket(data, data.length));
            sendErrors = 0;
        } catch (IOException e) {
            if (!running) {
                return;
            }
            sendErrors++;
            if (sendErrors <= 3 || sendErrors % 20 == 0) {
                Diag.log("raop", "音频 UDP 发送失败(" + sendErrors + "): " + e.getMessage());
            }
            if (sendErrors >= 20) {
                fail("与接收端的连接中断（" + e.getMessage() + "）");
            }
        }
    }

    private void sendUdpTo(byte[] data, int destPort) {
        DatagramSocket s = controlSock;
        if (s == null || s.isClosed() || remoteAddr == null) {
            return;
        }
        try {
            s.send(new DatagramPacket(data, data.length, remoteAddr, destPort));
        } catch (IOException e) {
            if (running) {
                Diag.log("raop", "控制 UDP 发送失败: " + e.getMessage());
            }
        }
    }

    public void setMetadata(String title, String artist, String album, byte[] artwork,
                            long durationMs, long positionMs) {
        try {
            byte[] body = DmapTag.INSTANCE.metadataBodyWithArtwork(
                    title == null ? "" : title,
                    artist == null ? "" : artist,
                    album == null ? "" : album,
                    Math.max(0L, durationMs), Math.max(0L, positionMs), artwork);
            if (body.length == 0) {
                return;
            }
            Resp r = request("SET_PARAMETER", rtspUri,
                    "application/x-dmap-tagged",
                    "Session: " + rtspSession + "\r\n",
                    body);
            Diag.log("raop", "元数据 " + body.length + "B -> " + r.code);
        } catch (Exception e) {
            Diag.log("raop", "元数据发送失败: " + e.getMessage());
        }
    }

    public void setProgress(long positionMs, long durationMs) {
        try {
            String body = "progress: 0/" + Math.max(0L, positionMs) + "/"
                    + Math.max(0L, durationMs) + "\r\n";
            Resp r = request("SET_PARAMETER", rtspUri,
                    "text/parameters",
                    "Session: " + rtspSession + "\r\n",
                    body.getBytes(StandardCharsets.UTF_8));
            if (r.code != 200) {
                Diag.log("raop", "进度 -> " + r.code);
            }
        } catch (Exception e) {
            Diag.log("raop", "进度发送失败: " + e.getMessage());
        }
    }

    public void setVolumePercent(int percent) {
        int clamped = Math.max(0, Math.min(100, percent));
        if (clamped == lastVolume) {
            return;
        }
        lastVolume = clamped;

        double db = clamped == 0 ? -144.0 : clamped * 0.3 - 30.0;
        if (db > 0) {
            db = 0;
        }
        try {
            String body = String.format(Locale.US, "volume: %.6f\r\n", db);
            Resp r = request("SET_PARAMETER", rtspUri,
                    "text/parameters", "Session: " + rtspSession + "\r\n",
                    body.getBytes(StandardCharsets.UTF_8));
            Diag.log("raop", "音量 " + clamped + "% (" + String.format(Locale.US, "%.1f", db)
                    + " dB) -> " + r.code);
        } catch (Exception e) {
            Diag.log("raop", "设置音量失败: " + e.getMessage());
        }
    }

    public void writePcm(short[] samples, int count) {
        ring.write(samples, count);
    }

    public boolean isRunning() {
        return running;
    }

    public int bufferedMillis() {
        return ring.bufferedFrames() * 1000 / SAMPLE_RATE;
    }

    private int rtpTime() {
        return (int) (headTs - startTs + latency);
    }

    private static long ntpNow() {
        long ms = System.currentTimeMillis();
        long sec = ms / 1000 + 2208988800L;
        long frac = (ms % 1000) * 0x100000000L / 1000;
        return (sec << 32) | frac;
    }

    private String localIp() {

        try {
            if (cmd != null && cmd.isConnected()) {
                String ip = cmd.getLocalAddress().getHostAddress();
                if (ip != null && !ip.startsWith("127.") && ip.indexOf(':') < 0) {
                    return ip;
                }
            }
        } catch (Exception ignored) {
        }
        String fallback = null;
        try {
            Enumeration<NetworkInterface> ifaces = NetworkInterface.getNetworkInterfaces();
            while (ifaces != null && ifaces.hasMoreElements()) {
                NetworkInterface ni = ifaces.nextElement();
                if (!ni.isUp() || ni.isLoopback()) {
                    continue;
                }
                Enumeration<InetAddress> addrs = ni.getInetAddresses();
                while (addrs.hasMoreElements()) {
                    InetAddress a = addrs.nextElement();
                    if (a.isLoopbackAddress()) {
                        continue;
                    }
                    String ip = a.getHostAddress();
                    if (ip.indexOf(':') >= 0) {
                        continue;
                    }
                    if (a.isSiteLocalAddress()) {
                        return ip;
                    }
                    if (fallback == null) {
                        fallback = ip;
                    }
                }
            }
        } catch (Exception ignored) {
        }
        if (fallback != null) {
            return fallback;
        }
        return "127.0.0.1";
    }

    private static int parseInt(String s, int def) {
        if (s == null) {
            return def;
        }
        try {
            return Integer.parseInt(s.trim());
        } catch (NumberFormatException e) {
            return def;
        }
    }

    private static void writeInt(byte[] b, int off, int v) {
        b[off] = (byte) (v >>> 24);
        b[off + 1] = (byte) (v >>> 16);
        b[off + 2] = (byte) (v >>> 8);
        b[off + 3] = (byte) v;
    }

    private static void sleepQuiet(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private void log(String msg) {
        Diag.log("raop", msg);
        listener.onLog(msg);
    }

    private static final class Resp {
        int code;
        String firstLine = "";
        final Map<String, String> headers = new HashMap<>();
        byte[] body;
    }
}
