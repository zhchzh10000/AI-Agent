SET NAMES utf8mb4;

-- ============================================================================
-- 通用智能体入口：数据模型与初始化（MySQL）
--
-- 执行顺序：先执行本脚本，再发布支持 GENERAL 的后端，最后按上线单执行激活脚本。
-- 本脚本只创建关闭状态的内置记录，避免旧后端把 general_kb 当作普通公开智能体。
-- 幂等说明：新增列均先查 information_schema，再执行 DDL；初始化使用 NOT EXISTS。
-- ============================================================================

-- 1) ai_agent 增加智能体类型与范围模式
SET @has_agent_type := (
    SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'ai_agent' AND COLUMN_NAME = 'agent_type'
);
SET @ddl := IF(@has_agent_type = 0,
    'ALTER TABLE `ai_agent` ADD COLUMN `agent_type` VARCHAR(16) NOT NULL DEFAULT ''NORMAL'' COMMENT ''智能体类型：NORMAL普通 GENERAL通用'' AFTER `sentence_cite_enabled`',
    'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @has_scope_mode := (
    SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'ai_agent' AND COLUMN_NAME = 'scope_mode'
);
SET @ddl := IF(@has_scope_mode = 0,
    'ALTER TABLE `ai_agent` ADD COLUMN `scope_mode` VARCHAR(16) NOT NULL DEFAULT ''FIXED'' COMMENT ''知识库范围模式：FIXED固定 DYNAMIC动态'' AFTER `agent_type`',
    'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 2) 通用智能体配置表
CREATE TABLE IF NOT EXISTS `ai_general_agent_config` (
    `id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '主键',
    `agent_id` bigint(20) NOT NULL COMMENT '通用智能体ID，关联 ai_agent.id',
    `enabled` tinyint(1) NOT NULL DEFAULT '0' COMMENT '是否启用：0停用 1启用',
    `default_model_id` bigint(20) DEFAULT NULL COMMENT '默认对话模型 ai_model.id',
    `system_prompt` text COMMENT '追加系统提示词',
    `web_search_enabled` tinyint(1) NOT NULL DEFAULT '0' COMMENT '联网检索：0关闭且不展示 1开放并展示',
    `web_search_default` tinyint(1) NOT NULL DEFAULT '0' COMMENT '联网检索默认状态：0关 1开',
    `include_shared` tinyint(1) NOT NULL DEFAULT '1' COMMENT '是否包含共享给本部门的知识库：0否 1是',
    `max_kb_ids` int(11) NOT NULL DEFAULT '20' COMMENT '单次最多选择知识库数',
    `work_mode_enabled` tinyint(1) NOT NULL DEFAULT '0' COMMENT '是否开放工作模式：0否 1是',
    `schedule_enabled` tinyint(1) NOT NULL DEFAULT '0' COMMENT '是否允许通用智能体定时任务：0否 1是',
    `work_mode_tool_policy` varchar(16) NOT NULL DEFAULT 'REMOTE_SANDBOX' COMMENT '工作模式工具策略：REMOTE_SANDBOX/DISABLED',
    `work_mode_require_remote_executor` tinyint(1) NOT NULL DEFAULT '1' COMMENT '是否强制远程执行器',
    `work_mode_max_concurrent_runs` int(11) NOT NULL DEFAULT '1' COMMENT '工作模式单用户并发上限',
    `work_mode_global_max_concurrent_runs` int(11) NOT NULL DEFAULT '10' COMMENT '工作模式全局并发上限',
    `work_mode_max_session_disk_bytes` bigint(20) NOT NULL DEFAULT '536870912' COMMENT '工作模式单会话磁盘配额（字节）',
    `work_mode_max_user_disk_bytes` bigint(20) NOT NULL DEFAULT '2147483648' COMMENT '工作模式单用户磁盘配额（字节）',
    `create_time` datetime DEFAULT CURRENT_TIMESTAMP,
    `update_time` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    `update_by` varchar(64) DEFAULT '',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_agent_id` (`agent_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='通用智能体配置表';

-- 2.0) 存量库补充定时任务开关（幂等）
SET @has_schedule_enabled := (
    SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'ai_general_agent_config' AND COLUMN_NAME = 'schedule_enabled'
);
SET @ddl := IF(@has_schedule_enabled = 0,
    'ALTER TABLE `ai_general_agent_config` ADD COLUMN `schedule_enabled` tinyint(1) NOT NULL DEFAULT ''0'' COMMENT ''是否允许通用智能体定时任务：0否 1是'' AFTER `work_mode_enabled`',
    'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 2.1) 存量库补充工作模式字段（幂等）
SET @has_wm_tool_policy := (
    SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'ai_general_agent_config' AND COLUMN_NAME = 'work_mode_tool_policy'
);
SET @ddl := IF(@has_wm_tool_policy = 0,
    'ALTER TABLE `ai_general_agent_config` ADD COLUMN `work_mode_tool_policy` varchar(16) NOT NULL DEFAULT ''REMOTE_SANDBOX'' COMMENT ''工作模式工具策略：REMOTE_SANDBOX/DISABLED'' AFTER `work_mode_enabled`',
    'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @has_wm_require_remote := (
    SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'ai_general_agent_config' AND COLUMN_NAME = 'work_mode_require_remote_executor'
);
SET @ddl := IF(@has_wm_require_remote = 0,
    'ALTER TABLE `ai_general_agent_config` ADD COLUMN `work_mode_require_remote_executor` tinyint(1) NOT NULL DEFAULT ''1'' COMMENT ''是否强制远程执行器'' AFTER `work_mode_tool_policy`',
    'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @has_wm_max_user := (
    SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'ai_general_agent_config' AND COLUMN_NAME = 'work_mode_max_concurrent_runs'
);
SET @ddl := IF(@has_wm_max_user = 0,
    'ALTER TABLE `ai_general_agent_config` ADD COLUMN `work_mode_max_concurrent_runs` int(11) NOT NULL DEFAULT ''1'' COMMENT ''工作模式单用户并发上限'' AFTER `work_mode_require_remote_executor`',
    'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @has_wm_max_global := (
    SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'ai_general_agent_config' AND COLUMN_NAME = 'work_mode_global_max_concurrent_runs'
);
SET @ddl := IF(@has_wm_max_global = 0,
    'ALTER TABLE `ai_general_agent_config` ADD COLUMN `work_mode_global_max_concurrent_runs` int(11) NOT NULL DEFAULT ''10'' COMMENT ''工作模式全局并发上限'' AFTER `work_mode_max_concurrent_runs`',
    'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @has_wm_session_bytes := (
    SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'ai_general_agent_config' AND COLUMN_NAME = 'work_mode_max_session_disk_bytes'
);
SET @ddl := IF(@has_wm_session_bytes = 0,
    'ALTER TABLE `ai_general_agent_config` ADD COLUMN `work_mode_max_session_disk_bytes` bigint(20) NOT NULL DEFAULT ''536870912'' COMMENT ''工作模式单会话磁盘配额（字节）'' AFTER `work_mode_global_max_concurrent_runs`',
    'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @has_wm_user_bytes := (
    SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'ai_general_agent_config' AND COLUMN_NAME = 'work_mode_max_user_disk_bytes'
);
SET @ddl := IF(@has_wm_user_bytes = 0,
    'ALTER TABLE `ai_general_agent_config` ADD COLUMN `work_mode_max_user_disk_bytes` bigint(20) NOT NULL DEFAULT ''2147483648'' COMMENT ''工作模式单用户磁盘配额（字节）'' AFTER `work_mode_max_session_disk_bytes`',
    'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 3) ai_chat_session 增加通用配置快照，并统一 source 非空
SET @has_general_snapshot := (
    SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'ai_chat_session' AND COLUMN_NAME = 'general_config_snapshot_json'
);
SET @ddl := IF(@has_general_snapshot = 0,
    'ALTER TABLE `ai_chat_session` ADD COLUMN `general_config_snapshot_json` TEXT NULL COMMENT ''通用智能体会话创建时配置快照：defaultModelId/systemPrompt'' AFTER `source`',
    'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @has_session_source := (
    SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'ai_chat_session' AND COLUMN_NAME = 'source'
);
SET @ddl := IF(@has_session_source = 0,
    'ALTER TABLE `ai_chat_session` ADD COLUMN `source` VARCHAR(16) NOT NULL DEFAULT ''platform'' COMMENT ''会话首次来源：platform/feishu/ticket/api''',
    'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

UPDATE `ai_chat_session` SET `source` = 'platform' WHERE `source` IS NULL;
ALTER TABLE `ai_chat_session`
    MODIFY COLUMN `source` VARCHAR(16) NOT NULL DEFAULT 'platform'
    COMMENT '会话首次来源：platform/feishu/ticket/api';

-- 4) ai_chat_message 增加逐轮来源
SET @has_request_source := (
    SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'ai_chat_message' AND COLUMN_NAME = 'request_source'
);
SET @ddl := IF(@has_request_source = 0,
    'ALTER TABLE `ai_chat_message` ADD COLUMN `request_source` VARCHAR(16) DEFAULT NULL COMMENT ''本轮实际入口：platform/api；历史数据NULL表示未知'' AFTER `selected_knowledge_ids`',
    'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 5) 初始化内置通用智能体：初始关闭，激活前不对 Web/API 开放
INSERT INTO `ai_agent`
    (`name`, `unique_key`, `status`, `stage`, `description`, `dept_id`,
     `kb_visible`, `kb_default_enabled`, `task_mode_enabled`, `sentence_cite_enabled`,
     `agent_type`, `scope_mode`, `create_time`, `update_time`, `create_by`)
SELECT
    '通用知识问答', 'general_kb', 'close', 'official',
    '按员工权限检索知识库的通用问答智能体', NULL,
    1, 1, 0, 0,
    'GENERAL', 'DYNAMIC', NOW(), NOW(), 'system'
WHERE NOT EXISTS (SELECT 1 FROM `ai_agent` WHERE `unique_key` = 'general_kb');

-- 6) 初始化默认配置：初始停用；只允许关联合法的 GENERAL 记录
INSERT INTO `ai_general_agent_config`
    (`agent_id`, `enabled`, `web_search_enabled`, `web_search_default`, `include_shared`, `max_kb_ids`, `work_mode_enabled`)
SELECT a.`id`, 0, 0, 0, 1, 20, 0
FROM `ai_agent` a
WHERE a.`unique_key` = 'general_kb'
  AND a.`agent_type` = 'GENERAL'
  AND a.`scope_mode` = 'DYNAMIC'
  AND a.`dept_id` IS NULL
  AND NOT EXISTS (SELECT 1 FROM `ai_general_agent_config` c WHERE c.`agent_id` = a.`id`);

-- 回滚（仅前端/配置层，不删数据）：
-- UPDATE ai_general_agent_config c JOIN ai_agent a ON a.id = c.agent_id
--   SET c.enabled = 0, a.status = 'close' WHERE a.unique_key = 'general_kb';
