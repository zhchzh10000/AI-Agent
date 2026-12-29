#!/bin/sh
set -eu

# 支持 Docker secret 文件注入；直接环境变量优先
if [ -z "${WANJI_AGENT_MCP_MASTER_KEY:-}" ] && [ -n "${WANJI_AGENT_MCP_MASTER_KEY_FILE:-}" ]; then
    WANJI_AGENT_MCP_MASTER_KEY="$(cat "${WANJI_AGENT_MCP_MASTER_KEY_FILE}")"
    export WANJI_AGENT_MCP_MASTER_KEY
fi

if [ -z "${WANJI_AGENT_MCP_MASTER_KEY:-}" ]; then
    echo "[ERROR] WANJI_AGENT_MCP_MASTER_KEY 未设置（32 字节 Base64）" >&2
    exit 1
fi

LOG_PATH="${LOG_PATH:-/data/ai-agent/logs}"
if ! mkdir -p "$LOG_PATH" 2>/dev/null || [ ! -w "$LOG_PATH" ]; then
    echo "[ERROR] 日志目录不可写: $LOG_PATH（请检查挂载目录权限，容器用户 UID 10001）" >&2
    exit 1
fi

# 工作区根目录：必须与 application.yml 中的 wanji.profile 保持一致。
# 如需临时覆盖，可在 .env 或 docker run 中显式设置 WANJI_PROFILE。
WANJI_PROFILE="${WANJI_PROFILE:-/data/ai-agent/data}"
if ! mkdir -p "$WANJI_PROFILE" 2>/dev/null || [ ! -w "$WANJI_PROFILE" ]; then
    echo "[ERROR] 工作区目录不可写: $WANJI_PROFILE（请检查挂载目录权限，容器用户 UID 10001）" >&2
    exit 1
fi
if [ "$WANJI_PROFILE" != "/data/ai-agent/uploadPath" ] && [ -d /data/ai-agent/uploadPath ]; then
    echo "[WARN] 检测到旧工作区目录 /data/ai-agent/uploadPath，请确认历史文件是否已迁移到 $WANJI_PROFILE" >&2
fi
echo "[INFO] 工作区目录: $WANJI_PROFILE"

exec java -Dlog.path="$LOG_PATH" ${JAVA_OPTS:-} \
    -Dfile.encoding=UTF-8 \
    -jar /app/ai-admin.jar \
    --wanji.profile="$WANJI_PROFILE" \
    "$@"
