# 目标机前置条件

离线目标机除 Docker 镜像外，还需要准备以下内容。

## 1. Docker 运行时

目标机未安装 Docker 时，需要提前准备离线安装包。以 Ubuntu/Debian 为例：

```text
containerd.io_*.deb
docker-ce_*.deb
docker-ce-cli_*.deb
docker-buildx-plugin_*.deb
docker-compose-plugin_*.deb
```

RHEL / Rocky / AlmaLinux 使用对应的 `.rpm` 包。

也可以使用发行版自带的 Docker，但必须提供 Compose V2：

```bash
docker compose version
```

本目录的 Compose 使用了 `pull_policy: never`，需要 Docker Compose V2（通常由 `docker-compose-plugin` 提供）。

## 2. 基础命令

建议确认目标机有：

```text
sh, tar, gzip, sha256sum, base64, sed, awk, grep, openssl
```

首次配置需要 Python 3 和 bcrypt，可在联网机器上生成后安全传输。

## 3. 内核参数

Elasticsearch 需要：

```bash
sudo sysctl -w vm.max_map_count=262144
```

永久生效：

```bash
sudo cp system/99-elasticsearch.conf /etc/sysctl.d/
sudo sysctl --system
```

## 4. 资源

建议至少：

```text
CPU：4 核
内存：8 GB
磁盘：20 GB 可用
```

如果同时运行 PDF/Office 转换、Chromium 或大量并发工作台任务，需要相应增加内存和磁盘。

## 5. 端口

默认只需要目标机放行：

```text
8080/tcp
```

MySQL 3306、Redis 6379、Elasticsearch 9200、后端 8001 都只在 Compose 内部网络使用。

## 6. 可选：外部服务

以下服务不属于本离线包，需要单独准备或使用外部实例：

- 模型服务（OpenAI 兼容接口、Ollama 等）
- MCP 服务（SSE / Streamable HTTP）
- 旧版 Office 转 PDF 服务（Gotenberg 风格）
- PDF 转 HTML 服务
- Dify 工作流

如果这些服务使用内部 CA 签发的 HTTPS 证书，还需要把 CA 证书放入后端容器的信任链，或在对应客户端配置中信任。
