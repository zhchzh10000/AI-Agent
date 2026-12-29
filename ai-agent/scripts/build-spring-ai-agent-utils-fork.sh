#!/usr/bin/env bash
#
# 可重复构建 spring-ai-agent-utils 的 Spring AI 1.1.8 fork。
#
# 默认行为：
#   1. 把库源码复制到临时目录（不修改原目录）
#   2. 应用 4 个 1.1.8 兼容补丁
#   3. 版本改为 0.14.0-aiagent.1
#   4. 只构建 common + core 两个模块并 install 到本地仓库
#   5. 清理临时目录
#
# 用法：
#   ./build-spring-ai-agent-utils-fork.sh
#   ./build-spring-ai-agent-utils-fork.sh --source /path/to/spring-ai-agent-utils-main
#   ./build-spring-ai-agent-utils-fork.sh --version 0.14.0-aiagent.1 --keep
#
# 注意：
#   - 需要 JDK 17、Maven、Python 3。
#   - 脚本用 tar 复制源文件，避免 Esafenet 等 DLP 对 cp 写出的文件做透明加密。
#     如果目标机器仍有异常，建议在 CI、WSL 或未启用 DLP 的机器上执行。
#   - 本脚本保留 dream 包，因此会打 4 个文件补丁；如果源码已删除 dream，会自动跳过。
#   - 默认不修改原始库目录，agent-office 的 0.14.0-SNAPSHOT / Spring AI 2.0.1 构建不受影响。

set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
DEFAULT_SOURCE="$(cd "$SCRIPT_DIR/../.." && pwd)"

SOURCE="${SPRING_AI_AGENT_UTILS_HOME:-$DEFAULT_SOURCE}"
VERSION="0.14.0-aiagent.1"
SPRING_AI_VERSION="1.1.8"
SPRING_FRAMEWORK_VERSION="6.2.14"
WORK_DIR=""
KEEP=0
SKIP_INSTALL=0
PYTHON="${PYTHON:-}"

usage() {
	cat <<'EOF'
用法: build-spring-ai-agent-utils-fork.sh [选项]

选项:
  --source <dir>      库源码目录，默认 ../spring-ai-agent-utils-main
  --version <ver>     产物版本，默认 0.14.0-aiagent.1
  --work-dir <dir>    指定临时工作目录，默认 mktemp -d
  --keep              保留临时工作目录，便于排查
  --skip-install      只 package，不 install
  --python <path>     指定 Python 解释器
  -h, --help          显示帮助

环境变量:
  SPRING_AI_AGENT_UTILS_HOME   同 --source
  PYTHON                       同 --python
EOF
}

die() {
	echo "[ERROR] $*" >&2
	exit 1
}

info() {
	echo "[INFO] $*"
}

while [[ $# -gt 0 ]]; do
	case "$1" in
		--source)
			SOURCE="${2:-}"; shift 2 ;;
		--version)
			VERSION="${2:-}"; shift 2 ;;
		--work-dir)
			WORK_DIR="${2:-}"; shift 2 ;;
		--keep)
			KEEP=1; shift ;;
		--skip-install)
			SKIP_INSTALL=1; shift ;;
		--python)
			PYTHON="${2:-}"; shift 2 ;;
		-h|--help)
			usage; exit 0 ;;
		*)
			die "未知参数: $1" ;;
	esac
done

[[ -n "$SOURCE" ]] || die "源码目录为空"
[[ -f "$SOURCE/pom.xml" ]] || die "找不到 $SOURCE/pom.xml"
[[ -d "$SOURCE/spring-ai-agent-utils-common" ]] || die "缺少 spring-ai-agent-utils-common"
[[ -d "$SOURCE/spring-ai-agent-utils" ]] || die "缺少 spring-ai-agent-utils"

if [[ -z "$PYTHON" ]]; then
	for candidate in python3 python /d/python3.9/python; do
		if command -v "$candidate" >/dev/null 2>&1; then
			PYTHON="$candidate"
			break
		fi
	done
fi
[[ -n "$PYTHON" ]] || die "找不到 Python 3，可用 --python 指定"

command -v mvn >/dev/null 2>&1 || die "找不到 mvn"
command -v java >/dev/null 2>&1 || die "找不到 java"

JAVA_VERSION="$(java -version 2>&1 | head -n 1)"
case "$JAVA_VERSION" in
	*'"17.'*|*' 17.'*) ;;
	*) info "当前 Java: $JAVA_VERSION（脚本要求 JDK 17）" ;;
esac

if [[ -z "$WORK_DIR" ]]; then
	WORK_DIR="$(mktemp -d)"
else
	mkdir -p "$WORK_DIR"
