-- 会话与反馈增加来源字段：platform / feishu / ticket
ALTER TABLE `ai_chat_session`
  ADD COLUMN `source` VARCHAR(32) NOT NULL DEFAULT 'platform'
  COMMENT '来源：platform平台/feishu飞书/ticket工单' AFTER `user_key`;

ALTER TABLE `ai_chat_session`
  ADD KEY `idx_agent_source` (`agent_id`, `source`);

ALTER TABLE `ai_chat_feedback`
  ADD COLUMN `source` VARCHAR(32) DEFAULT NULL
  COMMENT '来源：platform/feishu/ticket，提交时从会话拷贝' AFTER `message_id`;
