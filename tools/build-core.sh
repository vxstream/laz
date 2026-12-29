#!/bin/bash
# Собирает liblaz.so (Xray + Hysteria2 + JNI) под Android через NDK-clang. Без gomobile и Gradle.
set -e
TC=${TC:-/var/tmp/tc}; ROOT=$(cd "$(dirname "$0")/.." && pwd); BIN=$TC/android-ndk-r29/toolchains/llvm/prebuilt/linux-x86_64/bin
cd "$ROOT/core"
for abi in ${ABIS:-arm64-v8a armeabi-v7a}; do
  case $abi in
    arm64-v8a) A=arm64; CC=aarch64-linux-android26-clang;;
    armeabi-v7a) A=arm; export GOARM=7; CC=armv7a-linux-androideabi26-clang;;
    x86_64) A=amd64; CC=x86_64-linux-android26-clang;;
  esac
  out=$TC/jni-libs/lib/$abi; mkdir -p $out
  echo "== $abi"
  CGO_ENABLED=1 GOOS=android GOARCH=$A CC=$BIN/$CC CGO_CFLAGS="-O2" CGO_LDFLAGS="-Wl,-z,max-page-size=16384 -Wl,-z,common-page-size=16384 -Wl,-soname,liblaz.so" \
    go build -buildmode=c-shared -trimpath -buildvcs=false -ldflags="-s -w -buildid= -checklinkname=0" -o $out/liblaz.so . 
  rm -f $out/liblaz.h; ls -la $out
done
echo CORE_DONE
