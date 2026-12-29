#!/bin/sh
set -eu

cd "$(dirname "$0")/.."

if ! command -v docker >/dev/null 2>&1; then
    echo "[ERROR] 未找到 docker 命令" >&2
    exit 1
fi

if [ -f images/SHA256SUMS ]; then
    echo "[INFO] 校验镜像文件完整性"
    (
        cd images
        sha256sum -c SHA256SUMS
    )
fi

found=0

for file in images/*.tar; do
    [ -e "$file" ] || continue
    found=1
    echo "[INFO] 导入 $file"
    docker load -i "$file"
done

for file in images/*.tar.gz images/*.tgz; do
    [ -e "$file" ] || continue
    found=1
    echo "[INFO] 导入 $file"
    gzip -dc "$file" | docker load
done

if [ "$found" -eq 0 ]; then
    echo "[ERROR] images 目录下没有 .tar/.tar.gz 镜像文件" >&2
    exit 1
fi

echo "[INFO] 当前相关镜像："
docker image ls | grep -E 'ai-agent|mysql|redis|my-es' || true
