#!/usr/bin/env bash

set -euo pipefail

SDK="${ANDROID_SDK:-${ANDROID_SDK_ROOT:-$HOME/android-sdk}}"
BT="${BUILD_TOOLS:-$SDK/build-tools/36.0.0}"
PLATFORM="${ANDROID_PLATFORM_JAR:-$SDK/platforms/android-36/android.jar}"
export JAVA_HOME="${JAVA_HOME:-$HOME/android/jdk-17.0.21.1+2}"
export PATH="$JAVA_HOME/bin:$PATH"

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"
OUT="$ROOT/build"
APK_NAME="${APK_NAME:-XiangTou.apk}"
VERSION_CODE="${VERSION_CODE:-115}"
VERSION_NAME="${VERSION_NAME:-1.6.0}"
KOTLIN_SRC="$ROOT/app/src/main/java/com/shengqiong/glow/airplay"
KOTLIN_OUT="$OUT/kotlin"
KOTLIN_STDLIB="$ROOT/tools/lib/kotlin-stdlib.jar"
SHIZUKU_LIB="$ROOT/tools/lib/shizuku"
SHIZUKU_CLASSPATH="$SHIZUKU_LIB/shizuku-api-13.1.5.jar:$SHIZUKU_LIB/shizuku-aidl-13.1.5.jar:$SHIZUKU_LIB/shizuku-shared-13.1.5.jar:$SHIZUKU_LIB/shizuku-provider-13.1.5.jar:$SHIZUKU_LIB/shizuku-annotation-1.7.1.jar"
KOTLINC="${KOTLINC:-/tmp/kotlinc/bin/kotlinc}"

rm -rf "$OUT"
mkdir -p "$OUT/gen" "$OUT/classes" "$OUT/dex" "$OUT/kotlin"

echo "==> aapt2 compile"
"$BT/aapt2" compile --dir "$ROOT/app/src/main/res" -o "$OUT/res.zip"

echo "==> aapt2 link"
"$BT/aapt2" link \
  -o "$OUT/base.apk" \
  -I "$PLATFORM" \
  --manifest "$ROOT/app/src/main/AndroidManifest.xml" \
  --java "$OUT/gen" \
  --custom-package com.shengqiong.glow \
  --min-sdk-version 29 \
  --target-sdk-version 36 \
  --version-code "$VERSION_CODE" \
  --version-name "$VERSION_NAME" \
  --exclude-sources \
  "$OUT/res.zip"

echo "==> kotlinc（应用内部 AirPlay 协议层）"
if [ ! -x "$KOTLINC" ]; then
  echo "找不到 kotlinc：$KOTLINC" >&2
  echo "请设置 KOTLINC 环境变量，或在 /tmp 解压 Kotlin 2.1.0 编译器。" >&2
  exit 1
fi
find "$KOTLIN_SRC" -name '*.kt' > "$OUT/kotlin-sources.txt"
"$KOTLINC" -nowarn -Xno-source-debug-extension -classpath "$PLATFORM" -d "$KOTLIN_OUT" @"$OUT/kotlin-sources.txt"

echo "==> javac"
find "$ROOT/app/src/main/java" "$OUT/gen" -name '*.java' > "$OUT/sources.txt"
javac -g:none -encoding UTF-8 -source 8 -target 8 -Xlint:-options \
  -bootclasspath "$PLATFORM:$BT/core-lambda-stubs.jar" \
  -classpath "$PLATFORM:$KOTLIN_OUT:$KOTLIN_STDLIB:$SHIZUKU_CLASSPATH" \
  -d "$OUT/classes" @"$OUT/sources.txt"

echo "==> dex"
find "$OUT/classes" "$KOTLIN_OUT" -name '*.class' > "$OUT/classes.txt"
echo "$KOTLIN_STDLIB" >> "$OUT/classes.txt"
for jar in "$SHIZUKU_LIB"/*.jar; do
  case "$jar" in
    *shizuku-annotation-*) continue ;;
  esac
  echo "$jar" >> "$OUT/classes.txt"
done
"$BT/d8" --release --min-api 29 --lib "$PLATFORM" \
  --output "$OUT/dex" @"$OUT/classes.txt"
echo "==> package"
cp "$OUT/base.apk" "$OUT/unsigned.apk"
(cd "$OUT" && zip -q -j unsigned.apk dex/classes*.dex)
if [ -d "$ROOT/app/src/main/jniLibs" ]; then
  rm -rf "$OUT/lib"
  mkdir -p "$OUT/lib"
  cp -R "$ROOT/app/src/main/jniLibs/." "$OUT/lib/"
  (cd "$OUT" && zip -q -r unsigned.apk lib)
fi
"$BT/zipalign" -f -p 4 "$OUT/unsigned.apk" "$OUT/aligned.apk"

KS="${SIGNING_KEY:-}"
STORE_PASS="${SIGNING_STORE_PASS:-}"
KEY_PASS="${SIGNING_KEY_PASS:-$STORE_PASS}"
if [ -z "$KS" ] || [ ! -f "$KS" ]; then
  echo "未提供签名密钥。请设置 SIGNING_KEY 指向 JKS 文件。" >&2
  exit 1
fi
if [ -z "$STORE_PASS" ]; then
  echo "未提供签名密码。请设置 SIGNING_STORE_PASS。" >&2
  exit 1
fi

echo "==> sign"
"$BT/apksigner" sign --ks "$KS" --ks-pass "pass:$STORE_PASS" --key-pass "pass:$KEY_PASS" \
  --v1-signing-enabled true --v2-signing-enabled true --v3-signing-enabled true \
  --out "$ROOT/$APK_NAME" "$OUT/aligned.apk"
"$BT/apksigner" verify --print-certs "$ROOT/$APK_NAME" | head -3

echo "==> done: $ROOT/$APK_NAME"
ls -lh "$ROOT/$APK_NAME"
