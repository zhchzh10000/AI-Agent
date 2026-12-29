# ai-agent 数据库初始化

本目录用于全新环境的 MySQL 初始化，文件按顺序执行：

| 文件 | 内容 |
|---|---|
| `01-schema.sql` | 71 张业务/系统表的建表语句，仅结构（通用智能体配置表由 `05` 创建） |
| `02-core-seed.sql` | 管理员、最小部门、菜单、字典、系统参数、岗位等基础数据 |
| `03-ai-seed.sql` | 内置/公共工作台技能及技能文件 |
| `04-workbench-skill-permissions.sql` | 工作台技能上传/删除/公开申请/审核/下架权限菜单及角色授权 |
| `05-general-agent.sql` | 通用智能体：`ai_agent` 类型/范围字段、配置表（含工作模式工具策略/并发/配额字段）、会话快照、逐轮来源；初始化 `general_kb`（close + disabled，`work_mode_enabled=0`） |
| `06-general-agent-menu.sql` | 通用问答/设置/审计菜单、`know:general:work` 工作模式按钮权限与管理员授权 |
| `07-site-menu.sql` | 「系统管理 → 站点外观」菜单与管理员授权（站点名称、Logo 维护） |

## 使用方式

### Docker Compose

`docker/docker-compose.yml` 已把本目录挂载到 MySQL 初始化目录：

```yaml
  mysql:
    volumes:
      - ./init:/docker-entrypoint-initdb.d:ro
```

在 `ai-agent/docker` 下执行 `docker compose up -d` 时，MySQL 容器会在 **数据目录为空** 的情况下，按文件名顺序自动执行：

```text
01-schema.sql
02-core-seed.sql
03-ai-seed.sql
04-workbench-skill-permissions.sql
05-general-agent.sql
06-general-agent-menu.sql
07-site-menu.sql
08-admin.sql   （由 init-env.py 在本地生成）
```

数据库名由 `.env` 中的 `DB_NAME`（默认 `ai_agent`）决定，应用连接串 `DB_URL` 必须指向同一个库。

MySQL 官方镜像只会在数据目录为空时执行这些脚本。已有 `mysql-data` 卷不会重复执行；需要重新初始化空库时，必须先删除数据卷（会丢失全部数据）。

### MySQL 官方镜像 / 手动挂载

如果单独启动 MySQL，可把本目录挂载到初始化目录：

```yaml
services:
  mysql:
    image: mysql:8.0
    environment:
      MYSQL_DATABASE: ai_agent
      MYSQL_ROOT_PASSWORD: ******
    volumes:
      - mysql-data:/var/lib/mysql
      - ./init:/docker-entrypoint-initdb.d:ro
```

### 手动执行

```bash
mysql -h <host> -u root -p <database> < 01-schema.sql
mysql -h <host> -u root -p <database> < 02-core-seed.sql
mysql -h <host> -u root -p <database> < 03-ai-seed.sql
mysql -h <host> -u root -p <database> < 04-workbench-skill-permissions.sql
mysql -h <host> -u root -p <database> < 05-general-agent.sql
mysql -h <host> -u root -p <database> < 06-general-agent-menu.sql
mysql -h <host> -u root -p <database> < 07-site-menu.sql
mysql -h <host> -u root -p <database> < 08-admin.sql
08-admin.sql   （由 init-env.py 在本地生成）
```

> `05-general-agent.sql` 创建的 `general_kb` 初始为 `status=close、enabled=0`，不会对外开放；试点或全量激活请在管理端完成相关配置。

建议按上述顺序执行。`01-schema.sql` 使用 `CREATE TABLE IF NOT EXISTS`，不会删除已有表；但本目录整体只适用于空库，已有业务库请勿直接执行。

## 初始管理员

- 用户名：`admin`
- 密码：在执行 init-env.py 时自行设置，首次登录后请立即修改
- `pwd_update_date` 为空，配合 `sys.account.initPasswordModify=1`，登录后会提示修改初始密码

如需重置管理员密码，可使用 BCrypt 哈希：

```sql
UPDATE sys_user
SET password = '<bcrypt-hash>',
    pwd_update_date = NULL
WHERE user_name = 'admin';
```

## 不包含的内容

以下数据不会进入初始化 SQL，需要在部署后配置或由业务导入：

- 模型配置与 API Key；
- 智能体；
- 知识库、文档、chunk；
- 会话、消息、运行审计；
- MCP 服务与认证头；
- 测试用户、测试部门、测试角色授权；
- `sys_oper_log`、`sys_logininfor` 等日志。

这样避免把真实组织、业务数据、模型密钥和 MCP 凭据带入新环境。
