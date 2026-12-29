-- 用户消息记录本次提问勾选的知识库对应「父级」展示名（顿号拼接，与统计详情列表展示一致）
ALTER TABLE `ai_chat_message`
    ADD COLUMN `bound_knowledge_parents` VARCHAR(512) DEFAULT NULL COMMENT '本次提问勾选知识库父级名称快照（顿号分隔）' AFTER `web_search_engine`;
