-- 飞书：允许先选知识库再产生会话；保存用户选中的知识库 ID
ALTER TABLE `ai_external_channel_session`
    MODIFY COLUMN `session_id` bigint(20) NULL COMMENT 'ai_chat_session.id，首次对话成功后写入';

ALTER TABLE `ai_external_channel_session`
    ADD COLUMN `selected_knowledge_ids` varchar(500) DEFAULT NULL COMMENT '用户选中的知识库ID，逗号分隔' AFTER `session_id`;
