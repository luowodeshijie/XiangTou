package com.shengqiong.glow.airplay

import java.io.ByteArrayOutputStream
import java.net.InetSocketAddress
import java.net.Socket

object AirPlayPairing {
    private const val TAG = "airplay"

    open class PairingFailed(step: String, reason: String) : Exception("$step: $reason")

    class PinRequired(step: String, reason: String) : PairingFailed(step, reason)

    class WrongPin(reason: String) : PairingFailed("pair-setup (PIN)", reason)

    class Established(
        val socket: Socket,
        val channel: RtspChannel,

        val k64: ByteArray,
        val localIp: String,
    )

    fun connect(host: String, port: Int, readTimeoutMs: Int = 12000): Established {
        ProtocolLog.log("[$TAG] step 1: TCP connect $host:$port")
        val socket = Socket()
        try {
            socket.connect(InetSocketAddress(host, port), 8000)
            socket.soTimeout = readTimeoutMs
        } catch (e: Exception) {
            try { socket.close() } catch (_: Exception) {}
            throw PairingFailed("step 1 (TCP connect)", e.message ?: e.javaClass.simpleName)
        }
        ProtocolLog.log("[$TAG] step 1: connected (local ${socket.localAddress.hostAddress})")
        val input = socket.getInputStream()
        val output = socket.getOutputStream()

        try {

            ProtocolLog.log("[$TAG] step 2a: POST /pair-pin-start (参考流程)")
            val pinResp = runCatching {
                postRaw(host, input, output, "POST /pair-pin-start HTTP/1.1", ByteArray(0))
            }.getOrNull()
            ProtocolLog.log(
                "[$TAG] /pair-pin-start -> ${pinResp?.statusLine ?: "<failed>"} " +
                    "(body ${pinResp?.body?.size ?: 0}B)",
            )

            ProtocolLog.log("[$TAG] step 2: POST /pair-setup M1")
            var resp = postPairSetup(host, input, output, m1Body(), "M1")
            if (resp.status == 470) {

                throw PinRequired("step 2 (M1)", "receiver requires PIN pairing (HTTP 470)")
            }
            var entries = handlePairResponse(resp, "M1")
            if (entries == null) {
                ProtocolLog.log("[$TAG] M1 rejected — retrying M1 once")
                resp = postPairSetup(host, input, output, m1Body(), "M1-retry")
                if (resp.status == 470) {
                    throw PinRequired("step 2 (M1)", "receiver requires PIN pairing (HTTP 470)")
                }
                entries = handlePairResponse(resp, "M1-retry")
                if (entries == null) {
                    throw PairingFailed("step 2 (M1)", "rejected twice")
                }
            }
            val salt = Tlv8.first(entries, Tlv8.SALT)
                ?: throw PairingFailed("step 2 (M2)", "no salt TLV (0x02)")
            val bBytes = Tlv8.first(entries, Tlv8.PUBLIC_KEY)
                ?: throw PairingFailed("step 2 (M2)", "no pubkey TLV (0x03)")
            ProtocolLog.log(
                "[$TAG] M2: salt=${salt.size}B B=${bBytes.size}B " +
                    "A-prefix=${Tlv8.hex(bBytes.copyOfRange(0, minOf(8, bBytes.size)))}…",
            )

            if (salt.size != 16 || bBytes.isEmpty() || bBytes.size > 384) {
                throw PairingFailed(
                    "step 2 (M2)",
                    "unexpected sizes salt=${salt.size} B=${bBytes.size} (want salt=16, 1<=B<=384)",
                )
            }

            ProtocolLog.log("[$TAG] step 3: SRP compute + POST /pair-setup M3")
            val eph = SrpClient.newEphemeral()
            val keys = SrpClient.compute(salt, bBytes, eph.a)
            ProtocolLog.log(
                "[$TAG] SRP: A=${eph.aPub.size}B K=${keys.k64.size}B " +
                    "M1proof=${keys.m1.size}B",
            )
            val m3 = Tlv8.encode(
                listOf(
                    Tlv8.STATE to byteArrayOf(0x03),
                    Tlv8.PUBLIC_KEY to keys.aPub,
                    Tlv8.PROOF to keys.m1,
                ),
            )
            resp = postPairSetup(host, input, output, m3, "M3")
            entries = handlePairResponse(resp, "M3")
                ?: throw PairingFailed("step 3 (M3)", "rejected (see log)")
            val serverProof = Tlv8.first(entries, Tlv8.PROOF)
                ?: throw PairingFailed("step 3 (M4)", "no proof TLV (0x04)")
            val ok = SrpClient.verifyServerProof(keys.aPub, keys.m1, keys.k64, serverProof)
            ProtocolLog.log("[$TAG] M4: server proof ${if (ok) "VERIFIED ✓" else "MISMATCH ✗"}")
            if (!ok) throw PairingFailed("step 3 (M4)", "server proof mismatch")

            ProtocolLog.log("[$TAG] step 4: HKDF-SHA-512 control keys")
            val writeKey = Hkdf.derive(
                keys.k64,
                "Control-Salt".toByteArray(),
                "Control-Write-Encryption-Key".toByteArray(),
                32,
            )
            val readKey = Hkdf.derive(
                keys.k64,
                "Control-Salt".toByteArray(),
                "Control-Read-Encryption-Key".toByteArray(),
                32,
            )
            ProtocolLog.log(
                "[$TAG] writeKey=${Tlv8.hex(writeKey.copyOfRange(0, 8))}… " +
                    "readKey=${Tlv8.hex(readKey.copyOfRange(0, 8))}…",
            )

            return finishWithChannel(socket, input, output, writeKey, readKey, keys.k64)
        } catch (e: Exception) {
            try { socket.close() } catch (_: Exception) {}
            throw e
        }
    }

