-- ----------------------------
-- 定时任务工作模式自然语言创建：草案表
-- 存量库迁移脚本；新库直接由 offline/init/01-schema.sql 与 docker/init/01-schema.sql 创建
-- 可重复执行；MySQL 5.7 请执行后用 SHOW COLUMNS 核对
-- ----------------------------

CREATE TABLE IF NOT EXISTS `ai_scheduled_task_proposal` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `user_id` bigint(20) NOT NULL COMMENT '创建人 sys_user.user_id',
  `user_key` varchar(64) NOT NULL COMMENT '创建人用户名',
  `agent_id` bigint(20) NOT NULL COMMENT '会话智能体ID',
  `session_id` bigint(20) NOT NULL COMMENT '发起草案的工作会话ID',
  `message_id` bigint(20) DEFAULT NULL COMMENT '所属助手消息ID',
  `spec_json` text NOT NULL COMMENT 'ScheduleSpec 草案快照',
  `state` varchar(16) NOT NULL COMMENT 'pending/confirmed/cancelled/expired',
  `task_id` bigint(20) DEFAULT NULL COMMENT '确认后的任务ID',
  `expire_at` datetime NOT NULL COMMENT '草案过期时间',
  `create_time` datetime NOT NULL,
  `update_time` datetime DEFAULT NULL,
  PRIMARY KEY (`id`) USING BTREE,
  KEY `ix_proposal_session` (`session_id`,`id`) USING BTREE,
  KEY `ix_proposal_user_state` (`user_id`,`state`,`expire_at`) USING BTREE,
  KEY `ix_proposal_message` (`message_id`) USING BTREE,
  KEY `ix_proposal_state_expire` (`state`,`expire_at`,`id`) USING BTREE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 ROW_FORMAT=DYNAMIC COMMENT='工作模式定时任务草案';
