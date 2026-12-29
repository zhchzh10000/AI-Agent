-- 知识库文档：预览链路状态（与主流程/检索解耦）
-- 执行前请按环境备份；可与 MyBatis-Plus 实体 com.wanji.know.domain.AiDocuments 对照

ALTER TABLE ai_documents
    ADD COLUMN preview_status VARCHAR(32) NULL COMMENT 'none/pending/success/failed，预览子流程状态' AFTER html_path,
    ADD COLUMN preview_error VARCHAR(500) NULL COMMENT '预览失败摘要' AFTER preview_status;
