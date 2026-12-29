-- 审核记录表新增内容快照字段：审核时保存文档内容，便于查看每条记录对应的当时内容
-- 执行前请确认 ai_document_audit 表存在

ALTER TABLE `ai_document_audit` ADD COLUMN `content_snapshot` LONGTEXT DEFAULT NULL COMMENT '审核时文档内容快照(JSON)，含title/tags/contentFormatted/attachments/htmlPath等' AFTER `comment`;
