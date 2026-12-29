#!/bin/sh
set -eu

# 用法：mirrors.sh [apt-mirror-host]
# 例如：mirrors.sh mirrors.aliyun.com
# 空参数表示不修改 apt 源。

mirror="${1:-}"
if [ -z "$mirror" ]; then
    exit 0
fi

for f in /etc/apt/sources.list /etc/apt/sources.list.d/*.sources; do
    [ -f "$f" ] || continue
    sed -i \
        -e "s|deb.debian.org|$mirror|g" \
        -e "s|security.debian.org|$mirror|g" \
        -e "s|archive.ubuntu.com|$mirror|g" \
        -e "s|security.ubuntu.com|$mirror|g" \
        "$f"
done
