-- 智能体聊天：问答补充录入知识库关联表（按用户+消息+版本维度）
CREATE TABLE IF NOT EXISTS `ai_chat_kb_supplement` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键',
  `agent_id` BIGINT NOT NULL COMMENT '智能体 ID',
  `session_id` BIGINT NOT NULL COMMENT '会话 ID',
  `message_id` BIGINT NOT NULL COMMENT '助手消息 ID',
  `version_order` INT NOT NULL DEFAULT 0 COMMENT '助手消息版本序号，与反馈 versionOrder 一致',
  `user_key` VARCHAR(64) NOT NULL COMMENT '提交人（用户名）',
  `document_id` BIGINT NOT NULL COMMENT '知识库文档 ID',
  `knowledge_id` BIGINT NOT NULL COMMENT '二级知识库 ID',
  `question_text` VARCHAR(500) DEFAULT NULL COMMENT '用户问题快照',
  `title` VARCHAR(200) DEFAULT NULL COMMENT '提交标题快照',
  `create_time` DATETIME DEFAULT CURRENT_TIMESTAMP,
  `update_time` DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `deleted` BIGINT NOT NULL DEFAULT 0 COMMENT '逻辑删除：0=有效',
  PRIMARY KEY (`id`),
  KEY `idx_message_user` (`message_id`, `user_key`, `version_order`),
  KEY `idx_document` (`document_id`),
  KEY `idx_session` (`session_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='聊天问答补充录入知识库';
