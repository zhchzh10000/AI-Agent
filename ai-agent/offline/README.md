# 离线部署

在与目标机架构相同的联网构建机上，按 [根目录部署说明](../../README.md) 完成在线构建。在 `ai-agent/docker` 目录执行以下命令，导出前后端、含 IK 的 Elasticsearch、MySQL 和 Redis 镜像。

```sh
cd ../offline
SKIP_SANDBOX=1 sh scripts/save-images.sh
```

确认 `images` 中包含五个 tar 包和 `SHA256SUMS`。将整个 `offline` 目录复制到装有 Docker 和 Compose 插件的目标机。不要将镜像归档或本地配置提交到 Git。

在目标机的 `offline` 目录中使用已安装 bcrypt 的 Python 3 初始化。若目标机缺少依赖，可在联网机的 `offline` 目录运行 `init-env.py`，通过安全渠道一并传输生成的 `.env` 和 `init/08-admin.sql`，并跳过目标机的初始化命令。

```sh
sh scripts/load-images.sh
python3 init-env.py
docker compose config --quiet
docker compose up -d --no-build --pull never
docker compose ps
```

使用 `admin` 和初始化时设置的密码访问 http://127.0.0.1:8080/ 。已有数据卷不会重新执行初始化 SQL，升级前备份配置和数据，按版本核对 `sql-migrations`。远程访问、模型配置和排错见根目录 README。
