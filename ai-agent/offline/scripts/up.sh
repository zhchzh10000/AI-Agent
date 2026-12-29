#!/bin/sh
set -eu

cd "$(dirname "$0")/.."

if ! command -v docker >/dev/null 2>&1; then
    echo "[ERROR] 未找到 docker 命令" >&2
    exit 1
fi

if docker compose version >/dev/null 2>&1; then
    COMPOSE="docker compose"
elif command -v docker-compose >/dev/null 2>&1; then
    COMPOSE="docker-compose"
else
    echo "[ERROR] 未找到 docker compose / docker-compose" >&2
    exit 1
fi

if ! docker info >/dev/null 2>&1; then
    echo "[ERROR] Docker 服务未运行，或当前用户没有访问 Docker 的权限" >&2
    exit 1
fi

if [ ! -f .env ]; then
    echo "[ERROR] 缺少 .env，请先执行 scripts/init-env.sh" >&2
    exit 1
fi

for key in WANJI_AGENT_MCP_MASTER_KEY DB_URL DB_PASSWORD DB_ROOT_PASSWORD REDIS_PASSWORD TOKEN_SECRET DRUID_LOGIN_PASSWORD; do
    value=$(awk -F= -v k="$key" '$1 == k { sub(/^[^=]*=/, ""); print; exit }' .env)
    if [ -z "$value" ]; then
        echo "[ERROR] .env 中 $key 为空，请先补全" >&2
        exit 1
    fi
done

current=$(sysctl -n vm.max_map_count 2>/dev/null || echo 0)
if [ "${current:-0}" -lt 262144 ]; then
    echo "[WARN] vm.max_map_count=$current，Elasticsearch 建议至少 262144"
    if [ "$(id -u)" -eq 0 ]; then
        sysctl -w vm.max_map_count=262144
    else
        echo "[ERROR] 请先执行：sudo sysctl -w vm.max_map_count=262144" >&2
        exit 1
    fi
fi

echo "[INFO] 启动 ai-agent 全栈"
$COMPOSE up -d

echo
$COMPOSE ps
echo
echo "[INFO] 访问地址：http://127.0.0.1:8080/"
echo "[INFO] 后端 API：http://127.0.0.1:8080/prod-api/"
