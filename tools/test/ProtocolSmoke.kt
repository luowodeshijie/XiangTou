package com.shengqiong.glow.airplay

import com.shengqiong.glow.StartGate
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

private var checks = 0

private fun check(condition: Boolean, message: String) {
    checks++
    if (!condition) throw AssertionError(message)
}

private fun expectFailure(name: String, block: () -> Unit) {
    checks++
    if (runCatching(block).isSuccess) {
        throw AssertionError("$name: expected failure")
    }
}

private fun readBe64(bytes: ByteArray, offset: Int): ULong {
    var value = 0UL
    for (i in 0 until 8) {
        value = (value shl 8) or (bytes[offset + i].toULong() and 0xFFUL)
    }
    return value
}

private fun testStartGate() {
    val gate = StartGate(2)
    check(!gate.awaitAllReady(10), "gate must not open with zero arrivals")
    gate.arrive()
    check(!gate.awaitAllReady(10), "gate must wait for all expected arrivals")
    gate.arrive()
    check(gate.awaitAllReady(1_000), "gate must open after all arrivals")
    gate.open(123456789L)
    check(gate.awaitStart() == 123456789L, "gate must return the opened epoch")

    val interrupted = StartGate(1)
    val result = AtomicLong(-1L)
    val interruptFlag = AtomicBoolean(false)
    val thread = Thread {
        result.set(interrupted.awaitStart())
        interruptFlag.set(Thread.currentThread().isInterrupted)
    }
    thread.start()
    Thread.sleep(50)
    thread.interrupt()
    thread.join(1_000)
    check(result.get() == 0L, "interrupted awaitStart must return 0")
    check(interruptFlag.get(), "interrupt flag must be preserved")
}

private fun testAudioRtp() {
    check(AudioRtp.framesDue(0) == 0L, "no frames at t=0")
    check(AudioRtp.framesDue(1_000_000_000) == 44_100L, "one second must be 44100 frames")
    check(AudioRtp.framesDue(500_000_000) == 22_050L, "half second must be 22050 frames")
    check(AudioRtp.latencyFor(44_100) == 11_025, "legacy latency must be a quarter second")
    check(AudioRtp.nativeLatencyFor(44_100) == 88_200, "native latency must be two seconds")
    check(AudioRtp.performanceLatencyFor(44_100) == 11_025, "performance must be 250ms")
    check(AudioRtp.ultraLatencyFor(44_100) == 8_820, "ultra single must be 200ms")
    check(AudioRtp.ultraLatencyFor(44_100, true) == 9_922, "ultra multi must be 225ms")

    val header = AudioRtp.rtpHeader(0x1234, 0x01020304L, 0x0A0B0C0DL, true)
    check(header.size == 12, "RTP header length")
    check(header[0] == 0x80.toByte(), "RTP version")
    check(header[1] == 0xE0.toByte(), "first packet marker/payload type")
    check(header[2] == 0x12.toByte() && header[3] == 0x34.toByte(), "RTP sequence")
    check(header[4] == 0x01.toByte() && header[7] == 0x04.toByte(), "RTP timestamp")
    check(header[8] == 0x0A.toByte() && header[11] == 0x0D.toByte(), "RTP SSRC")
    check(AudioRtp.rtpHeader(1, 0, 0, false)[1] == 0x60.toByte(), "later packet payload type")

    val sync = AudioRtp.syncPacket(
        first = true,
        rtpNow = 44_100,
        latency = 11_025,
        curNtp = 0x1122334455667788UL,
    )
    check(sync.size == 20, "sync packet length")
    check(sync[0] == 0x90.toByte() && sync[1] == 0xD4.toByte(), "sync packet header")
    check(sync[2] == 0x00.toByte() && sync[3] == 0x07.toByte(), "sync packet type")
    check(
        sync[4] == 0x00.toByte() && sync[5] == 0x00.toByte() &&
            sync[6] == 0x81.toByte() && sync[7] == 0x33.toByte(),
        "sync packet rtp time minus latency",
    )
    check(
        sync[16] == 0x00.toByte() && sync[17] == 0x00.toByte() &&
            sync[18] == 0xAC.toByte() && sync[19] == 0x44.toByte(),
        "sync packet rtp now",
    )

    val request = ByteArray(32)
    for (i in 0 until 8) request[24 + i] = (0x11 + i).toByte()
    val now = 0x1122334455667788UL
    val timing = AudioRtp.timingResponse(request, now)
    check(timing.size == 32, "timing response length")
    check(timing[1] == 0xD3.toByte(), "timing response type")
    check(timing[2] == 0x00.toByte() && timing[3] == 0x07.toByte(), "timing response payload")
    for (i in 0 until 8) {
        check(timing[8 + i] == request[24 + i], "timing originate timestamp echo")
    }
    check(readBe64(timing, 16) == now, "timing receive timestamp")
    check(readBe64(timing, 24) == now, "timing send timestamp")

    val ts = 1_000_000UL
    val roundTrip = AudioRtp.ntp2ts(AudioRtp.ts2ntp(ts, 44_100), 44_100)
    val drift = if (roundTrip > ts) roundTrip - ts else ts - roundTrip
    check(drift <= 2UL, "NTP/timestamp round trip drift too large: $drift")
    check(AudioRtp.ts2ntp(11_025UL, 44_100) == 0x40000000UL, "quarter second NTP fraction")
    check(
        AudioRtp.syncNtp(1_000_000UL, 1_000UL, 12_025UL, 44_100) ==
            1_000_000UL + 0x40000000UL,
        "sync NTP calculation",
    )
}

