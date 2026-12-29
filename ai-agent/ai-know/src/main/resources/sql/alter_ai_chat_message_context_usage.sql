-- ai_chat_message 新增 context_usage_json 字段
-- 取值规则：仅 assistant 消息有值，存本轮上下文用量摘要 JSON（usedChars/maxChars/usedTokens/percent），
-- 供前端「当前会话上下文进度」指示（取会话最后一条 assistant 的值作为当前会话上下文占用）。
-- 执行前请确保 ai_chat_message 表已存在 attachment_summary_json 字段

ALTER TABLE `ai_chat_message`
ADD COLUMN `context_usage_json` TEXT NULL
  COMMENT '上下文用量摘要JSON：usedChars/maxChars/usedTokens/percent；仅assistant消息' AFTER `attachment_summary_json`;
