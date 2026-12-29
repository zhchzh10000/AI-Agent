-- 文档审核增加知识质量打分：通过 1/2 分，驳回记 0（统计求和时不含 0）
ALTER TABLE `ai_document_audit`
  ADD COLUMN `score` TINYINT DEFAULT NULL COMMENT '知识质量分：通过1或2；驳回0；历史未打分为NULL' AFTER `comment`;
