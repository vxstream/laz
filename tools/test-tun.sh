#!/bin/bash
# Собирает проверку туннеля: Linux-реализацию TUN подменяем андроидной (она просто читает переданный fd).
set -e
TC=${TC:-/var/tmp/tc}; ROOT=$(cd "$(dirname "$0")/.." && pwd); T=${T:-/var/tmp/w/test}; mkdir -p $T
sed 's|//go:build android|//go:build linux \&\& !android|' $TC/xray/proxy/tun/tun_android.go > $T/tun_linux.go
echo "{\"Replace\":{\"$TC/xray/proxy/tun/tun_linux.go\":\"$T/tun_linux.go\",\"$ROOT/third_party/xray/proxy/tun/tun_linux.go\":\"$T/tun_linux.go\"}}" > $T/overlay.json
cd $ROOT/core && go test -tags laztun -overlay $T/overlay.json -c -o $T/tun.test .