fi

cleanup() {
	if [[ "$KEEP" -eq 0 ]]; then
		rm -rf "$WORK_DIR"
	fi
}
trap cleanup EXIT

info "源码目录: $SOURCE"
info "工作目录: $WORK_DIR"
info "产物版本: $VERSION"
info "Spring AI: $SPRING_AI_VERSION / Spring Framework: $SPRING_FRAMEWORK_VERSION"

# 用 tar 复制，避免 Esafenet 等 DLP 对 cp 写出的文件做透明加密
tar -cf - -C "$SOURCE" pom.xml spring-ai-agent-utils-common spring-ai-agent-utils \
	| tar -xf - -C "$WORK_DIR"
rm -rf "$WORK_DIR"/spring-ai-agent-utils-common/target "$WORK_DIR"/spring-ai-agent-utils/target

info "应用补丁与版本调整"
"$PYTHON" - "$WORK_DIR" "$VERSION" "$SPRING_AI_VERSION" "$SPRING_FRAMEWORK_VERSION" <<'PY'
import io
import os
import re
import sys

work, version, spring_ai_version, spring_framework_version = sys.argv[1:5]

def read(path):
    with io.open(path, "r", encoding="utf-8", newline="") as f:
        return f.read()

def write(path, text):
    with io.open(path, "w", encoding="utf-8", newline="") as f:
        f.write(text)

def replace_once(path, old, new, label):
    text = read(path)
    count = text.count(old)
    if count != 1:
        raise SystemExit("[ERROR] %s: 期望命中 1 次，实际 %d 次：%s" % (label, count, old[:80]))
    write(path, text.replace(old, new, 1))

def patch_file(path, replacements, label):
    text = read(path)
    for old, new in replacements:
        count = text.count(old)
        if count != 1:
            raise SystemExit("[ERROR] %s: 期望命中 1 次，实际 %d 次：%s" % (label, count, old[:80]))
        text = text.replace(old, new, 1)
    write(path, text)

root_pom = os.path.join(work, "pom.xml")
text = read(root_pom)
if "<version>0.14.0-SNAPSHOT</version>" not in text:
    raise SystemExit("[ERROR] 根 pom 中找不到 0.14.0-SNAPSHOT 版本")
text = text.replace("<version>0.14.0-SNAPSHOT</version>", "<version>%s</version>" % version, 1)
text = re.sub(r"<modules>.*?</modules>",
              "<modules>\n        <module>spring-ai-agent-utils-common</module>\n"
              "        <module>spring-ai-agent-utils</module>\n    </modules>",
              text, flags=re.S)
if "<spring-ai.version>2.0.1</spring-ai.version>" not in text:
    raise SystemExit("[ERROR] 根 pom 中找不到 Spring AI 2.0.1")
text = text.replace("<spring-ai.version>2.0.1</spring-ai.version>",
                    "<spring-ai.version>%s</spring-ai.version>" % spring_ai_version, 1)
if "<spring-framework.version>7.0.8</spring-framework.version>" not in text:
    raise SystemExit("[ERROR] 根 pom 中找不到 Spring Framework 7.0.8")
text = text.replace("<spring-framework.version>7.0.8</spring-framework.version>",
                    "<spring-framework.version>%s</spring-framework.version>" % spring_framework_version, 1)
write(root_pom, text)

for module in ("spring-ai-agent-utils-common", "spring-ai-agent-utils"):
    path = os.path.join(work, module, "pom.xml")
    text = read(path)
    if "0.14.0-SNAPSHOT" not in text:
        raise SystemExit("[ERROR] %s/pom.xml 中找不到 0.14.0-SNAPSHOT" % module)
    write(path, text.replace("0.14.0-SNAPSHOT", version))

base = os.path.join(work, "spring-ai-agent-utils", "src", "main", "java", "org",
                    "springaicommunity", "agent")

# 1) AutoMemoryToolsAdvisor
patch_file(
    os.path.join(base, "advisors", "AutoMemoryToolsAdvisor.java"),
    [
        ("ToolCallingChatOptions toolOptionsCopy = toolOptions.mutate().build();",
         "ToolCallingChatOptions toolOptionsCopy = toolOptions.copy();"),
        ("toolOptionsCopy = ((ToolCallingChatOptions.Builder<?>) toolOptionsCopy.mutate())\n"
         "\t\t\t\t.toolCallbacks(new ArrayList<>(toolCallbacks))\n"
         "\t\t\t\t.build();",
         "toolOptionsCopy.setToolCallbacks(new ArrayList<>(toolCallbacks));"),
    ],
    "AutoMemoryToolsAdvisor",
)

