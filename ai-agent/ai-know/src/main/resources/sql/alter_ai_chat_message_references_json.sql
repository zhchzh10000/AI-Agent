-- ai_chat_message 新增 references_json 字段，持久化参考文献（含知识库+联网来源 url/snippet）
-- 执行前请确保 ai_chat_message 表已存在

ALTER TABLE `ai_chat_message`
ADD COLUMN `references_json` TEXT DEFAULT NULL COMMENT '引用列表 JSON，如 [{"documentId":"","documentName":"","snippet":"","url":"","sourceType":"web"}]' AFTER `document_ids`;
