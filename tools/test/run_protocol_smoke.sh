#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
KOTLINC="${KOTLINC:-kotlinc}"
OUT="${TMPDIR:-/tmp}/xiangtou-protocol-smoke"
JAR="$OUT/protocol-smoke.jar"

rm -rf "$OUT"
mkdir -p "$OUT"

"$KOTLINC" \
    "$ROOT/app/src/main/java/com/shengqiong/glow/airplay/StartGate.kt" \
    "$ROOT/app/src/main/java/com/shengqiong/glow/airplay/AudioRtp.kt" \
    "$ROOT/app/src/main/java/com/shengqiong/glow/airplay/ChaCha20Poly1305.kt" \
    "$ROOT/app/src/main/java/com/shengqiong/glow/airplay/BplistReader.kt" \
    "$ROOT/app/src/main/java/com/shengqiong/glow/airplay/BplistWriter.kt" \
    "$ROOT/app/src/main/java/com/shengqiong/glow/airplay/RtspResponseParser.kt" \
    "$ROOT/app/src/main/java/com/shengqiong/glow/airplay/RtspFrameAssembler.kt" \
    "$ROOT/tools/test/ProtocolSmoke.kt" \
    -include-runtime -d "$JAR"

java -cp "$JAR" com.shengqiong.glow.airplay.ProtocolSmokeKt
