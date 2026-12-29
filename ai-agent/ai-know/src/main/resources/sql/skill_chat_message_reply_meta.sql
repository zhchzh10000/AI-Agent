-- 技能消息：回复引用与耗时（执行一次即可，列已存在则跳过）
ALTER TABLE `ai_skill_chat_message`
  ADD COLUMN `reply_to_message_id` BIGINT NULL COMMENT '助手消息回复的用户消息 id' AFTER `message_order`,
  ADD COLUMN `quote_preview` VARCHAR(200) NULL COMMENT '被回复问题摘要' AFTER `reply_to_message_id`,
  ADD COLUMN `elapsed_ms` BIGINT NULL COMMENT '生成耗时毫秒' AFTER `quote_preview`;
