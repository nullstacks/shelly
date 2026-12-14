#!/bin/bash
set -eu
cd "$(dirname "$0")"
clang="${ANDROID_NDK_HOME:?Set ANDROID_NDK_HOME to NDK r27d}/toolchains/llvm/prebuilt/linux-x86_64/bin/clang"
out="${1:-../app/src/main/jniLibs}"
for pair in arm64-v8a:aarch64 armeabi-v7a:armv7a x86:i686 x86_64:x86_64; do
  abi=${pair%:*}
  mkdir -p "$out/$abi"
  "$clang" -Wall --target="${pair#*:}-linux-android26" -O2 -fPIC -shared -Wl,-z,max-page-size=16384 -Wl,-z,defs -o "$out/$abi/libshellypty.so" pty.c
done
