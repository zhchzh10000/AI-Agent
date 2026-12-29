-- 聊天会话表
CREATE TABLE IF NOT EXISTS `ai_chat_session` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键ID',
  `agent_id` BIGINT NOT NULL COMMENT '智能体ID',
  `title` VARCHAR(200) NOT NULL COMMENT '会话标题',
  `session_key` VARCHAR(64) NOT NULL COMMENT '会话唯一标识',
  `user_key` VARCHAR(64) DEFAULT 'default' COMMENT '用户标识',
  `source` VARCHAR(32) NOT NULL DEFAULT 'platform' COMMENT '来源：platform/feishu/ticket',
  `deleted` BIGINT DEFAULT 0 COMMENT '逻辑删除时间戳（毫秒），0/NULL 表示未删除',
  `create_by` VARCHAR(64) DEFAULT NULL COMMENT '创建者',
  `create_time` DATETIME DEFAULT NULL COMMENT '创建时间',
  `update_by` VARCHAR(64) DEFAULT NULL COMMENT '更新者',
  `update_time` DATETIME DEFAULT NULL COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_agent_user` (`agent_id`, `user_key`),
  KEY `idx_session_key` (`session_key`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='聊天会话表';

-- 聊天消息表
CREATE TABLE IF NOT EXISTS `ai_chat_message` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键ID',
  `session_id` BIGINT NOT NULL COMMENT '会话ID',
  `role` VARCHAR(20) NOT NULL COMMENT '消息角色：user, assistant, system',
  `content` TEXT NOT NULL COMMENT '消息内容',
  `message_order` INT NOT NULL COMMENT '消息序号',
  `document_ids` VARCHAR(500) DEFAULT NULL COMMENT '关联的文档ID列表（逗号分隔）',
  `create_by` VARCHAR(64) DEFAULT NULL COMMENT '创建者',
  `create_time` DATETIME DEFAULT NULL COMMENT '创建时间',
  `update_by` VARCHAR(64) DEFAULT NULL COMMENT '更新者',
  `update_time` DATETIME DEFAULT NULL COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_session_order` (`session_id`, `message_order`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='聊天消息表';

-- 聊天反馈表
CREATE TABLE IF NOT EXISTS `ai_chat_feedback` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键ID',
  `message_id` BIGINT NOT NULL COMMENT '消息ID',
  `source` VARCHAR(32) DEFAULT NULL COMMENT '来源：platform/feishu/ticket',
  `type` VARCHAR(20) NOT NULL COMMENT '反馈类型：like, dislike',
  `content` TEXT DEFAULT NULL COMMENT '反馈内容（拉踩时可填写）',
  `create_by` VARCHAR(64) DEFAULT NULL COMMENT '创建者',
  `create_time` DATETIME DEFAULT NULL COMMENT '创建时间',
  `update_by` VARCHAR(64) DEFAULT NULL COMMENT '更新者',
  `update_time` DATETIME DEFAULT NULL COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_message_id` (`message_id`),
  KEY `idx_type` (`type`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='聊天反馈表';

-- 聊天附件表
CREATE TABLE IF NOT EXISTS `ai_chat_attachment` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键ID',
  `session_id` BIGINT NOT NULL COMMENT '会话ID',
  `message_id` BIGINT DEFAULT NULL COMMENT '关联的消息ID（可为空，表示会话级附件）',
  `file_name` VARCHAR(255) NOT NULL COMMENT '文件名称',
  `file_path` VARCHAR(500) NOT NULL COMMENT '文件存储路径',
  `file_type` VARCHAR(50) NOT NULL COMMENT '文件类型：pdf, doc, docx, ppt, pptx, jpg, png等',
  `file_size` BIGINT NOT NULL COMMENT '文件大小（字节）',
  `content_text` TEXT DEFAULT NULL COMMENT '解析后的文本内容',
  `content_summary` VARCHAR(500) DEFAULT NULL COMMENT '内容摘要',
  `parse_status` VARCHAR(20) DEFAULT 'pending' COMMENT '解析状态：pending, processing, success, failed',
  `parse_error` VARCHAR(500) DEFAULT NULL COMMENT '解析错误信息',
  `create_by` VARCHAR(64) DEFAULT NULL COMMENT '创建者',
  `create_time` DATETIME DEFAULT NULL COMMENT '创建时间',
  `update_by` VARCHAR(64) DEFAULT NULL COMMENT '更新者',
  `update_time` DATETIME DEFAULT NULL COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_session_id` (`session_id`),
  KEY `idx_message_id` (`message_id`),
  KEY `idx_parse_status` (`parse_status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='聊天附件表';