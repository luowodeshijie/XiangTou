#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
NDK="${ANDROID_NDK_HOME:-${ANDROID_NDK_ROOT:-$HOME/android-sdk/ndk/27.2.12479018}}"
TOOLCHAIN="$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin"
SRC="$ROOT/app/src/main/cpp"
ALAC="$SRC/alac"
OUT="$ROOT/app/src/main/jniLibs"
API=29

if [ ! -d "$TOOLCHAIN" ]; then
  echo "找不到 NDK toolchain：$TOOLCHAIN" >&2
  exit 1
fi

build() {
  local abi="$1"
  local cc="$2"
  local cxx="$3"
  local obj="$ROOT/build/native-$abi"
  mkdir -p "$OUT/$abi" "$obj"
  rm -f "$OUT/$abi/libalac.so" "$obj"/*.o
  local cflags="-O2 -fwrapv -fno-strict-aliasing -fPIC -I$ALAC -Wno-unused-parameter"
  local cxxflags="$cflags -fvisibility=hidden -std=c++17"
  "$cc" $cflags -c "$ALAC/ALACBitUtilities.c" -o "$obj/ALACBitUtilities.o"
  "$cc" $cflags -c "$ALAC/ag_enc.c" -o "$obj/ag_enc.o"
  "$cc" $cflags -c "$ALAC/dp_enc.c" -o "$obj/dp_enc.o"
  "$cc" $cflags -c "$ALAC/matrix_enc.c" -o "$obj/matrix_enc.o"
  "$cc" $cflags -c "$ALAC/EndianPortable.c" -o "$obj/EndianPortable.o"
  "$cxx" $cxxflags -c "$SRC/alac_jni.cpp" -o "$obj/alac_jni.o"
  "$cxx" $cxxflags -c "$ALAC/ALACEncoder.cpp" -o "$obj/ALACEncoder.o"
  "$cxx" -shared -static-libstdc++ -Wl,-soname,libalac.so -Wl,--build-id=none \
    "$obj"/*.o -o "$OUT/$abi/libalac.so"
  "$TOOLCHAIN/llvm-strip" --strip-unneeded "$OUT/$abi/libalac.so"
  echo "built $OUT/$abi/libalac.so"
}

build arm64-v8a \
  "$TOOLCHAIN/aarch64-linux-android${API}-clang" \
  "$TOOLCHAIN/aarch64-linux-android${API}-clang++"
build armeabi-v7a \
  "$TOOLCHAIN/armv7a-linux-androideabi${API}-clang" \
  "$TOOLCHAIN/armv7a-linux-androideabi${API}-clang++"
build x86_64 \
  "$TOOLCHAIN/x86_64-linux-android${API}-clang" \
  "$TOOLCHAIN/x86_64-linux-android${API}-clang++"
