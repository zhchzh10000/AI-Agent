#!/bin/sh
set -eu

cd "$(dirname "$0")/.."

if ! command -v docker >/dev/null 2>&1; then
    echo "[ERROR] 未找到 docker 命令" >&2
    exit 1
fi

mkdir -p images

# 目标环境不启用 sandbox profile 时，可用 SKIP_SANDBOX=1 跳过执行器与 runner 镜像
SKIP_SANDBOX=${SKIP_SANDBOX:-0}

# 本地构建镜像：缺失时直接报错，不再尝试 docker pull（避免误拉同名公网镜像）
LOCAL_IMAGES="ai-agent-backend:latest ai-agent-web:latest ai-agent-es:9.2.3-ik"
if [ "$SKIP_SANDBOX" = "1" ]; then
    echo "[INFO] SKIP_SANDBOX=1，跳过 agent-office-executor 与 ai-agent-runner"
else
    LOCAL_IMAGES="$LOCAL_IMAGES agent-office-executor:latest ai-agent-runner:latest"
fi

# 公共/私有仓库镜像：缺失时允许拉取
REMOTE_IMAGES="mysql:8.0 redis:7-alpine"

missing=0
for image in $LOCAL_IMAGES; do
    if ! docker image inspect "$image" >/dev/null 2>&1; then
        echo "[ERROR] 本地缺少镜像 $image（需在构建机先行构建，脚本不会自动拉取）" >&2
        missing=$((missing + 1))
    fi
done

if [ "$missing" -ne 0 ]; then
    echo "[ERROR] 请先按 README 第一节构建缺失镜像后重试。" >&2
    echo "[ERROR] 如果目标环境不启用 sandbox profile，可执行：SKIP_SANDBOX=1 ./scripts/save-images.sh" >&2
    exit 1
fi

for image in $REMOTE_IMAGES; do
    if ! docker image inspect "$image" >/dev/null 2>&1; then
        echo "[INFO] 本地不存在 $image，尝试拉取"
        if ! docker pull "$image"; then
            echo "[ERROR] 拉取 $image 失败" >&2
            exit 1
        fi
    fi
done

IMAGES="$LOCAL_IMAGES $REMOTE_IMAGES"
EXPORTED=" "

for image in $IMAGES; do
    name=$(printf '%s' "$image" | tr '/:@' '___')
    EXPORTED="$EXPORTED$name "
    echo "[INFO] 导出 $image -> images/${name}.tar"
    docker save -o "images/${name}.tar" "$image"
done

# images/ 下残留的旧版本 tar 会被一起拷走并导入，这里明确提示
for file in images/*.tar; do
    [ -e "$file" ] || continue
    name=$(basename "$file" .tar)
    case "$EXPORTED" in
        *" $name "*) ;;
        *) echo "[WARN] images/ 下存在非本次导出的镜像：$file（如不需要请删除后再打包）" >&2 ;;
    esac
done

(
    cd images
    sha256sum ./*.tar > SHA256SUMS
)

echo "[INFO] 镜像导出完成"
echo "[INFO] 请把整个 offline 目录拷贝到离线目标机"