    private fun finishWithChannel(
        socket: Socket,
        input: java.io.InputStream,
        output: java.io.OutputStream,
        writeKey: ByteArray,
        readKey: ByteArray,
        secret: ByteArray,
    ): Established {
        ProtocolLog.log("[$TAG] step 5: encrypted OPTIONS * on the same TCP connection")
        val channel = RtspChannel(input, output, writeKey, readKey)
        val req =
            "OPTIONS * RTSP/1.0\r\n" +
                "CSeq: 0\r\n" +
                "Apple-Challenge: SdX9kFJVxgKVMFof/Znj4Q\r\n" +
                "\r\n"
        channel.sendFrame(req.toByteArray(Charsets.UTF_8))
        ProtocolLog.log("[$TAG] encrypted OPTIONS sent (${req.length}B plaintext)")
        val plain = channel.readFrame()
        val text = String(plain, Charsets.UTF_8)
        val statusLine = text.lineSequence().firstOrNull() ?: "<empty>"
        ProtocolLog.log("[$TAG] encrypted response: $statusLine")
        ProtocolLog.log("[$TAG] step 5: OPTIONS answered — pairing established")
        return Established(socket, channel, secret, socket.localAddress.hostAddress)
    }

    private fun openSocket(host: String, port: Int): Socket {
        val socket = Socket()
        try {
            socket.connect(InetSocketAddress(host, port), 8000)
            socket.soTimeout = 12000
        } catch (e: Exception) {
            try { socket.close() } catch (_: Exception) {}
            throw PairingFailed("TCP connect", e.message ?: e.javaClass.simpleName)
        }
        return socket
    }

