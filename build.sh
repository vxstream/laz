#!/bin/bash
# Сборка APK без Gradle: aapt2 → javac(R) → kotlinc → r8 → zip → zipalign → apksigner.
# TC=папка с инструментами (см. README). MODE=debug — быстрый прогон только компиляции.
set -euo pipefail
ROOT=$(cd "$(dirname "$0")" && pwd); TC=${TC:-/var/tmp/tc}; W=${W:-/var/tmp/w/apk}; BT=$TC/build-tools; AJ=$TC/platform/android.jar
export JAVA_HOME=$TC/jdk PATH=$TC/jdk/bin:$PATH TMPDIR=${TMPDIR:-/var/tmp}
VC=${VC:-11}; VN=${VN:-1.9.1}; MINSDK=26; STAGE=${1:-all}
mkdir -p "$W"
prep() { # распаковка aar → classes.jar + res
  [ -f "$W/prep.ok" ] && return; rm -rf "$W/lib" "$W/flat"; mkdir -p "$W/lib" "$W/flat"; : > "$W/rules.pro"; : > "$W/cp.txt"; : > "$W/rpk.txt"
  while read -r f; do n=$(basename "$f"); n=${n%.*}
    case $f in *.jar) echo "$f" >> "$W/cp.txt";; *.aar)
      d="$W/lib/$n"; mkdir -p "$d"; unzip -oq "$f" -d "$d"
      [ -f "$d/classes.jar" ] && echo "$d/classes.jar" >> "$W/cp.txt"; for j in "$d"/libs/*.jar; do [ -f "$j" ] && echo "$j" >> "$W/cp.txt"; done
      [ -f "$d/proguard.txt" ] && { echo "# $n"; cat "$d/proguard.txt"; echo; } >> "$W/rules.pro"
      if [ -d "$d/res" ] && [ -n "$(find "$d/res" -type f | head -1)" ]; then "$BT/aapt2" compile --legacy --dir "$d/res" -o "$W/flat/$n.zip"; fi
      p=$(grep -o 'package="[^"]*"' "$d/AndroidManifest.xml" | head -1 | cut -d'"' -f2); [ -s "$d/R.txt" ] && echo "$p" >> "$W/rpk.txt";; esac
  done < "$TC/m2/files.txt"
  for j in $(cat "$W/cp.txt"); do unzip -p "$j" 'META-INF/proguard/*' 'META-INF/com.android.tools/r8/*' 2>/dev/null >> "$W/rules.pro" || true; echo >> "$W/rules.pro"; done
  touch "$W/prep.ok"; }
res() { rm -rf "$W/gen"; mkdir -p "$W/gen" "$W/rcls"
  "$BT/aapt2" compile --dir "$ROOT/app/res" -o "$W/app.zip"
  python3 "$ROOT/tools/merge_manifest.py" "$ROOT/app/AndroidManifest.xml" "$W/lib" "$W/AndroidManifest.xml"
  "$BT/aapt2" link -I "$AJ" --manifest "$W/AndroidManifest.xml" --min-sdk-version $MINSDK --target-sdk-version 36 --version-code $VC --version-name "$VN" \
    --auto-add-overlay --java "$W/gen" --extra-packages "$(sort -u "$W/rpk.txt" | paste -sd:)" --proguard "$W/aapt.pro" -A "$ROOT/app/assets" \
    -o "$W/base.apk" $(printf -- '-R %s ' "$W"/flat/*.zip) -R "$W/app.zip"
  rm -rf "$W/rcls"; mkdir -p "$W/rcls"; find "$W/gen" -name '*.java' > "$W/rsrc.txt"; javac -nowarn --release 17 -d "$W/rcls" @"$W/rsrc.txt"; }
code() { rm -rf "$W/cls"; mkdir -p "$W/cls"
  CP=$(paste -sd: "$W/cp.txt"):$AJ:$W/rcls; L=$TC/kotlinc/lib
  java -Xmx${KHEAP:-1050m} -Xss4m -XX:+UseSerialGC -cp "$L/kotlin-compiler.jar:$L/kotlin-stdlib.jar:$L/kotlin-script-runtime.jar:$L/kotlin-reflect.jar:$L/kotlinx-coroutines-core-jvm.jar:$L/annotations-13.0.jar" \
    org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -kotlin-home "$TC/kotlinc" -no-stdlib -no-reflect -jvm-target 17 -module-name laz -nowarn \
    -Xplugin="$L/compose-compiler-plugin.jar" -Xplugin="$L/kotlinx-serialization-compiler-plugin.jar" \
    -opt-in=androidx.compose.material3.ExperimentalMaterial3Api -opt-in=androidx.compose.material3.ExperimentalMaterial3ExpressiveApi -opt-in=androidx.compose.foundation.ExperimentalFoundationApi -opt-in=androidx.compose.foundation.layout.ExperimentalLayoutApi \
    -cp "$CP" -d "$W/cls" $(find "$ROOT/app/src" -name '*.kt'); }
dex() { (cd "$W/cls" && rm -f ../app.jar && zip -qr0 ../app.jar .); (cd "$W/rcls" && rm -f ../r.jar && zip -qr0 ../r.jar .)
  rm -rf "$W/dex"; mkdir -p "$W/dex"
  java -Xmx${RHEAP:-1150m} -Xss4m -XX:+UseSerialGC -cp "$TC/r8.jar" com.android.tools.r8.R8 --release --min-api $MINSDK --thread-count 2 --lib "$AJ" --lib "$TC/platform/core-for-system-modules.jar" \
    --pg-conf "$ROOT/app/rules.pro" --pg-conf "$W/rules.pro" --pg-conf "$W/aapt.pro" --pg-map-output "$W/mapping.txt" --output "$W/dex" "$W/app.jar" "$W/r.jar" $(cat "$W/cp.txt") > "$W/r8.log" 2>&1 || { grep -v "does not match" "$W/r8.log" | tail -30; exit 1; }; ls -la "$W/dex"; }
pack() { # $1=имя $2..=abi
  out=$1; shift; rm -rf "$W/st"; mkdir -p "$W/st/lib" "$W/st/META-INF/services"; cp "$W/base.apk" "$W/u.apk"; cp "$W"/dex/*.dex "$W/st/"; for a in "$@"; do cp -r "$TC/jni-libs/lib/$a" "$W/st/lib/"; done
  for j in $(cat "$W/cp.txt"); do unzip -q -o "$j" "META-INF/services/kotlinx.coroutines.internal.MainDispatcherFactory" -d "$W/st" 2>/dev/null || true; unzip -q -o "$j" "META-INF/services/kotlinx.coroutines.CoroutineExceptionHandler" -d "$W/st" 2>/dev/null || true; done
  (cd "$W/st" && zip -q9 -r ../u.apk . ); "$BT/zipalign" -f -P 16 4 "$W/u.apk" "$W/a.apk"
  mkdir -p "$ROOT/release"; java -Xmx300m -jar "$BT/lib/apksigner.jar" sign --ks "$ROOT/keys/laz.jks" --ks-pass file:"$ROOT/keys/pass" --ks-key-alias laz --v1-signing-enabled false --v2-signing-enabled true --v3-signing-enabled true --out "$out" "$W/a.apk"
  rm -f "$out.idsig"; java -Xmx300m -jar "$BT/lib/apksigner.jar" verify --verbose --min-sdk-version $MINSDK "$out" | head -6; ls -la "$out"; }
case $STAGE in
  prep) prep;; res) prep; res;; code) code;; dex) dex;; pack) pack "$ROOT/release/Laz-$VN.apk" arm64-v8a armeabi-v7a;;
  all) prep; res; code; dex; pack "$ROOT/release/Laz-$VN.apk" arm64-v8a armeabi-v7a;;
esac
