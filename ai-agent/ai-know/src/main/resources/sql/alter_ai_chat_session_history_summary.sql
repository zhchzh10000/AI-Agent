-- ai_chat_session 新增 history_summary 字段，用于「手动压缩上下文」：用户点击上下文进度条压缩后，
-- 后端用 LLM 把会话历史总结为一段摘要写入此字段；非空时组装上下文用它替换原始历史，使整体占用降到 10% 以内。
-- 清空此字段即撤销压缩，恢复原始历史参与上下文。
-- 执行前请确认表存在

ALTER TABLE `ai_chat_session`
    ADD COLUMN `history_summary` TEXT COMMENT '手动压缩后的历史摘要；非空时组装上下文用它替换原始历史';
