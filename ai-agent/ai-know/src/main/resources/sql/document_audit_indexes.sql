-- 文档审核相关索引
-- ai_documents: 若未有 status 相关索引，可增加组合索引以优化列表筛选
-- ALTER TABLE ai_documents ADD INDEX idx_status_knowledge (status, knowledge_id);

-- ai_document_audit 表已在 create_ai_document_audit.sql 中定义索引
-- 若需优化按 result 筛选，可考虑：idx_result_create_time (result, create_time)
