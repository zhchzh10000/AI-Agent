-- 通用智能体定时任务开关：默认关闭
-- 说明：仅通用工作模式定时任务使用；关闭工作模式或停用通用智能体时同步关闭。
SET @has_schedule_enabled := (
    SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'ai_general_agent_config'
      AND COLUMN_NAME = 'schedule_enabled'
);
SET @ddl := IF(@has_schedule_enabled = 0,
    'ALTER TABLE `ai_general_agent_config` ADD COLUMN `schedule_enabled` tinyint(1) NOT NULL DEFAULT ''0'' COMMENT ''是否允许通用智能体定时任务：0否 1是'' AFTER `work_mode_enabled`',
    'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