    fun pairSetupWithPin(
        host: String,
        port: Int,
        identity: HapSession.ControllerIdentity,
        pinProvider: () -> String?,
    ): HapSession.PairCredentials {
        ProtocolLog.log("[$TAG] PIN pair-setup: TCP connect $host:$port")
        val socket = openSocket(host, port)
        val input = socket.getInputStream()
        val output = socket.getOutputStream()
        try {
            ProtocolLog.log("[$TAG] PIN pair-setup: POST /pair-pin-start (HKP 3)")
            val pinResp = runCatching {
                postRaw(host, input, output, "POST /pair-pin-start HTTP/1.1", ByteArray(0), hkp = 3)
            }.getOrNull()
            ProtocolLog.log(
                "[$TAG] /pair-pin-start -> ${pinResp?.statusLine ?: "<failed>"} " +
                    "— the receiver should now show a code",
            )

            ProtocolLog.log("[$TAG] PIN pair-setup: POST /pair-setup M1 (no transient flag)")
            val m1 = Tlv8.encode(
                listOf(
                    Tlv8.METHOD to byteArrayOf(0x00),
                    Tlv8.STATE to byteArrayOf(0x01),
                ),
            )
            var resp = postPairSetup(host, input, output, m1, "PIN-M1", hkp = 3)
            var entries = handlePairResponse(resp, "PIN-M1")
                ?: throw PairingFailed("PIN pair-setup (M1)", "rejected (HTTP ${resp.status})")
            val salt = Tlv8.first(entries, Tlv8.SALT)
                ?: throw PairingFailed("PIN pair-setup (M2)", "no salt TLV (0x02)")
            val bBytes = Tlv8.first(entries, Tlv8.PUBLIC_KEY)
                ?: throw PairingFailed("PIN pair-setup (M2)", "no pubkey TLV (0x03)")
            if (salt.size != 16 || bBytes.isEmpty() || bBytes.size > 384) {
                throw PairingFailed(
                    "PIN pair-setup (M2)",
                    "unexpected sizes salt=${salt.size} B=${bBytes.size}",
                )
            }

            ProtocolLog.log("[$TAG] PIN pair-setup: waiting for the code shown on the receiver")
            socket.soTimeout = 0
            val pin = try {
                pinProvider()
            } catch (e: Exception) {
                ProtocolLog.log("[$TAG] PIN pair-setup: PIN provider failed: ${e.message}")
                null
            } finally {
                try { socket.soTimeout = 12000 } catch (_: Exception) {}
            }
            if (pin.isNullOrBlank()) {
                throw PairingFailed("PIN pair-setup", "cancelled — no code entered")
            }
            ProtocolLog.log("[$TAG] PIN pair-setup: code received, running SRP")

            val eph = SrpClient.newEphemeral()
            val keys = SrpClient.compute(salt, bBytes, eph.a, pin)
            val m3 = Tlv8.encode(
                listOf(
                    Tlv8.STATE to byteArrayOf(0x03),
                    Tlv8.PUBLIC_KEY to keys.aPub,
                    Tlv8.PROOF to keys.m1,
                ),
            )
            resp = postPairSetup(host, input, output, m3, "PIN-M3", hkp = 3)

            val m4 = decodeTlv(resp.body)
            val m4Error = m4?.let { Tlv8.first(it, Tlv8.ERROR) }?.firstOrNull()?.toInt()?.and(0xFF)
            when {
                resp.status == 470 || m4Error == 0x02 ->
                    throw WrongPin("the receiver rejected that code — check it and try again")
                resp.status != 200 ->
                    throw PairingFailed("PIN pair-setup (M4)", "HTTP ${resp.status}")
                m4Error != null ->
                    throw PairingFailed(
                        "PIN pair-setup (M4)",
                        "receiver error ${Tlv8.errorName(m4Error)}",
                    )
                m4 == null ->
                    throw PairingFailed("PIN pair-setup (M4)", "response is not TLV8")
            }
            val serverProof = Tlv8.first(m4, Tlv8.PROOF)
                ?: throw PairingFailed("PIN pair-setup (M4)", "no proof TLV (0x04)")
            if (!SrpClient.verifyServerProof(keys.aPub, keys.m1, keys.k64, serverProof)) {
                ProtocolLog.log("[$TAG] PIN-M4: server proof MISMATCH")
                throw WrongPin("the receiver rejected that code — check it and try again")
            }
            ProtocolLog.log("[$TAG] PIN-M4: server proof VERIFIED")

            ProtocolLog.log("[$TAG] PIN pair-setup: M5 identity exchange")
            val m5 = Tlv8.encode(
                listOf(
                    Tlv8.STATE to byteArrayOf(0x05),
                    Tlv8.ENCRYPTED_DATA to HapSession.buildM5Encrypted(identity, keys.k64),
                ),
            )
            resp = postPairSetup(host, input, output, m5, "PIN-M5", hkp = 3)
            entries = handlePairResponse(resp, "PIN-M6")
                ?: throw PairingFailed("PIN pair-setup (M6)", "rejected (HTTP ${resp.status})")
            val encData = Tlv8.first(entries, Tlv8.ENCRYPTED_DATA)
                ?: throw PairingFailed("PIN pair-setup (M6)", "no encrypted data TLV (0x05)")
            val accessory = try {
                HapSession.parseM6Encrypted(keys.k64, encData)
            } catch (e: HapSession.HapException) {
                throw PairingFailed("PIN pair-setup (M6)", e.message ?: "identity check failed")
            }
            ProtocolLog.log(
                "[$TAG] PIN pair-setup: paired with '${accessory.identifier}' — " +
                    "credentials ready to store",
            )
            return HapSession.PairCredentials(
                accessory.ltpk, identity.seed, accessory.identifier, identity.identifier,
            )
        } finally {
            try { socket.close() } catch (_: Exception) {}
        }
    }

