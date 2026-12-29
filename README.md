# AI-Agent

AI-Agent 提供智能体对话、知识库检索、工具与技能管理、工作台和定时任务。后端使用 Java 17 和 Spring Boot，前端使用 Vue 2。首次部署可以用 Docker Compose 在一台机器上启动整套服务。

| 目录 | 用途 |
| --- | --- |
| [ai-agent](ai-agent) | 后端 Maven 工程，启动模块为 `ai-admin` |
| [ai-agent-web](ai-agent-web) | 前端源码、生产构建配置和 Nginx 反向代理 |
| [ai-agent/docker](ai-agent/docker) | 在线构建、环境变量模板和空库初始化脚本 |
| [ai-agent/offline](ai-agent/offline) | 离线镜像导出、导入脚本和增量 SQL |

## 用 Docker Compose 部署

准备 Git、运行 Linux 容器的 Docker、Docker Compose 插件和 Python 3（含 venv、pip）。首次构建需要访问镜像仓库、Maven、npm、PyPI、Chromium 下载站和 IK 插件站点。默认使用本地执行器，无须另装沙箱服务。

### 1. 获取代码

```sh
git clone https://github.com/zhchzh10000/AI-Agent.git
cd AI-Agent/ai-agent/docker
docker compose version
docker info
```

下文的部署命令均在 `ai-agent/docker` 下执行。保留前后端的同级目录结构，Compose 会从 `../../ai-agent-web` 构建前端。

### 2. 初始化配置和管理员密码

仅全新安装执行一次。Linux、macOS 或 WSL 下运行以下命令。

```sh
python3 -m venv .venv
.venv/bin/python -m pip install bcrypt
.venv/bin/python init-env.py
```

Windows PowerShell 下改用以下命令。

```powershell
python -m venv .venv
.\.venv\Scripts\python.exe -m pip install bcrypt
.\.venv\Scripts\python.exe init-env.py
```

按提示输入两次 `admin` 密码，使用 12–20 位可见 ASCII 字符，不含空格。脚本生成以下两个本地文件，发现已有文件时会停止。

- `.env` 保存随机生成的 MySQL、Redis、Druid 密码、JWT 签名密钥和 MCP 主密钥。请加密备份，换掉 MCP 主密钥会导致已保存的认证头无法解密。
- `init/08-admin.sql` 只保存管理员密码的 BCrypt 哈希。MySQL 首次初始化时将其写入管理员记录。没有这一步，初始管理员无法登录。

两个文件均已加入 Git 忽略列表。请勿上传或分享。配置项见 [环境变量模板](ai-agent/docker/.env.example)。端口占用时在 `.env` 中增加 `WEB_PORT=8081`，下文访问地址也改用新端口。修改 `DB_NAME` 时同步修改 `DB_URL` 中的数据库名。

### 3. 构建并启动

```sh
docker compose config --quiet
docker compose up -d --build
docker compose ps
```

MySQL、Redis 和 Elasticsearch 健康后，后端才会启动。前端等待后端的 8001 端口可用。首次启动时，MySQL 会按文件名顺序执行 [初始化 SQL](ai-agent/docker/init)。已有数据卷不会重复执行，重建容器也不会重置密码。

默认使用 `Dockerfile.backend.standalone` 和随仓库提供的 `fork-artifacts`。Elasticsearch 镜像基于 [Elastic 9.2.3](https://www.docker.elastic.co/r/elasticsearch/elasticsearch:9.2.3)，构建时安装同版本的 [IK 中文分词插件](https://github.com/infinilabs/analysis-ik#how-to-install)。

### 4. 检查服务并完成首次对话

1. 确认 `docker compose ps` 中的 `mysql`、`redis`、`elasticsearch`、`backend`、`frontend` 均为 `healthy`。
2. 打开 [本机登录页](http://127.0.0.1:8080/)，用 `admin` 和刚才设置的密码登录。若系统提示修改初始密码，请按提示完成。也可打开 [验证码接口](http://127.0.0.1:8080/prod-api/captchaImage) 检查 Nginx 和后端是否连通，正常应返回 JSON。
3. 在「模型管理」新增对话模型，填写服务商、模型名、容器可访问的 API 地址和所需密钥。容器内的 `localhost` 指向容器自身。使用 Docker Desktop 上的宿主机模型时，可尝试 `host.docker.internal`。
4. 在「智能体管理」创建智能体，选择已配置的模型并发起测试对话。使用知识库前还需要配置嵌入模型、创建知识库并导入文档。空库不含模型密钥、业务知识库或会话记录。内置通用问答初始关闭。

## 远程访问和数据保护

默认只监听宿主机 `127.0.0.1:8080`。远程部署时，在自己电脑上执行下面的命令并保持连接，将 `user@server` 替换为服务器登录地址，再打开本机登录页。

```sh
ssh -N -L 8080:127.0.0.1:8080 user@server
```

多人使用时，可在服务器上用带 HTTPS 和访问控制的反向代理转发到本机 8080 端口。保留 `/prod-api/` 和 `/profile/` 路径，流式对话需要禁用代理缓冲。请勿直接开放数据库、Redis 或 Elasticsearch 端口。默认工作台在后端容器内执行任务，只向受信任的用户开放执行权限。可选 `sandbox` 模式需要另外提供执行器和 runner 镜像。

## 维护与排错

```sh
# 查看启动日志
docker compose logs --tail=100 mysql redis elasticsearch backend frontend

# 暂停和恢复，保留容器与数据
docker compose stop
docker compose start

# 备份后再更新，先检查该版本是否需要执行增量 SQL
git pull --ff-only
docker compose up -d --build
```

备份时保留 `.env`、数据库和 `ai-agent-data` 中的工作区文件，并按实际使用情况备份 `es-data` 和 `redis-data`。`docker compose down -v` 会删除数据卷，请勿用它排查已有环境。

| 现象 | 检查方法 |
| --- | --- |
| 构建时找不到前端或 JAR | 确认完整克隆了仓库，保留前端的 `package-lock.json` 和后端的 `docker/fork-artifacts`。 |
| Elasticsearch 一直不健康 | 查看 `docker compose logs elasticsearch`，按日志检查内存、宿主机 `vm.max_map_count` 和 IK 版本。执行 `docker compose exec elasticsearch bin/elasticsearch-plugin list` 检查插件。 |
| 登录页打不开或接口返回 502 | 查看 `docker compose ps` 和 `docker compose logs backend`，确认数据库初始化完成、密钥已生成，后端已经监听 8001。 |
| 新部署无法登录 | 检查 MySQL 日志中是否执行了 `08-admin.sql`。已有库请按 [管理员重置说明](ai-agent/docker/init/README.md) 处理，重新运行初始化脚本不会更新已有数据库。 |
| 对话没有输出 | 确认模型地址从后端容器可达，核对模型名、凭据和代理缓冲设置。 |

离线环境请按 [离线部署说明](ai-agent/offline/README.md) 准备镜像。
