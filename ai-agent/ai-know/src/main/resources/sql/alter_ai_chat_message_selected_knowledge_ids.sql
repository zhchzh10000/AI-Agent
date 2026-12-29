-- 用户消息记录本次提问勾选的知识库 ID（逗号分隔），用于「重新生成」时按当时范围重检索，保证来源一致
ALTER TABLE `ai_chat_message`
    ADD COLUMN `selected_knowledge_ids` VARCHAR(1024) DEFAULT NULL COMMENT '本次提问勾选的知识库ID快照（逗号分隔，仅 role=user）' AFTER `bound_knowledge_parents`;
