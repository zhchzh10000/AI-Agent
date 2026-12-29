-- 聊天反馈表：支持版本级反馈
-- 执行前请确保 ai_chat_feedback 表已存在（chat_tables.sql）

-- 新增 version_order 字段：NULL/0 表示最新版本，1、2、3... 表示历史第 N 次回答
ALTER TABLE `ai_chat_feedback`
    ADD COLUMN `version_order` INT DEFAULT NULL COMMENT '版本序号，NULL 表示最新版本，1/2/3... 表示历史版本' AFTER `message_id`;

-- 新增索引，便于按 message_id + version_order 查询
ALTER TABLE `ai_chat_feedback`
    ADD INDEX `idx_message_version` (`message_id`, `version_order`);
