-- 智能伙伴主线 + Agent 上下文（在 ai_partner_chat_tables.sql 之后执行）
SET NAMES utf8mb4;

ALTER TABLE `ai_partner_chat_message`
  ADD COLUMN `context_agent_unique_key` VARCHAR(64) NULL COMMENT '用户消息关联的知识库 Agent uniqueKey' AFTER `context_instance_id`;
