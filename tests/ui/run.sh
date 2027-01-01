#!/bin/bash
# Скриншоты экранов: ./run.sh [имя,имя]. ROBOLECTRIC_OFFLINE=false позволяет скачать SDK в CI.
set -u
W=/var/tmp/w/apk; R=/var/tmp/w/rob; T=/var/tmp/tc; export PATH=$T/jdk/bin:$PATH; L=$T/kotlinc/lib; D=$(cd "$(dirname "$0")" && pwd); ROOT=$(cd "$D/../.." && pwd)
mkdir -p "$R/cp" "$R/out" "$R/cfg/com/android/tools" "${ROBOLECTRIC_DEPENDENCY_DIR:-$R/sdk}" /var/tmp/gotmp
if [ ! -f "$R/cp.ok" ]; then
  : > "$R/robo.txt"
  for f in $(cat "$T/robo/files.txt"); do
    n=$(basename "$f"); g=${n%__*}
    if grep -q "/$g" "$W/cp.txt" "$T/m2/files.txt"; then continue; fi
    case $f in
      *.aar) mkdir -p "$R/cp/$g"; unzip -oq "$f" classes.jar -d "$R/cp/$g" && echo "$R/cp/$g/classes.jar" ;;
      *) echo "$f" ;;
    esac
  done >> "$R/robo.txt"
  touch "$R/cp.ok"
fi
printf "android_merged_manifest=$W/AndroidManifest.xml\nandroid_resource_apk=$W/base.apk\nandroid_merged_assets=$ROOT/app/assets\nandroid_custom_package=app.laz\n" > "$R/cfg/com/android/tools/test_config.properties"
CP=$W/cls:$W/rcls:$(paste -sd: "$W/cp.txt"):$(paste -sd: "$R/robo.txt")

if [ "$D/Shots.kt" -nt "$R/k.ok" ] || [ "$D/E2E.kt" -nt "$R/k.ok" ] || [ "$D/TvFocus.kt" -nt "$R/k.ok" ] || [ "$W/cls" -nt "$R/k.ok" ]; then
  rm -rf "$R/kt"
  if ! java -Xmx900m -cp "$L/kotlin-compiler.jar:$L/kotlin-stdlib.jar:$L/kotlin-script-runtime.jar:$L/kotlin-reflect.jar:$L/kotlinx-coroutines-core-jvm.jar:$L/annotations-13.0.jar" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -kotlin-home "$T/kotlinc" -no-stdlib -no-reflect -jvm-target 17 -nowarn -Xplugin="$L/compose-compiler-plugin.jar" -cp "$CP:$T/platform/android.jar" -d "$R/kt" "$D"/*.kt > "$R/kotlin.log" 2>&1; then
    cat "$R/kotlin.log"; exit 1
  fi
  touch "$R/k.ok"
fi
ROBO_PROPS=(-Drobolectric.offline="${ROBOLECTRIC_OFFLINE:-true}" -Drobolectric.logging=stderr)
if [ "${ROBOLECTRIC_OFFLINE:-true}" != false ]; then
  ROBO_PROPS+=("-Drobolectric.dependency.dir=${ROBOLECTRIC_DEPENDENCY_DIR:-$R/sdk}")
fi
SHOTS=${1:-} java -Xmx1100m -XX:+UseSerialGC -XX:TieredStopAtLevel=1 -Dstdout.encoding=UTF-8 -Djava.io.tmpdir=/var/tmp/gotmp -Drobolectric.pixelCopyRenderMode=hardware "${ROBO_PROPS[@]}" --add-opens java.base/java.lang=ALL-UNNAMED --add-opens java.base/java.util=ALL-UNNAMED --add-opens java.base/java.io=ALL-UNNAMED --add-opens java.base/java.net=ALL-UNNAMED -cp "$R/cfg:$R/kt:$CP:$T/platform/android.jar" org.junit.runner.JUnitCore "${T_CLASS:-Shots}" > "$R/test.log" 2>&1
status=$?
if [ "$status" -ne 0 ]; then
  grep -E -A35 -B8 'AssertionError|FAILURES!!!|Tests run:|Caused by:|^e: ' "$R/test.log" | head -300
else
  grep -vE "ImeTracker|InsetsController|enableOnBack|LifecycleMonitor|WindowOnBack|OverlayConfig|^\s+at (org.junit|java.base|jdk\.|org.robolectric)" "$R/test.log" | head -${LINES_MAX:-40}
fi
exit $status
