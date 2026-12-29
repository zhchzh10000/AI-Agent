-- 工作台技能与产物表（Spring AI 1.1.8 工作台 MVP）
-- 说明：不复用旧 ai_skill / ai_skill_file / ai_skill_instance，便于旧技能功能下线时直接删旧表。

CREATE TABLE IF NOT EXISTS `ai_workbench_skill` (
  `id`             BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键',
  `name`           VARCHAR(64) NOT NULL COMMENT '技能目录名，全局唯一',
  `display_name`   VARCHAR(128) NOT NULL COMMENT '展示名',
  `description`    VARCHAR(1024) DEFAULT NULL COMMENT '描述',
  `source`         VARCHAR(16) NOT NULL COMMENT 'BUILTIN/IMPORTED/GENERATED/EXTERNAL',
  `external_path`  VARCHAR(512) DEFAULT NULL COMMENT '外部技能绝对目录，仅 EXTERNAL',
  `version`        VARCHAR(32) NOT NULL DEFAULT '0.1.0' COMMENT '版本',
  `requires_mcp`   VARCHAR(512) DEFAULT NULL COMMENT '依赖的 MCP 服务，逗号分隔',
  `produces_files` TINYINT NOT NULL DEFAULT 0 COMMENT '是否产出文件',
  `status`         VARCHAR(16) NOT NULL DEFAULT 'active' COMMENT 'active/disabled',
  `del_flag`       CHAR(1) NOT NULL DEFAULT '0' COMMENT '0正常 1删除',
  `create_by`      VARCHAR(64) DEFAULT NULL,
  `create_time`    DATETIME DEFAULT NULL,
  `update_by`      VARCHAR(64) DEFAULT NULL,
  `update_time`    DATETIME DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_wb_skill_name` (`name`, `del_flag`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='工作台技能目录';

CREATE TABLE IF NOT EXISTS `ai_workbench_skill_file` (
  `id`           BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键',
  `skill_id`     BIGINT NOT NULL COMMENT '技能ID',
  `file_path`    VARCHAR(512) NOT NULL COMMENT '虚拟路径，如 /SKILL.md',
  `file_content` MEDIUMTEXT COMMENT '文本文件内容',
  `file_data`    LONGBLOB COMMENT '二进制文件内容，例如 docx 模板',
  PRIMARY KEY (`id`),
  KEY `idx_wb_skill_file` (`skill_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='工作台技能包文件';

CREATE TABLE IF NOT EXISTS `ai_workbench_skill_instance` (
  `id`             BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键',
  `user_key`       VARCHAR(64) NOT NULL COMMENT '用户标识',
  `skill_id`       BIGINT NOT NULL COMMENT '技能ID',
  `workspace_path` VARCHAR(512) DEFAULT NULL COMMENT '相对 profile 的工作区路径',
  `enabled`        TINYINT NOT NULL DEFAULT 1 COMMENT '用户级启用开关',
  `status`         VARCHAR(16) NOT NULL DEFAULT 'active' COMMENT 'active/removed',
  `del_flag`       CHAR(1) NOT NULL DEFAULT '0' COMMENT '0正常 1删除',
  `create_time`    DATETIME DEFAULT NULL,
  `update_time`    DATETIME DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_wb_instance` (`user_key`, `skill_id`, `del_flag`),
  KEY `idx_wb_instance_user` (`user_key`, `status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='工作台用户技能实例';

CREATE TABLE IF NOT EXISTS `ai_agent_artifact` (
  `id`          BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键',
  `run_key`     VARCHAR(36) DEFAULT NULL COMMENT '运行ID',
  `session_id`  BIGINT NOT NULL COMMENT '会话ID',
  `message_id`  BIGINT DEFAULT NULL COMMENT '消息ID',
  `name`        VARCHAR(255) NOT NULL COMMENT '文件名',
  `rel_path`    VARCHAR(1024) NOT NULL COMMENT '相对会话工作区的路径',
  `mime`        VARCHAR(128) DEFAULT NULL COMMENT 'MIME 类型',
  `size`        BIGINT DEFAULT 0 COMMENT '文件大小',
  `action`      VARCHAR(16) DEFAULT 'created' COMMENT 'created/overwritten/edited',
  `create_time` DATETIME DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_agent_artifact_session` (`session_id`),
  KEY `idx_agent_artifact_run` (`run_key`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='工作台产物索引';
