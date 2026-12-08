import json
import os
import socket
import struct
import sys
import threading
import time

AUDIO = []
RETX = []
SYNC = []
LOCK = threading.Lock()
STATE = {}


def ntp_now():
    t = time.time()
    sec = int(t) + 2208988800
    frac = int((t - int(t)) * (1 << 32))
    return ((sec & 0xFFFFFFFF) << 32) | (frac & 0xFFFFFFFF)


def read_req(conn, buf):
    while b"\r\n\r\n" not in buf[0]:
        d = conn.recv(4096)
        if not d:
            return None
        buf[0] += d
    head, rest = buf[0].split(b"\r\n\r\n", 1)
    lines = head.decode("utf-8", "replace").split("\r\n")
    parts = lines[0].split(" ")
    method, uri = parts[0], parts[1]
    headers = {}
    for line in lines[1:]:
        if ":" in line:
            k, v = line.split(":", 1)
            headers[k.strip().lower()] = v.strip()
    clen = int(headers.get("content-length", "0"))
    while len(rest) < clen:
        d = conn.recv(4096)
        if not d:
            break
        rest += d
    body = rest[:clen]
    buf[0] = rest[clen:]
    return method, uri, headers, body


def reply(conn, cseq, extra=""):
    msg = "RTSP/1.0 200 OK\r\nCSeq: %s\r\nServer: MockAirPlay/1.0\r\n%s\r\n" % (cseq, extra)
    conn.sendall(msg.encode())