    fun connectVerified(
        host: String,
        port: Int,
        creds: HapSession.PairCredentials,
        identity: HapSession.ControllerIdentity,
    ): Established {
        ProtocolLog.log("[$TAG] pair-verify: TCP connect $host:$port")
        val socket = openSocket(host, port)
        val input = socket.getInputStream()
        val output = socket.getOutputStream()
        try {
            val eph = X25519.generateKeyPair()
            ProtocolLog.log("[$TAG] pair-verify: POST /pair-verify M1")
            val m1 = Tlv8.encode(
                listOf(
                    Tlv8.STATE to byteArrayOf(0x01),
                    Tlv8.PUBLIC_KEY to eph.publicKey,
                ),
            )
            var resp = postPairVerify(host, input, output, m1, "PV-M1")
            var entries = handlePairResponse(resp, "PV-M2")
                ?: throw PairingFailed("pair-verify (M2)", "rejected (HTTP ${resp.status})")
            val accessoryEph = Tlv8.first(entries, Tlv8.PUBLIC_KEY)
                ?: throw PairingFailed("pair-verify (M2)", "no public key TLV (0x03)")
            val encData = Tlv8.first(entries, Tlv8.ENCRYPTED_DATA)
                ?: throw PairingFailed("pair-verify (M2)", "no encrypted data TLV (0x05)")
            if (accessoryEph.size != 32) {
                throw PairingFailed("pair-verify (M2)", "accessory key is ${accessoryEph.size}B, want 32")
            }
            val shared = X25519.exchange(eph.privateKey, accessoryEph)
            try {
                HapSession.parseVerifyM2(creds, shared, eph.publicKey, accessoryEph, encData)
            } catch (e: HapSession.HapException) {
                throw PairingFailed("pair-verify (M2)", e.message ?: "accessory check failed")
            }
            ProtocolLog.log("[$TAG] pair-verify: accessory identity VERIFIED")

            val m3 = Tlv8.encode(
                listOf(
                    Tlv8.STATE to byteArrayOf(0x03),
                    Tlv8.ENCRYPTED_DATA to HapSession.buildVerifyM3Encrypted(
                        identity, shared, eph.publicKey, accessoryEph,
                    ),
                ),
            )
            resp = postPairVerify(host, input, output, m3, "PV-M3")
            entries = handlePairResponse(resp, "PV-M4")
                ?: throw PairingFailed("pair-verify (M4)", "rejected (HTTP ${resp.status})")
            val state = Tlv8.first(entries, Tlv8.STATE)?.firstOrNull()?.toInt()?.and(0xFF)
            if (state != 4) {
                throw PairingFailed("pair-verify (M4)", "unexpected state $state")
            }
            ProtocolLog.log("[$TAG] pair-verify: established — deriving control keys from the verify secret")
            val (writeKey, readKey) = HapSession.controlKeys(shared)
            return finishWithChannel(socket, input, output, writeKey, readKey, shared)
        } catch (e: Exception) {
            try { socket.close() } catch (_: Exception) {}
            throw e
        }
    }

    private fun decodeTlv(body: ByteArray): List<Pair<Int, ByteArray>>? =
        runCatching { Tlv8.decode(body) }.getOrNull()

    private fun m1Body(): ByteArray = Tlv8.encode(
        listOf(
            Tlv8.METHOD to byteArrayOf(0x00),
            Tlv8.STATE to byteArrayOf(0x01),

            Tlv8.FLAGS to byteArrayOf(Tlv8.FLAG_TRANSIENT_PAIRING.toByte()),
        ),
    )

    private data class HttpResp(val statusLine: String, val status: Int, val body: ByteArray)

    private fun postPairSetup(
        host: String,
        input: java.io.InputStream,
        output: java.io.OutputStream,
        body: ByteArray,
        label: String,
        hkp: Int = 4,
    ): HttpResp {
        val resp = postRaw(host, input, output, "POST /pair-setup HTTP/1.1", body, hkp)
        ProtocolLog.log(
            "[$TAG] $label -> ${resp.statusLine} (body ${resp.body.size}B) " +
                "TLV[${Tlv8.summary(runCatching { Tlv8.decode(resp.body) }.getOrElse { emptyList() })}]",
        )
        return resp
    }

