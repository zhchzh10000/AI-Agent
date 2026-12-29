-- 聊天消息多版本表：支持同一问题多次重新生成，每次回答持久化存储
-- 执行前请先执行 chat_tables.sql

-- 消息版本表：存储每次重新生成的回答
CREATE TABLE IF NOT EXISTS `ai_chat_message_version` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键ID',
  `message_id` BIGINT NOT NULL COMMENT '关联的 AI 消息ID（ai_chat_message.id）',
  `version_order` INT NOT NULL DEFAULT 1 COMMENT '版本序号，从 1 开始',
  `content` LONGTEXT NOT NULL COMMENT '该版本的回复内容',
  `references_json` TEXT DEFAULT NULL COMMENT '引用列表 JSON，如 [{"documentId":"","documentName":"","snippet":""}]',
  `create_time` DATETIME DEFAULT NULL COMMENT '创建时间',
  PRIMARY KEY (`id`),
  KEY `idx_message_id` (`message_id`),
  KEY `idx_message_version` (`message_id`, `version_order`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='聊天消息版本表（重新生成的历史回答）';