def main():
    srv = socket.socket()
    srv.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
    srv.bind(("127.0.0.1", 0))
    srv.listen(1)
    port = srv.getsockname()[1]
    print("PORT %d" % port, flush=True)

    conn, _ = srv.accept()
    conn.settimeout(20)

    audio = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
    audio.bind(("127.0.0.1", 0))
    audio.settimeout(0.5)
    audio_port = audio.getsockname()[1]

    control = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
    control.bind(("127.0.0.1", 0))
    control.settimeout(0.5)
    control_port = control.getsockname()[1]

    timing = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
    timing.bind(("127.0.0.1", 0))
    timing.settimeout(0.5)
    timing_port = timing.getsockname()[1]

    stop = threading.Event()
    STATE.update(client_control=None, client_timing=None, rtp_info=None,
                 codec=None, record_ts=None)

    def audio_rx():
        while not stop.is_set():
            try:
                data, _ = audio.recvfrom(8192)
            except socket.timeout:
                continue
            except OSError:
                return
            if len(data) < 12:
                continue
            ptype = data[1] & 0x7F
            if ptype == 0x56:                     
                with LOCK:
                    RETX.append(data)
                continue
            seq = struct.unpack(">H", data[2:4])[0]
            ts = struct.unpack(">I", data[4:8])[0]
            with LOCK:
                AUDIO.append((seq, ts, bytes(data[12:])))

    def control_rx():
        while not stop.is_set():
            try:
                data, _ = control.recvfrom(2048)
            except socket.timeout:
                continue
            except OSError:
                return
            if len(data) >= 20 and (data[1] & 0x7F) == 0x54:
                with LOCK:
                    SYNC.append(data)

    t_audio = threading.Thread(target=audio_rx, daemon=True)
    t_ctrl = threading.Thread(target=control_rx, daemon=True)
    t_audio.start()
    t_ctrl.start()

    def timing_test():
                                                  
        for _ in range(100):
            if STATE.get("record_ts") and STATE.get("client_timing"):
                break
            time.sleep(0.1)
        if not STATE.get("client_timing"):
            return
        req = bytearray(32)
        req[0] = 0x80
        req[1] = 0x53
        req[2] = 0
        req[3] = 7
        ntp = ntp_now()
        struct.pack_into(">I", req, 24, (ntp >> 32) & 0xFFFFFFFF)
        struct.pack_into(">I", req, 28, ntp & 0xFFFFFFFF)
        timing.sendto(bytes(req), ("127.0.0.1", STATE["client_timing"]))
        try:
            resp, _ = timing.recvfrom(128)
            STATE["timing_resp"] = {"len": len(resp), "type": resp[1] & 0x7F}
        except socket.timeout:
            STATE["timing_resp"] = {"len": 0, "type": -1}

    def retx_test():
        for _ in range(200):
            with LOCK:
                n = len(AUDIO)
            if n > 40:
                break
            time.sleep(0.05)
        with LOCK:
            if len(AUDIO) < 10:
                return
            victim = AUDIO[5][0]
        pkt = bytearray(8)
        pkt[0] = 0x80
        pkt[1] = 0x55
        struct.pack_into(">H", pkt, 2, 1)
        struct.pack_into(">H", pkt, 4, victim)
        struct.pack_into(">H", pkt, 6, 2)
        control.sendto(bytes(pkt), ("127.0.0.1", STATE["client_control"]))

    buf = [b""]
    while True:
        try:
            req = read_req(conn, buf)
        except socket.timeout:
            print("RTSP timeout", flush=True)
            break
        except OSError:
            break
        if req is None:
            break
        method, uri, headers, body = req
        cseq = headers.get("cseq", "0")
        print("RTSP", method, uri, flush=True)

        if method == "OPTIONS":
            reply(conn, cseq, "Public: ANNOUNCE, SETUP, RECORD, FLUSH, TEARDOWN\r\n")
        elif method == "ANNOUNCE":
            text = body.decode("utf-8", "replace")
            STATE["codec"] = ("alac" if "AppleLossless" in text
                              else "l16" if "L16" in text else "?")
            STATE["sdp"] = text
            STATE["rsa"] = "rsaaeskey" in text
            reply(conn, cseq)
        elif method == "SETUP":
            tr = headers.get("transport", "")
            params = {}
            for part in tr.split(";"):
                if "=" in part:
                    k, v = part.split("=", 1)
                    params[k.strip()] = v.strip()
            STATE["client_control"] = int(params.get("control_port", 0))
            STATE["client_timing"] = int(params.get("timing_port", 0))
            reply(conn, cseq,
                  "Transport: RTP/AVP/UDP;unicast;mode=record;server_port=%d;"
                  "control_port=%d;timing_port=%d\r\nSession: 12345\r\n"
                  % (audio_port, control_port, timing_port))
            threading.Thread(target=timing_test, daemon=True).start()
            threading.Thread(target=retx_test, daemon=True).start()
        elif method == "RECORD":
            STATE["rtp_info"] = headers.get("rtp-info")
            rtp_info = STATE["rtp_info"] or ""
            for part in rtp_info.split(";"):
                if part.startswith("rtptime="):
                    STATE["record_ts"] = int(part.split("=")[1])
            reply(conn, cseq, "Session: 12345\r\n")
        elif method == "SET_PARAMETER":
            STATE["volume"] = body.decode("utf-8", "replace").strip()
            reply(conn, cseq)
        elif method == "POST":
            reply(conn, cseq)
        elif method == "TEARDOWN":
            reply(conn, cseq)
            break
        else:
            reply(conn, cseq)

    time.sleep(0.3)
    stop.set()
    try:
        conn.close()
    except OSError:
        pass

    with LOCK:
        packets = sorted(AUDIO, key=lambda x: x[0])
        retx = list(RETX)
        sync = list(SYNC)

    result = {
        "codec": STATE.get("codec"),
        "rsa": STATE.get("rsa"),
        "rtp_info": STATE.get("rtp_info"),
        "record_ts": STATE.get("record_ts"),
        "volume": STATE.get("volume"),
        "packet_count": len(packets),
        "retx_count": len(retx),
        "sync_count": len(sync),
        "timing_resp": STATE.get("timing_resp"),
        "sdp": STATE.get("sdp", ""),
    }

    if packets:
        first_seq, first_ts, _ = packets[0]
        seq_bad = 0
        ts_bad = 0
        sizes = {}
        for i, (seq, ts, payload) in enumerate(packets):
            if seq != ((first_seq + i) & 0xFFFF):
                seq_bad += 1
            if ts != ((first_ts + i * 352) & 0xFFFFFFFF):
                ts_bad += 1
            sizes[len(payload)] = sizes.get(len(payload), 0) + 1
        result.update(first_seq=first_seq, first_ts=first_ts,
                      seq_bad=seq_bad, ts_bad=ts_bad, sizes=sizes)
        if sync:
            result["sync_len"] = len(sync[0])
            result["sync_now_first"] = struct.unpack(">I", sync[0][16:20])[0]
            result["sync_now_last"] = struct.unpack(">I", sync[-1][16:20])[0]
        with open(sys.argv[1] + "-alac.bin", "wb") as f:
            for _, _, payload in packets:
                f.write(struct.pack("<I", len(payload)))
                f.write(payload)
        with open(sys.argv[1] + "-l16.pcm", "wb") as f:
            for _, _, payload in packets:
                f.write(payload)

    with open(sys.argv[1] + "-result.json", "w") as f:
        json.dump(result, f, indent=2, ensure_ascii=False)
    print(json.dumps(result, indent=2, ensure_ascii=False), flush=True)


if __name__ == "__main__":
    main()
