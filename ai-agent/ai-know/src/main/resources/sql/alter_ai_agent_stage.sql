-- ai_agent 新增 stage 字段（运营阶段：试运营/正式）
-- 执行前请确保 ai_agent 表已存在

ALTER TABLE `ai_agent`
ADD COLUMN `stage` VARCHAR(20) DEFAULT 'official'
  COMMENT '运营阶段：trial-试运营，official-正式' AFTER `status`;

-- 已有数据：统一设为正式
UPDATE `ai_agent` SET `stage` = 'official' WHERE `stage` IS NULL OR `stage` = '';