private fun testAudioEncryption() {
    val key = ByteArray(32) { it.toByte() }
    val header = ByteArray(12) { (0xA0 + it).toByte() }
    val payload = ByteArray(32) { (it * 3).toByte() }
    val sealed = AudioRtp.encryptAudioPayload(key, 7L, header, payload)
    check(sealed.size == payload.size + 16 + 8, "encrypted payload length")

    val nonce12 = ByteArray(12)
    sealed.copyInto(nonce12, 4, sealed.size - 8, sealed.size)
    val cipherAndTag = sealed.copyOfRange(0, sealed.size - 8)
    val aad = header.copyOfRange(4, 12)
    val opened = ChaCha20Poly1305.open(key, nonce12, cipherAndTag, aad)
    check(opened != null && opened.contentEquals(payload), "audio payload must round trip")

    val tampered = cipherAndTag.copyOf()
    tampered[0] = (tampered[0].toInt() xor 1).toByte()
    check(
        ChaCha20Poly1305.open(key, nonce12, tampered, aad) == null,
        "tampered audio payload must fail authentication",
    )
}

private fun testBplist() {
    val encoded = BplistWriter.write(
        mapOf(
            "name" to "xiangtou",
            "count" to 42L,
            "enabled" to true,
        )
    )
    val top = BplistReader.read(encoded) as BplistReader.Val.Dict
    check(top.str("name") == "xiangtou", "bplist string round trip")
    check(top.int("count") == 42L, "bplist int round trip")

    expectFailure("too short bplist") { BplistReader.read(ByteArray(41)) }
    val badHeader = ByteArray(42)
    "bplist00".toByteArray().copyInto(badHeader)
    expectFailure("bad bplist header") { BplistReader.read(badHeader) }
    expectFailure("truncated bplist") {
        BplistReader.read(encoded.copyOfRange(0, encoded.size - 4))
    }
}

private fun testRtspResponseParser() {
    val normal = (
        "RTSP/1.0 200 OK\r\n" +
            "CSeq: 7\r\n" +
            "Content-Length: 5\r\n" +
            "\r\n" +
            "hello"
        ).toByteArray(Charsets.ISO_8859_1)
    val parsed = RtspResponseParser.parse(normal)
    check(parsed.status == 200, "RTSP status")
    check(parsed.headers["cseq"] == "7", "RTSP header")
    check(parsed.body.contentEquals("hello".toByteArray()), "RTSP body")

    val noBody = "RTSP/1.0 500 Internal Server Error\r\nCSeq: 8\r\n\r\n"
        .toByteArray(Charsets.ISO_8859_1)
    val failed = RtspResponseParser.parse(noBody)
    check(failed.status == 500, "RTSP error status")
    check(failed.body.isEmpty(), "RTSP error body")

    val shorter = (
        "RTSP/1.0 200 OK\r\nContent-Length: 99\r\n\r\nabc"
        ).toByteArray(Charsets.ISO_8859_1)
    check(
        RtspResponseParser.parse(shorter).body.contentEquals("abc".toByteArray()),
        "parser must not over-read a short body",
    )

    val bplist = "bplist00".toByteArray() + ByteArray(24) { it.toByte() }
    val bare = RtspResponseParser.parse(bplist)
    check(bare.bareBplist, "bare bplist detection")
    check(bare.status == 200, "bare bplist status")
    check(bare.body.contentEquals(bplist), "bare bplist body")

    val garbage = "not an rtsp response".toByteArray()
    val malformed = RtspResponseParser.parse(garbage)
    check(malformed.status == -1, "malformed status must be -1")
    check(malformed.body.isEmpty(), "malformed body must be empty")
}

private fun testRtspFrameAssembler() {
    val frames = ArrayDeque(
        listOf(
            "RTSP/1.0 200 OK\r\nContent-Length: 5\r\n\r\nhe".toByteArray(),
            "llo".toByteArray(),
        )
    )
    val splitMessages = mutableListOf<String>()
    val assembled = RtspFrameAssembler(
        readFrame = { frames.removeFirst() },
        onSplit = { splitMessages.add(it) },
    ).read()
    check(
        assembled.contentEquals(
            "RTSP/1.0 200 OK\r\nContent-Length: 5\r\n\r\nhello".toByteArray()
        ),
        "RTSP response split across frames",
    )
    check(splitMessages.size == 1, "split callback must fire once")

    val bareFrames = ArrayDeque(listOf("bplist00".toByteArray() + ByteArray(8)))
    val bare = RtspFrameAssembler(readFrame = { bareFrames.removeFirst() }).read()
    check(bare.size == 16, "bare bplist must return directly")

    val emptyBodyFrames = ArrayDeque(
        listOf("RTSP/1.0 204 No Content\r\nCSeq: 9\r\n\r\n".toByteArray())
    )
    val emptyBody = RtspFrameAssembler(readFrame = { emptyBodyFrames.removeFirst() }).read()
    check(
        emptyBody.contentEquals("RTSP/1.0 204 No Content\r\nCSeq: 9\r\n\r\n".toByteArray()),
        "zero-length body must complete at header end",
    )
}

fun main() {
    testStartGate()
    testAudioRtp()
    testAudioEncryption()
    testBplist()
    testRtspResponseParser()
    testRtspFrameAssembler()
    println("protocol-smoke: $checks checks passed")
}
