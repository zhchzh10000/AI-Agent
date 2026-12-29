-- 工作台 MCP 服务与用户偏好
CREATE TABLE IF NOT EXISTS `ai_mcp_server` (
  `id`               BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键',
  `name`             VARCHAR(64) NOT NULL COMMENT '唯一名称，用于工具前缀 mcp_<name>_<tool>',
  `display_name`     VARCHAR(128) NOT NULL COMMENT '展示名',
  `description`      VARCHAR(512) DEFAULT NULL COMMENT '用途说明',
  `transport`        VARCHAR(32) NOT NULL DEFAULT 'streamable-http' COMMENT 'streamable-http / sse',
  `url`              VARCHAR(1024) NOT NULL COMMENT '服务地址，http/https',
  `auth_header_name` VARCHAR(64) DEFAULT 'Authorization' COMMENT '认证请求头名',
  `auth_header_value` VARCHAR(2048) DEFAULT NULL COMMENT '认证请求头值；仅管理员可见',
  `tools_include`    VARCHAR(2048) DEFAULT NULL COMMENT '允许暴露的工具名，逗号分隔；空为全部',
  `enabled`          TINYINT NOT NULL DEFAULT 1 COMMENT '全局启用开关',
  `del_flag`         CHAR(1) NOT NULL DEFAULT '0',
  `create_by`        VARCHAR(64) DEFAULT NULL,
  `create_time`      DATETIME DEFAULT NULL,
  `update_by`        VARCHAR(64) DEFAULT NULL,
  `update_time`      DATETIME DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_mcp_name` (`name`, `del_flag`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='工作台 MCP 服务配置';

CREATE TABLE IF NOT EXISTS `ai_mcp_user_preference` (
  `id`             BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键',
  `user_key`       VARCHAR(64) NOT NULL COMMENT '用户标识',
  `server_id`      BIGINT NOT NULL COMMENT 'MCP 服务 ID',
  `enabled`        TINYINT NOT NULL DEFAULT 1 COMMENT '用户级启用开关',
  `disabled_tools` VARCHAR(2048) DEFAULT NULL COMMENT '用户禁用的工具名，逗号分隔',
  `create_time`    DATETIME DEFAULT NULL,
  `update_time`    DATETIME DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_mcp_user_server` (`user_key`, `server_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='工作台 MCP 用户偏好';
