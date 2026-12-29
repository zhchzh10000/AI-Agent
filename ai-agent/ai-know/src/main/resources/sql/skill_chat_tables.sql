-- 技能「立即使用」会话表（按 user_key 隔离，仅本人可见）
CREATE TABLE IF NOT EXISTS `ai_skill_chat_session` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键',
  `skill_id` BIGINT NOT NULL COMMENT '技能ID',
  `title` VARCHAR(200) NOT NULL COMMENT '会话标题',
  `session_key` VARCHAR(64) NOT NULL COMMENT '会话唯一标识',
  `user_key` VARCHAR(64) NOT NULL COMMENT '用户标识（登录用户名）',
  `deleted` BIGINT DEFAULT 0 COMMENT '逻辑删除时间戳（毫秒），0/NULL 表示未删除',
  `create_by` VARCHAR(64) DEFAULT NULL,
  `create_time` DATETIME DEFAULT NULL,
  `update_by` VARCHAR(64) DEFAULT NULL,
  `update_time` DATETIME DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_skill_user` (`skill_id`, `user_key`),
  KEY `idx_session_key` (`session_key`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='技能使用页会话';

-- 技能「立即使用」消息表
CREATE TABLE IF NOT EXISTS `ai_skill_chat_message` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键',
  `session_id` BIGINT NOT NULL COMMENT '会话ID',
  `role` VARCHAR(20) NOT NULL COMMENT 'user / assistant / system',
  `content` MEDIUMTEXT NOT NULL COMMENT '消息内容',
  `message_order` INT NOT NULL COMMENT '排序序号',
  `reply_to_message_id` BIGINT NULL COMMENT '助手消息回复的用户消息 id',
  `quote_preview` VARCHAR(200) NULL COMMENT '被回复问题摘要',
  `elapsed_ms` BIGINT NULL COMMENT '生成耗时毫秒',
  `create_by` VARCHAR(64) DEFAULT NULL,
  `create_time` DATETIME DEFAULT NULL,
  `update_by` VARCHAR(64) DEFAULT NULL,
  `update_time` DATETIME DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_session_order` (`session_id`, `message_order`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='技能使用页消息';
