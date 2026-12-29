-- 统计首页性能优化索引
-- 执行前请确认表已存在，索引如已存在可忽略

-- ai_chat_message: 按时间、角色统计
ALTER TABLE ai_chat_message ADD INDEX idx_create_time_role (create_time, role);
ALTER TABLE ai_chat_message ADD INDEX idx_session_role (session_id, role);

-- ai_chat_session: 按 agent、时间
ALTER TABLE ai_chat_session ADD INDEX idx_agent_create_time (agent_id, create_time);

-- ai_chat_feedback: 按类型、时间
ALTER TABLE ai_chat_feedback ADD INDEX idx_type_create_time (type, create_time);

-- ai_chunks: 按时间
ALTER TABLE ai_chunks ADD INDEX idx_create_time (create_time);

-- ai_knowledge: 部门数据权限（一般已有）
ALTER TABLE ai_knowledge ADD INDEX idx_dept_level (dept_id, level);

-- ai_agent: 部门数据权限（一般已有）
ALTER TABLE ai_agent ADD INDEX idx_dept_id (dept_id);

-- ai_documents: 知识库关联
ALTER TABLE ai_documents ADD INDEX idx_knowledge_id (knowledge_id);
