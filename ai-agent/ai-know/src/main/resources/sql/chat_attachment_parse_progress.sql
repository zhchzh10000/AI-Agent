-- 为聊天附件表增加解析进度字段，用于前端与上传一致的进度展示（0-100）
ALTER TABLE `ai_chat_attachment`
ADD COLUMN `parse_progress` INT DEFAULT 0 COMMENT '解析进度 0-100' AFTER `parse_error`;
