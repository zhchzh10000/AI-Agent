-- ai_agent 新增 logo 字段（智能体 Logo，相对路径）
-- 执行前请确保 ai_agent 表已存在

ALTER TABLE `ai_agent`
ADD COLUMN `logo` VARCHAR(255) DEFAULT NULL
  COMMENT '智能体Logo（相对路径，如 /profile/upload/...）' AFTER `description`;

-- 兼容历史空值：空串统一视为未设置，前端回退默认图标
UPDATE `ai_agent` SET `logo` = NULL WHERE `logo` = '';