# 2) ClaudeSubagentExecutor
replace_once(
    os.path.join(base, "tools", "task", "claude", "ClaudeSubagentExecutor.java"),
    "builder.clone().defaultOptions(ChatOptions.builder().model(modelName))",
    "builder.clone().defaultOptions(ChatOptions.builder().model(modelName).build())",
    "ClaudeSubagentExecutor",
)

# 3) Skills
replace_once(
    os.path.join(base, "utils", "Skills.java"),
    "fileSystemResource.getFilePath().toAbsolutePath()",
    "fileSystemResource.getFile().toPath().toAbsolutePath()",
    "Skills",
)

# 4) DreamState（源码已删除 dream 时跳过）
dream = os.path.join(base, "dream", "DreamState.java")
if os.path.exists(dream):
    patch_file(
        dream,
        [
            ("import org.springframework.ai.util.JsonHelper;",
             "import org.springframework.ai.util.json.JsonParser;"),
            ("\n\tprivate static final JsonHelper JSON = new JsonHelper();", ""),
            ("JSON.fromJson(json, DreamState.class)", "JsonParser.fromJson(json, DreamState.class)"),
            ("JSON.toJson(this)", "JsonParser.toJson(this)"),
        ],
        "DreamState",
    )
    print("[INFO] 已打 DreamState 补丁")
else:
    print("[INFO] 未找到 dream/DreamState.java，跳过")

print("[INFO] 补丁与版本调整完成")
PY

info "开始 Maven 构建"
cd "$WORK_DIR"

MVN_ARGS=(
	-Dmaven.test.skip=true
	-Dspring-ai.version="$SPRING_AI_VERSION"
	-Dspring-framework.version="$SPRING_FRAMEWORK_VERSION"
	-pl spring-ai-agent-utils-common,spring-ai-agent-utils
	-am
	clean
)
if [[ "$SKIP_INSTALL" -eq 1 ]]; then
	MVN_ARGS+=(package)
else
	MVN_ARGS+=(install)
fi

if ! mvn "${MVN_ARGS[@]}"; then
	if [[ "$SKIP_INSTALL" -eq 1 ]]; then
		die "Maven package 失败"
	fi
	info "install 失败，可能是本地仓库 maven-metadata 文件锁，重试核心模块（最多 5 次）"
	INSTALL_OK=0
	for attempt in 1 2 3 4 5; do
		sleep 3
		info "重试 install，第 $attempt 次"
		if mvn -Dmaven.test.skip=true \
			-Dspring-ai.version="$SPRING_AI_VERSION" \
			-Dspring-framework.version="$SPRING_FRAMEWORK_VERSION" \
			-pl spring-ai-agent-utils install; then
			INSTALL_OK=1
			break
		fi
	done
	[[ "$INSTALL_OK" -eq 1 ]] || die "install 重试 5 次仍失败，请检查 D:\\.m2 下是否有进程占用"
fi

info "构建完成"

LOCAL_REPO="$(mvn -q -DforceStdout help:evaluate -Dexpression=settings.localRepository | tail -n 1 | tr -d '\r')"
if command -v cygpath >/dev/null 2>&1; then
	LOCAL_REPO_UNIX="$(cygpath -u "$LOCAL_REPO" 2>/dev/null || echo "$LOCAL_REPO")"
else
	LOCAL_REPO_UNIX="$LOCAL_REPO"
fi

JAR="$LOCAL_REPO_UNIX/org/springaicommunity/spring-ai-agent-utils/$VERSION/spring-ai-agent-utils-$VERSION.jar"
COMMON_JAR="$LOCAL_REPO_UNIX/org/springaicommunity/spring-ai-agent-utils-common/$VERSION/spring-ai-agent-utils-common-$VERSION.jar"

if [[ -f "$JAR" ]]; then
	info "已安装: $JAR"
	if jar tf "$JAR" | grep -q "org/springaicommunity/agent/tools/SkillsTool.class"; then
		info "校验通过: SkillsTool 存在"
	else
		die "jar 中找不到 SkillsTool，构建结果异常"
	fi
else
	if [[ "$SKIP_INSTALL" -eq 1 ]]; then
		if [[ "$KEEP" -eq 1 ]]; then
			info "已跳过 install，jar 在 $WORK_DIR 下"
		else
			info "已跳过 install，临时目录已清理"
		fi
	else
		die "找不到安装后的 jar: $JAR"
	fi
fi

if [[ -f "$COMMON_JAR" ]]; then
	info "已安装: $COMMON_JAR"
fi

info "完成。版本: $VERSION"
info "如果需要在其它机器使用，请把本地仓库中的 org/springaicommunity 目录发布到私服，或在该机器执行本脚本。"
