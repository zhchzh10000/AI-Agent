-- ----------------------------
-- 聊天定时任务：存量库迁移脚本
-- 可重复执行；只处理缺表，不修正同名旧表的列差异
-- 执行后请核对 SHOW COLUMNS：chat_task_id、active_task 生成列、唯一索引 uq_schedule_running
-- ----------------------------

CREATE TABLE IF NOT EXISTS `ai_scheduled_task` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `user_id` bigint(20) NOT NULL COMMENT '创建人 sys_user.user_id',
  `user_key` varchar(64) NOT NULL COMMENT '创建人用户名，对应 ai_chat_session.user_key',
  `agent_id` bigint(20) NOT NULL COMMENT '智能体ID',
  `session_id` bigint(20) NOT NULL COMMENT '固定会话ID',
  `spec_json` text NOT NULL COMMENT '完整 ScheduleSpec 快照（不含知识库）',
  `state` varchar(16) NOT NULL COMMENT 'enabled/paused/completed/deleted',
  `mode` varchar(16) NOT NULL DEFAULT 'chat' COMMENT '执行模式：chat/work',
  `next_run` datetime DEFAULT NULL COMMENT '下次执行时间',
  `create_time` datetime NOT NULL,
  `update_time` datetime DEFAULT NULL,
  PRIMARY KEY (`id`) USING BTREE,
  UNIQUE KEY `uq_schedule_session` (`session_id`) USING BTREE,
  KEY `ix_schedule_due` (`state`,`next_run`) USING BTREE,
  KEY `ix_schedule_user` (`user_id`,`id`) USING BTREE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 ROW_FORMAT=DYNAMIC COMMENT='聊天定时任务';

CREATE TABLE IF NOT EXISTS `ai_scheduled_task_run` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `task_id` bigint(20) NOT NULL,
  `trigger_kind` varchar(10) NOT NULL COMMENT 'timer/manual',
  `scheduled_at` datetime DEFAULT NULL COMMENT '计划时刻，手动触发为空',
  `started_at` datetime NOT NULL,
  `ended_at` datetime DEFAULT NULL,
  `state` varchar(16) NOT NULL COMMENT 'running/success/failed',
  `mode` varchar(16) NOT NULL DEFAULT 'chat' COMMENT '运行模式：chat/work',
  `spec_json` text NOT NULL COMMENT '本轮配置快照',
  `chat_task_id` bigint(20) DEFAULT NULL COMMENT '关联 ai_chat_task.id，对话模式 start 事件后绑定',
  `workbench_run_id` varchar(64) DEFAULT NULL COMMENT '关联 ai_agent_run.run_id，工作模式 start 事件后绑定',
  `message_id` bigint(20) DEFAULT NULL COMMENT '关联 ai_chat_message.id（回答消息）',
  `progress` mediumtext COMMENT '运行中阶段提示 + 累计正文',
  `error_text` varchar(300) DEFAULT NULL,
  `unread` tinyint(4) NOT NULL DEFAULT '0',
  `active_task` bigint(20) GENERATED ALWAYS AS (if(`state` = 'running', `task_id`, NULL)) STORED,
  PRIMARY KEY (`id`) USING BTREE,
  UNIQUE KEY `uq_schedule_running` (`active_task`) USING BTREE,
  KEY `ix_schedule_history` (`task_id`,`id`) USING BTREE,
  KEY `ix_schedule_task_state` (`task_id`,`state`) USING BTREE,
  KEY `ix_schedule_chat_task` (`chat_task_id`) USING BTREE,
  KEY `ix_schedule_workbench_run` (`workbench_run_id`) USING BTREE,
  KEY `ix_schedule_expiry` (`state`,`started_at`) USING BTREE,
  KEY `ix_schedule_unread` (`task_id`,`unread`) USING BTREE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 ROW_FORMAT=DYNAMIC COMMENT='聊天定时任务运行记录';
