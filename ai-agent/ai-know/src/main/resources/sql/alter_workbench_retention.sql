-- 工作台运行数据保留期与长内容支持
-- 1. ai_chat_message.content 由 TEXT 扩为 MEDIUMTEXT，避免超长回答收尾失败
-- 2. 记录步骤总数与归档标记，步骤明细清理后前端仍可展示“共 N 步（明细已归档）”
-- 3. 为保留期清理增加时间索引

ALTER TABLE `ai_chat_message`
  MODIFY COLUMN `content` MEDIUMTEXT;

ALTER TABLE `ai_chat_message`
  ADD COLUMN `work_steps_count` INT DEFAULT NULL COMMENT '执行步骤总数快照',
  ADD COLUMN `work_steps_cleaned` TINYINT NOT NULL DEFAULT 0 COMMENT '步骤明细是否已归档：0-否，1-是';

ALTER TABLE `ai_agent_run_step`
  ADD INDEX `idx_agent_run_step_create_time` (`create_time`);

ALTER TABLE `ai_agent_run`
  ADD INDEX `idx_agent_run_create_time` (`create_time`);

-- 回填历史消息的步骤总数，保证后续明细清理后仍能显示“共 N 步”
UPDATE `ai_chat_message` m
JOIN (
  SELECT `message_id`, COUNT(*) AS c
  FROM `ai_agent_run_step`
  WHERE `message_id` IS NOT NULL
  GROUP BY `message_id`
) s ON m.`id` = s.`message_id`
SET m.`work_steps_count` = s.c
WHERE m.`work_steps_count` IS NULL;
