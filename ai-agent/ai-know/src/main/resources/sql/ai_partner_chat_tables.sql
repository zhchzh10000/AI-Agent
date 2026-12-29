-- 智能伙伴首页统一聊天（与技能使用页 ai_skill_chat_* 分离）
SET NAMES utf8mb4;

CREATE TABLE IF NOT EXISTS `ai_partner_chat_session` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键',
  `title` VARCHAR(200) NOT NULL DEFAULT '主对话' COMMENT '会话标题',
  `session_key` VARCHAR(64) NOT NULL COMMENT '会话唯一标识',
  `user_key` VARCHAR(64) NOT NULL COMMENT '用户标识（登录用户名）',
  `deleted` BIGINT DEFAULT 0 COMMENT '逻辑删除时间戳（毫秒），0/NULL 表示未删除',
  `create_by` VARCHAR(64) DEFAULT NULL,
  `create_time` DATETIME DEFAULT NULL,
  `update_by` VARCHAR(64) DEFAULT NULL,
  `update_time` DATETIME DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_partner_chat_user` (`user_key`, `deleted`),
  KEY `idx_partner_session_key` (`session_key`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='智能伙伴首页会话';

CREATE TABLE IF NOT EXISTS `ai_partner_chat_message` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键',
  `session_id` BIGINT NOT NULL COMMENT '会话ID',
  `role` VARCHAR(20) NOT NULL COMMENT 'user / assistant / system',
  `content` MEDIUMTEXT NOT NULL COMMENT '消息内容',
  `message_order` INT NOT NULL COMMENT '排序序号',
  `context_instance_id` BIGINT NULL COMMENT '用户消息关联的技能实例（可选）',
  `context_agent_unique_key` VARCHAR(64) NULL COMMENT '用户消息关联的知识库 Agent',
  `reply_to_message_id` BIGINT NULL COMMENT '助手消息回复的用户消息 id',
  `quote_preview` VARCHAR(200) NULL COMMENT '被回复问题摘要',
  `elapsed_ms` BIGINT NULL COMMENT '生成耗时毫秒',
  `new_topic` TINYINT(1) NOT NULL DEFAULT 0 COMMENT '该用户消息是否开启新话题（截断更早上下文）',
  `create_by` VARCHAR(64) DEFAULT NULL,
  `create_time` DATETIME DEFAULT NULL,
  `update_by` VARCHAR(64) DEFAULT NULL,
  `update_time` DATETIME DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_partner_session_order` (`session_id`, `message_order`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='智能伙伴首页消息';

-- 既有库升级：新增新话题标记列（存在时忽略报错）
ALTER TABLE `ai_partner_chat_message`
  ADD COLUMN `new_topic` TINYINT(1) NOT NULL DEFAULT 0 COMMENT '该用户消息是否开启新话题（截断更早上下文）';
