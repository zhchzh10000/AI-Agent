-- ai_chat_session 新增 deleted 字段，用于“软删除会话”（保留会话记录以支持评分统计）
-- 执行前请确认表存在

ALTER TABLE `ai_chat_session`
    ADD COLUMN `deleted` BIGINT DEFAULT 0 COMMENT '逻辑删除时间戳（毫秒），0/NULL 表示未删除';

