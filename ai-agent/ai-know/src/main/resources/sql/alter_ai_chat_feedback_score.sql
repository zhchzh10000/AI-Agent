-- ai_chat_feedback 新增 score 字段（试运营打分 1-10）
-- 执行前请确保 ai_chat_feedback 表已存在

ALTER TABLE `ai_chat_feedback`
ADD COLUMN `score` TINYINT DEFAULT NULL
  COMMENT '打分1-10，试运营时有值' AFTER `content`;