    private fun postPairVerify(
        host: String,
        input: java.io.InputStream,
        output: java.io.OutputStream,
        body: ByteArray,
        label: String,
    ): HttpResp {
        val resp = postRaw(host, input, output, "POST /pair-verify HTTP/1.1", body, hkp = 3)
        ProtocolLog.log(
            "[$TAG] $label -> ${resp.statusLine} (body ${resp.body.size}B) " +
                "TLV[${Tlv8.summary(runCatching { Tlv8.decode(resp.body) }.getOrElse { emptyList() })}]",
        )
        return resp
    }

    private fun postRaw(
        host: String,
        input: java.io.InputStream,
        output: java.io.OutputStream,
        requestLine: String,
        body: ByteArray,
        hkp: Int = 4,
    ): HttpResp {
        val head =
            "$requestLine\r\n" +
                "Host: $host\r\n" +

                "User-Agent: AirPlay/550.10\r\n" +
                "X-Apple-HKP: $hkp\r\n" +
                "Content-Type: application/octet-stream\r\n" +
                "Content-Length: ${body.size}\r\n" +
                "Connection: keep-alive\r\n" +
                "\r\n"
        output.write(head.toByteArray(Charsets.UTF_8))
        output.write(body)
        output.flush()
        return readHttpResponse(input)
    }

    private fun readHttpResponse(input: java.io.InputStream): HttpResp {
        val headBuf = ByteArrayOutputStream()
        val window = ByteArray(4)
        var filled = 0
        while (true) {
            val b = input.read()
            if (b < 0) throw java.io.EOFException("connection closed reading response head")
            headBuf.write(b)
            window[filled % 4] = b.toByte()
            filled++
            if (filled >= 4 &&
                window[(filled - 4) % 4] == '\r'.code.toByte() &&
                window[(filled - 3) % 4] == '\n'.code.toByte() &&
                window[(filled - 2) % 4] == '\r'.code.toByte() &&
                window[(filled - 1) % 4] == '\n'.code.toByte()
            ) {
                break
            }
            if (headBuf.size() > 65536) throw java.io.IOException("response head too large")
        }
        val head = String(headBuf.toByteArray(), Charsets.UTF_8)
        val lines = head.split("\r\n")
        val statusLine = lines.firstOrNull() ?: ""
        val status = statusLine.split(" ").getOrNull(1)?.toIntOrNull() ?: -1
        var contentLength = -1
        for (ln in lines.drop(1)) {
            val i = ln.indexOf(':')
            if (i > 0 && ln.substring(0, i).trim().equals("Content-Length", ignoreCase = true)) {
                contentLength = ln.substring(i + 1).trim().toIntOrNull() ?: -1
            }
        }
        if (contentLength < 0) throw java.io.IOException("no Content-Length in response ($statusLine)")
        val body = ByteArray(contentLength)
        var off = 0
        while (off < contentLength) {
            val r = input.read(body, off, contentLength - off)
            if (r < 0) throw java.io.EOFException("connection closed reading response body")
            off += r
        }
        return HttpResp(statusLine, status, body)
    }

    private fun handlePairResponse(resp: HttpResp, label: String): List<Pair<Int, ByteArray>>? {
        if (resp.status != 200) {
            ProtocolLog.log("[$TAG] $label: HTTP ${resp.status} — rejected")
            return null
        }
        val entries = runCatching { Tlv8.decode(resp.body) }.getOrElse {
            ProtocolLog.log("[$TAG] $label: body is not TLV8 (${it.message})")
            return null
        }
        val err = Tlv8.first(entries, Tlv8.ERROR)
        if (err != null && err.isNotEmpty()) {
            val code = err[0].toInt() and 0xFF
            ProtocolLog.log("[$TAG] $label: TLV error ${Tlv8.errorName(code)}")
            return null
        }
        val state = Tlv8.first(entries, Tlv8.STATE)?.firstOrNull()?.toInt()?.and(0xFF)
        if (state == null) {
            ProtocolLog.log("[$TAG] $label: no state TLV")
            return null
        }
        ProtocolLog.log("[$TAG] $label: state=$state")
        return entries
    }
}
