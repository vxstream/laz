#!/bin/bash
# Ставит всё для сборки в $TC (по умолчанию /var/tmp/tc): JDK, NDK, build-tools, платформу, kotlinc, R8, Xray, Maven-зависимости.
set -euo pipefail
TC=${TC:-/var/tmp/tc}; ROOT=$(cd "$(dirname "$0")/.." && pwd); mkdir -p "$TC"; cd "$TC"
G=https://dl.google.com/android/repository
get() { [ -e "$2" ] || { echo "↓ $2"; curl -fL --retry 3 -o "$2.part" "$1" && mv "$2.part" "$2"; }; }
[ -d jdk ] || { get "https://api.adoptium.net/v3/binary/latest/21/ga/linux/x64/jdk/hotspot/normal/eclipse" jdk.tgz; mkdir jdk; tar xzf jdk.tgz -C jdk --strip-components=1; rm jdk.tgz; }
[ -d android-ndk-r29 ] || { get $G/android-ndk-r29-linux.zip ndk.zip; unzip -q ndk.zip; rm ndk.zip; }
[ -d build-tools ] || { get $G/build-tools_r36.1_linux.zip bt.zip; mkdir bt; unzip -q bt.zip -d bt; mv bt/* build-tools; rm -r bt bt.zip; }
[ -d platform ] || { get $G/platform-37.1_r01.zip pl.zip; mkdir pl; unzip -q pl.zip -d pl; mv pl/* platform; rm -r pl pl.zip; }
[ -d kotlinc ] || { get https://github.com/JetBrains/kotlin/releases/download/v2.4.21/kotlin-compiler-2.4.21.zip kc.zip; unzip -q kc.zip; rm kc.zip; }
get https://dl.google.com/android/maven2/com/android/tools/r8/9.6.3/r8-9.6.3.jar r8.jar
[ -d xray ] || { git clone --depth 1 -b v26.11.9 https://github.com/XTLS/Xray-core xray; git -C xray apply "$ROOT/core/patches/xray-v26.11.9.patch"; }
mkdir -p "$ROOT/third_party"; ln -sfn "$TC/xray" "$ROOT/third_party/xray"
python3 "$ROOT/tools/resolve.py" "$ROOT/tools/deps.txt" "$TC/m2" | tail -1
echo "Готово. Дальше: tools/build-core.sh && ./build.sh"
