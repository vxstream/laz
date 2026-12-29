#!/bin/bash
# Проверка кода после R8: те же правила, но вывод в .class, чтобы запустить на JVM.
W=/var/tmp/w/apk; R=/var/tmp/w/rob; T=/var/tmp/tc; export PATH=$T/jdk/bin:$PATH; D=$(cd "$(dirname "$0")" && pwd); ROOT=$D/../..
(cd $W/cls && rm -f ../app.jar && zip -qr0 ../app.jar .); (cd $W/rcls && rm -f ../r.jar && zip -qr0 ../r.jar .)
[ "$1" = skip ] || java -Xmx1150m -Xss4m -XX:+UseSerialGC -cp $T/r8.jar com.android.tools.r8.R8 --release --classfile --thread-count 2 --lib $T/platform/android.jar --lib $T/platform/core-for-system-modules.jar --pg-conf $ROOT/app/rules.pro --pg-conf $W/rules.pro --pg-conf $W/aapt.pro --output $R/min.jar $W/app.jar $W/r.jar $(cat $W/cp.txt) > $R/min.log 2>&1 || { tail -5 $R/min.log; exit 1; }
RB=$(grep -vE "kotlin|compose" $R/robo.txt | paste -sd:); EX=$(grep -E "tracing|lifecycle-common|concurrent" $W/cp.txt | paste -sd:)
CP=$R/min.jar:$RB:$EX:$T/platform/android.jar; mkdir -p $R/sm && javac -nowarn -d $R/sm -cp $CP $D/Smoke.java 2>&1 | grep error
java -Xmx1000m -XX:+UseSerialGC -XX:TieredStopAtLevel=1 -Dstdout.encoding=UTF-8 -Djava.library.path=/var/tmp/tc/host -Djava.io.tmpdir=/var/tmp/gotmp -Drobolectric.offline=true -Drobolectric.dependency.dir=$R/sdk --add-opens java.base/java.lang=ALL-UNNAMED --add-opens java.base/java.util=ALL-UNNAMED --add-opens java.base/java.io=ALL-UNNAMED --add-opens java.base/java.net=ALL-UNNAMED -cp $R/cfg:$R/sm:$CP org.junit.runner.JUnitCore Smoke 2>&1 | grep -vE "^\s+at (org.junit|java.base|jdk\.|org.robolectric)" | head -60
