-- 二级知识库共享：0=不共享，1=跨部门共享（仅 level=2 使用）
ALTER TABLE ai_knowledge
    ADD COLUMN shared TINYINT NOT NULL DEFAULT 0 COMMENT '是否共享：0=否，1=是（仅level=2）' AFTER dept_id;
