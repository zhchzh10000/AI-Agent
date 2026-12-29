# 初始化 SQL

本目录会在 MySQL 数据卷为空时自动执行：

```text
01-schema.sql                       建表语句（含技能可见性、公开申请与审核相关表）
02-core-seed.sql                    管理员、菜单、字典、系统参数、岗位等基础数据
03-ai-seed.sql                      内置工作台技能及技能文件
04-workbench-skill-permissions.sql  技能上传/删除/公开申请/审核/下架权限菜单及角色授权
05-general-agent.sql                通用智能体类型/范围字段、配置表（含工作模式字段）、会话快照、逐轮来源与 general_kb 初始化
06-general-agent-menu.sql           通用问答/设置/审计菜单、know:general:work 按钮权限与管理员授权
07-site-menu.sql                    系统管理 → 站点外观菜单与管理员授权
```

数据库名由 `.env` 的 `DB_NAME` 决定，默认 `ai_agent`。

注意：

- 只会初始化空库；已有 `mysql-data` 卷不会重复执行；
- 已有业务库请导入数据库备份，不要使用本目录的 seed；
- 空库已包含 `../sql-migrations/` 中的全部字段、表和权限，不需要再执行这些增量脚本；
- 旧库升级按需执行 `../sql-migrations/` 下的脚本（不是全部幂等，执行前先备份并确认字段尚未存在）：
  - `alter_workbench_external_skill.sql`：外部技能目录字段；
  - `alter_workbench_skill_file_binary.sql`：docx 二进制字段；
  - `alter_workbench_skill_visibility.sql`：技能私有/公开字段与公开申请表/日志表；
  - `ai_workbench_skill_permissions.sql`：技能上传与公开审核菜单权限；
  - `ai_general_agent.sql`、`ai_general_agent_menu.sql`：通用智能体类型/范围、配置表、会话快照与菜单权限（按顺序执行）；`general_kb` 初始为 `status=close、enabled=0、work_mode_enabled=0`，工作模式权限为 `know:general:work`；
  - `alter_ai_general_agent_schedule.sql`：通用智能体定时任务开关 `ai_general_agent_config.schedule_enabled`（在 `ai_general_agent.sql` 之后执行，可重复执行）；
  - `alter_ai_model_multimodal.sql`：对话模型多模态开关 `ai_model.is_multimodal`；
  - `alter_ai_agent_logo.sql`：智能体 Logo 字段 `ai_agent.logo`；
  - `alter_ai_agent_publish_button.sql`：发布页按钮字段 `publish_button_text/url/visible`（要求 `sentence_cite_enabled` 列已存在）；
  - `system_site_menu.sql`：系统管理 → 站点外观菜单与管理员授权（站点名称、Logo 维护）；
  - `ai_scheduled_task.sql`：定时任务表 `ai_scheduled_task`、`ai_scheduled_task_run`（建表已包含 `mode`、`workbench_run_id`）；
  - `alter_ai_scheduled_task_mode.sql`：仅旧库已有 `ai_scheduled_task` 表时执行，补充 `mode`、`workbench_run_id` 及索引（与 `ai_scheduled_task.sql` 二选一）；
  - `ai_scheduled_task_proposal.sql`：工作模式自然语言创建定时任务草案表 `ai_scheduled_task_proposal`；
- 管理员账号为 `admin`。执行 `init-env.py` 设置密码，生成的 `08-admin.sql` 仅在空库初始化时生效。
