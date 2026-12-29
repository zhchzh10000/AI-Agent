-- ai_chat_feedback 新增 reason_tags 字段（点赞拉踩原因标签）
-- 执行前请确保 ai_chat_feedback 表已存在

ALTER TABLE `ai_chat_feedback`
ADD COLUMN `reason_tags` VARCHAR(500) DEFAULT NULL COMMENT '反馈原因标签，逗号分隔如：内容准确,易于理解' AFTER `content`;
