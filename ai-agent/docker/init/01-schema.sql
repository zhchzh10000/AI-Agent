-- ai-agent 全新数据库初始化：表结构
-- 仅用于空库；已有数据库请勿直接执行。
-- 生成来源：当前 ai_agent_v4_test 表结构

SET NAMES utf8mb4;
SET FOREIGN_KEY_CHECKS=0;

-- ----------------------------
-- ai_agent
-- ----------------------------
CREATE TABLE IF NOT EXISTS `ai_agent` (
  `id` int(11) NOT NULL AUTO_INCREMENT,
  `name` varchar(255) COLLATE utf8_bin NOT NULL COMMENT '智能体名称',
  `know_ids` text COLLATE utf8_bin COMMENT '绑定知识库列表',
  `unique_key` varchar(255) COLLATE utf8_bin NOT NULL COMMENT '唯一标识',
  `url` varchar(255) COLLATE utf8_bin DEFAULT NULL COMMENT '发布链接',
  `status` varchar(255) COLLATE utf8_bin DEFAULT NULL COMMENT '状态：发布（open）、未发布(close)',
  `agent_type` varchar(20) COLLATE utf8_bin NOT NULL DEFAULT 'NORMAL' COMMENT '智能体类型：NORMAL普通 GENERAL通用',
  `stage` varchar(20) COLLATE utf8_bin DEFAULT 'official' COMMENT '运营阶段：trial-试运营，official-正式',
  `description` varchar(255) COLLATE utf8_bin DEFAULT NULL COMMENT '描述',
  `logo` varchar(255) COLLATE utf8_bin DEFAULT NULL COMMENT '智能体Logo（相对路径，如 /profile/upload/...）',
  `create_time` datetime DEFAULT NULL COMMENT '创建时间',
  `update_time` datetime DEFAULT NULL COMMENT '更新时间',
  `create_by` varchar(255) COLLATE utf8_bin DEFAULT NULL COMMENT '创建者',
  `update_by` varchar(255) COLLATE utf8_bin DEFAULT NULL COMMENT '更新者',
  `dept_id` bigint(20) DEFAULT NULL COMMENT '部门id（用于实现数据权限）',
  `force_kb` tinyint(1) NOT NULL DEFAULT '0' COMMENT '是否强制走知识库并隐藏知识库勾选按钮：0否 1是',
  `kb_visible` tinyint(1) NOT NULL DEFAULT '1' COMMENT '聊天页是否展示知识库开关：0隐藏 1显示',
  `kb_default_enabled` tinyint(1) NOT NULL DEFAULT '1' COMMENT '知识库开关默认状态：0默认关 1默认开',
  `task_mode_enabled` tinyint(1) NOT NULL DEFAULT '0' COMMENT '聊天页是否开放「任务模式」（0关闭 1开放）',
  `sentence_cite_enabled` tinyint(1) NOT NULL DEFAULT '0' COMMENT '回答单句后是否附知识库原文（0关闭 1开启；仅创建时可设置，创建后不可改）',
  `publish_button_text` varchar(32) COLLATE utf8_bin DEFAULT NULL COMMENT '发布页按钮名称',
  `publish_button_url` varchar(500) COLLATE utf8_bin DEFAULT NULL COMMENT '发布页按钮跳转地址（完整 http/https 链接）',
  `publish_button_visible` tinyint(1) NOT NULL DEFAULT '0' COMMENT '发布页按钮是否显示：0隐藏 1显示',
  PRIMARY KEY (`id`) USING BTREE,
  UNIQUE KEY `uniq` (`unique_key`) USING BTREE,
  KEY `dept_id` (`dept_id`) USING BTREE COMMENT '数据权限索引',
  KEY `idx_dept_id` (`dept_id`) USING BTREE
) ENGINE=InnoDB DEFAULT CHARSET=utf8 COLLATE=utf8_bin ROW_FORMAT=DYNAMIC COMMENT='智能体管理表';

-- ----------------------------
-- ai_agent_artifact
-- ----------------------------
CREATE TABLE IF NOT EXISTS `ai_agent_artifact` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '主键',
  `run_key` varchar(36) DEFAULT NULL COMMENT '运行ID',
  `session_id` bigint(20) NOT NULL COMMENT '会话ID',
  `message_id` bigint(20) DEFAULT NULL COMMENT '消息ID',
  `name` varchar(255) NOT NULL COMMENT '文件名',
  `rel_path` varchar(1024) NOT NULL COMMENT '相对会话工作区的路径',
  `mime` varchar(128) DEFAULT NULL COMMENT 'MIME 类型',
  `size` bigint(20) DEFAULT '0' COMMENT '文件大小',
  `action` varchar(16) DEFAULT 'created' COMMENT 'created/overwritten/edited',
  `create_time` datetime DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_agent_artifact_session` (`session_id`),
  KEY `idx_agent_artifact_run` (`run_key`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='工作台产物索引';

-- ----------------------------
-- ai_agent_run
-- ----------------------------
CREATE TABLE IF NOT EXISTS `ai_agent_run` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `run_id` varchar(64) NOT NULL COMMENT '运行 ID',
  `session_id` bigint(20) NOT NULL,
  `message_id` bigint(20) DEFAULT NULL COMMENT '最终 assistant 消息 ID',
  `user_key` varchar(64) NOT NULL,
  `agent_id` bigint(20) DEFAULT NULL,
  `model_name` varchar(128) DEFAULT NULL,
  `status` varchar(32) NOT NULL DEFAULT 'RUNNING',
  `phase` varchar(32) DEFAULT NULL,
  `cancel_requested` tinyint(4) NOT NULL DEFAULT '0',
  `tool_calls` int(11) NOT NULL DEFAULT '0',
  `context_usage_json` text,
  `error_code` varchar(64) DEFAULT NULL,
  `error_message` varchar(1024) DEFAULT NULL,
  `started_at` datetime(3) DEFAULT NULL,
  `finished_at` datetime(3) DEFAULT NULL,
  `elapsed_ms` bigint(20) DEFAULT NULL,
  `create_time` datetime DEFAULT NULL,
  `update_time` datetime DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_agent_run_id` (`run_id`),
  KEY `idx_agent_run_session` (`session_id`),
  KEY `idx_agent_run_message` (`message_id`),
  KEY `idx_agent_run_status` (`status`),
  KEY `idx_agent_run_create_time` (`create_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='工作台运行审计';

-- ----------------------------
-- ai_agent_run_step
-- ----------------------------
CREATE TABLE IF NOT EXISTS `ai_agent_run_step` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `run_id` varchar(64) NOT NULL,
  `session_id` bigint(20) NOT NULL,
  `message_id` bigint(20) DEFAULT NULL,
  `seq` int(11) NOT NULL,
  `step_type` varchar(32) NOT NULL COMMENT 'STAGE/TOOL/ARTIFACT/ERROR',
  `tool_name` varchar(128) DEFAULT NULL,
  `status` varchar(32) DEFAULT NULL COMMENT 'RUNNING/DONE/FAILED',
  `input_summary` varchar(2000) DEFAULT NULL,
  `output_summary` varchar(2000) DEFAULT NULL,
  `detail_json` text,
  `started_at` datetime(3) DEFAULT NULL,
  `finished_at` datetime(3) DEFAULT NULL,
  `elapsed_ms` bigint(20) DEFAULT NULL,
  `create_time` datetime DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_agent_run_step_seq` (`run_id`,`seq`),
  KEY `idx_agent_run_step_run` (`run_id`),
  KEY `idx_agent_run_step_session` (`session_id`),
  KEY `idx_agent_run_step_create_time` (`create_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='工作台运行步骤审计';

-- ----------------------------
-- ai_agent_suggestion_feedback
-- ----------------------------
CREATE TABLE IF NOT EXISTS `ai_agent_suggestion_feedback` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '主键',
  `agent_id` bigint(20) NOT NULL COMMENT '智能体ID',
  `user_key` varchar(64) NOT NULL COMMENT '用户标识（与会话 user_key 一致，通常为登录名）',
  `user_name` varchar(100) DEFAULT NULL COMMENT '用户展示名',
  `preset_type` varchar(32) NOT NULL COMMENT 'experience=靠经验解决 / none=暂无 / other=其他',
  `content` varchar(1000) DEFAULT NULL COMMENT '补充说明；preset_type=other 时必填',
  `create_time` datetime DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  PRIMARY KEY (`id`) USING BTREE,
  KEY `idx_agent_user_time` (`agent_id`,`user_key`,`create_time`) USING BTREE,
  KEY `idx_agent_time` (`agent_id`,`create_time`) USING BTREE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 ROW_FORMAT=DYNAMIC COMMENT='智能体建议反馈';

-- ----------------------------
-- ai_async_task
-- ----------------------------
CREATE TABLE IF NOT EXISTS `ai_async_task` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '主键',
  `task_id` varchar(64) NOT NULL COMMENT '业务任务ID',
  `task_type` varchar(50) NOT NULL COMMENT '任务类型，如: BATCH_CREATE_AI_DOC',
  `status` varchar(20) NOT NULL DEFAULT 'RUNNING' COMMENT '状态: RUNNING, SUCCESS, FAILED',
  `total_count` int(11) NOT NULL DEFAULT '0' COMMENT '总任务数',
  `success_count` int(11) NOT NULL DEFAULT '0' COMMENT '成功数',
  `error_message` text COMMENT '错误信息（JSON 或 换行分隔）',
  `create_time` datetime DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '最后更新时间',
  `create_by` varchar(255) DEFAULT NULL COMMENT '创建人',
  `update_by` varchar(255) DEFAULT NULL COMMENT '最后更新人',
  PRIMARY KEY (`id`) USING BTREE,
  UNIQUE KEY `uk_task_id` (`task_id`) USING BTREE,
  KEY `create_time` (`create_time`) USING BTREE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 ROW_FORMAT=DYNAMIC COMMENT='异步任务记录表';

-- ----------------------------
-- ai_chat_attachment
-- ----------------------------
CREATE TABLE IF NOT EXISTS `ai_chat_attachment` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '主键ID',
  `session_id` bigint(20) NOT NULL COMMENT '会话ID',
  `message_id` bigint(20) DEFAULT NULL COMMENT '关联的消息ID（可为空，表示会话级附件）',
  `file_name` varchar(255) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '文件名称',
  `file_path` varchar(500) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '文件存储路径',
  `file_type` varchar(50) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '文件类型：pdf, doc, docx, ppt, pptx, jpg, png等',
  `file_size` bigint(20) NOT NULL COMMENT '文件大小（字节）',
  `content_text` longtext COLLATE utf8mb4_unicode_ci,
  `content_summary` varchar(500) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '内容摘要',
  `parse_status` varchar(20) COLLATE utf8mb4_unicode_ci DEFAULT 'pending' COMMENT '解析状态：pending, processing, success, failed',
  `parse_error` varchar(500) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '解析错误信息',
  `parse_progress` int(11) DEFAULT '0' COMMENT '解析进度 0-100',
  `create_by` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '创建者',
  `create_time` datetime DEFAULT NULL COMMENT '创建时间',
  `update_by` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '更新者',
  `update_time` datetime DEFAULT NULL COMMENT '更新时间',
  PRIMARY KEY (`id`) USING BTREE,
  KEY `idx_session_id` (`session_id`) USING BTREE,
  KEY `idx_message_id` (`message_id`) USING BTREE,
  KEY `idx_parse_status` (`parse_status`) USING BTREE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci ROW_FORMAT=DYNAMIC COMMENT='聊天附件表';

-- ----------------------------
-- ai_chat_feedback
-- ----------------------------
CREATE TABLE IF NOT EXISTS `ai_chat_feedback` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '主键ID',
  `message_id` bigint(20) NOT NULL COMMENT '消息ID',
  `source` varchar(32) DEFAULT NULL COMMENT '来源：platform/feishu/ticket，提交时从会话拷贝',
  `version_order` int(11) DEFAULT NULL COMMENT '版本序号，NULL 表示最新版本，1/2/3... 表示历史版本',
  `type` varchar(20) NOT NULL COMMENT '反馈类型：like, dislike',
  `content` text COMMENT '反馈内容（拉踩时可填写）',
  `score` tinyint(4) DEFAULT NULL COMMENT '打分1-10，试运营时有值',
  `reason_tags` varchar(500) DEFAULT NULL COMMENT '反馈原因标签，逗号分隔如：内容准确,易于理解',
  `create_by` varchar(64) DEFAULT NULL COMMENT '创建者',
  `create_time` datetime DEFAULT NULL COMMENT '创建时间',
  `update_by` varchar(64) DEFAULT NULL COMMENT '更新者',
  `update_time` datetime DEFAULT NULL COMMENT '更新时间',
  PRIMARY KEY (`id`) USING BTREE,
  KEY `idx_message_id` (`message_id`) USING BTREE,
  KEY `idx_type` (`type`) USING BTREE,
  KEY `idx_message_version` (`message_id`,`version_order`) USING BTREE,
  KEY `idx_type_create_time` (`type`,`create_time`) USING BTREE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 ROW_FORMAT=DYNAMIC COMMENT='聊天反馈表';

-- ----------------------------
-- ai_chat_kb_supplement
-- ----------------------------
CREATE TABLE IF NOT EXISTS `ai_chat_kb_supplement` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '主键',
  `agent_id` bigint(20) NOT NULL COMMENT '智能体 ID',
  `session_id` bigint(20) NOT NULL COMMENT '会话 ID',
  `message_id` bigint(20) NOT NULL COMMENT '助手消息 ID',
  `version_order` int(11) NOT NULL DEFAULT '0' COMMENT '助手消息版本序号，与反馈 versionOrder 一致',
  `user_key` varchar(64) NOT NULL COMMENT '提交人（用户名）',
  `document_id` bigint(20) NOT NULL COMMENT '知识库文档 ID',
  `knowledge_id` bigint(20) NOT NULL COMMENT '二级知识库 ID',
  `question_text` varchar(500) DEFAULT NULL COMMENT '用户问题快照',
  `create_by` varchar(255) DEFAULT NULL,
  `update_by` varchar(255) DEFAULT NULL,
  `title` varchar(200) DEFAULT NULL COMMENT '提交标题快照',
  `create_time` datetime DEFAULT CURRENT_TIMESTAMP,
  `update_time` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `deleted` bigint(20) NOT NULL DEFAULT '0' COMMENT '逻辑删除：0=有效',
  PRIMARY KEY (`id`) USING BTREE,
  KEY `idx_message_user` (`message_id`,`user_key`,`version_order`) USING BTREE,
  KEY `idx_document` (`document_id`) USING BTREE,
  KEY `idx_session` (`session_id`) USING BTREE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 ROW_FORMAT=DYNAMIC COMMENT='聊天问答补充录入知识库';

-- ----------------------------
-- ai_chat_message
-- ----------------------------
CREATE TABLE IF NOT EXISTS `ai_chat_message` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '主键ID',
  `session_id` bigint(20) NOT NULL COMMENT '会话ID',
  `role` varchar(20) NOT NULL COMMENT '消息角色：user, assistant, system',
  `content` mediumtext,
  `message_order` int(11) NOT NULL COMMENT '消息序号',
  `document_ids` varchar(500) DEFAULT NULL COMMENT '关联的文档ID列表（逗号分隔）',
  `references_json` longtext COMMENT '引用列表 JSON...',
  `attachment_summary_json` text,
  `context_usage_json` text,
  `used_web_search` tinyint(4) DEFAULT '0' COMMENT '生成该回复时是否启用联网检索：0-未勾选联网，1-勾选了联网，null-旧数据',
  `chat_model_name` varchar(512) DEFAULT NULL COMMENT '生成该回复时使用的对话模型（服务商/名称快照）',
  `web_search_engine` varchar(512) DEFAULT NULL COMMENT '启用联网时使用的联网检索模型（服务商/名称快照）',
  `bound_knowledge_parents` varchar(512) DEFAULT NULL COMMENT '本次提问勾选知识库父级名称快照（顿号分隔）',
  `selected_knowledge_ids` text COMMENT '本次提问勾选的知识库ID快照（逗号分隔，仅 role=user）',
  `create_by` varchar(64) DEFAULT NULL COMMENT '创建者',
  `create_time` datetime DEFAULT NULL COMMENT '创建时间',
  `update_by` varchar(64) DEFAULT NULL COMMENT '更新者',
  `update_time` datetime DEFAULT NULL COMMENT '更新时间',
  `sentence_refs_json` mediumtext COMMENT '句级溯源 JSON:[{sentenceText,startOffset,endOffset,citations:[{docIndex,documentId,documentName,quote,pageNumber}]}]',
  `work_steps_count` int(11) DEFAULT NULL COMMENT '鎵ц姝ラ鎬绘暟蹇収',
  `work_steps_cleaned` tinyint(4) NOT NULL DEFAULT '0' COMMENT '姝ラ鏄庣粏鏄惁宸插綊妗ｏ細0-鍚︼紝1-鏄�',
  PRIMARY KEY (`id`) USING BTREE,
  KEY `idx_session_order` (`session_id`,`message_order`) USING BTREE,
  KEY `idx_create_time_role` (`create_time`,`role`) USING BTREE,
  KEY `idx_session_role` (`session_id`,`role`) USING BTREE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 ROW_FORMAT=DYNAMIC COMMENT='聊天消息表';

-- ----------------------------
-- ai_chat_message_version
-- ----------------------------
CREATE TABLE IF NOT EXISTS `ai_chat_message_version` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '主键ID',
  `message_id` bigint(20) NOT NULL COMMENT '关联的 AI 消息ID（ai_chat_message.id）',
  `version_order` int(11) NOT NULL DEFAULT '1' COMMENT '版本序号，从 1 开始',
  `content` longtext NOT NULL COMMENT '该版本的回复内容',
  `references_json` text COMMENT '引用列表 JSON，如 [{"documentId":"","documentName":"","snippet":""}]',
  `used_web_search` tinyint(4) DEFAULT '0' COMMENT '该版本是否使用联网检索：0-否，1-是',
  `chat_model_name` varchar(512) DEFAULT NULL COMMENT '该版本生成时使用的对话模型快照',
  `web_search_engine` varchar(512) DEFAULT NULL COMMENT '该版本启用联网时使用的联网检索模型快照',
  `create_time` datetime DEFAULT NULL COMMENT '创建时间',
  `sentence_refs_json` mediumtext COMMENT '句级溯源 JSON:[{sentenceText,startOffset,endOffset,citations:[{docIndex,documentId,documentName,quote,pageNumber}]}]',
  PRIMARY KEY (`id`) USING BTREE,
  KEY `idx_message_id` (`message_id`) USING BTREE,
  KEY `idx_message_version` (`message_id`,`version_order`) USING BTREE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 ROW_FORMAT=DYNAMIC COMMENT='聊天消息版本表（重新生成的历史回答）';

-- ----------------------------
-- ai_chat_session
-- ----------------------------
CREATE TABLE IF NOT EXISTS `ai_chat_session` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '主键ID',
  `agent_id` bigint(20) NOT NULL COMMENT '智能体ID',
  `title` varchar(200) NOT NULL COMMENT '会话标题',
  `session_key` varchar(64) NOT NULL COMMENT '会话唯一标识',
  `deleted` bigint(20) DEFAULT '0' COMMENT '是否删除',
  `user_key` varchar(64) DEFAULT 'default' COMMENT '用户标识',
  `source` varchar(32) NOT NULL DEFAULT 'platform' COMMENT '来源：platform平台/feishu飞书/ticket工单',
  `create_by` varchar(64) DEFAULT NULL COMMENT '创建者',
  `create_time` datetime DEFAULT NULL COMMENT '创建时间',
  `update_by` varchar(64) DEFAULT NULL COMMENT '更新者',
  `update_time` datetime DEFAULT NULL COMMENT '更新时间',
  `history_summary` text COMMENT '手动压缩后的历史摘要；非空时组装上下文用它替换原始历史',
  `attachment_summary_compact` longtext COMMENT '压缩后的附件摘要JSON',
  `is_top` tinyint(4) DEFAULT '0' COMMENT '会话置顶：0-否 1-是',
  PRIMARY KEY (`id`) USING BTREE,
  KEY `idx_agent_user` (`agent_id`,`user_key`) USING BTREE,
  KEY `idx_session_key` (`session_key`) USING BTREE,
  KEY `idx_agent_create_time` (`agent_id`,`create_time`) USING BTREE,
  KEY `idx_agent_source` (`agent_id`,`source`) USING BTREE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 ROW_FORMAT=DYNAMIC COMMENT='聊天会话表';

-- ----------------------------
-- ai_chat_task
-- ----------------------------
CREATE TABLE IF NOT EXISTS `ai_chat_task` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `agent_id` bigint(20) DEFAULT NULL,
  `session_id` bigint(20) DEFAULT NULL,
  `user_key` varchar(64) DEFAULT NULL,
  `status` varchar(16) DEFAULT 'running',
  `plan_json` longtext,
  `step_index` int(11) DEFAULT '0',
  `step_results_json` longtext,
  `product_text` longtext,
  `message_id` bigint(20) DEFAULT NULL,
  `create_time` datetime DEFAULT CURRENT_TIMESTAMP,
  `update_time` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`) USING BTREE,
  KEY `idx_session_id` (`session_id`) USING BTREE,
  KEY `idx_agent_id` (`agent_id`) USING BTREE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 ROW_FORMAT=DYNAMIC COMMENT='任务模式执行记录';

-- ----------------------------
-- ai_scheduled_task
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

-- ----------------------------
-- ai_scheduled_task_run
-- ----------------------------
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

-- ----------------------------
-- ai_scheduled_task_proposal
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

-- ----------------------------
-- ai_chunks
-- ----------------------------
CREATE TABLE IF NOT EXISTS `ai_chunks` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '主键ID（数据库自增ID）',
  `document_id` bigint(20) NOT NULL COMMENT '所属文档ID，关联 ai_documents.id',
  `page_number` int(11) NOT NULL COMMENT '页码，从1开始；纯文本建议设为1',
  `content_formatted` longtext COMMENT '带格式的文本内容（如HTML、Markdown等）',
  `content_plain` longtext NOT NULL COMMENT '纯文本内容（无格式，用于搜索和embedding）',
  `es_doc_id` varchar(255) DEFAULT NULL COMMENT 'Elasticsearch 中对应的文档ID，用于增量同步与回查',
  `create_time` datetime DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '最后更新时间',
  `create_by` varchar(255) DEFAULT NULL COMMENT '创建人账号或ID',
  `update_by` varchar(255) DEFAULT NULL COMMENT '最后更新人账号或ID',
  `deleted` bigint(20) NOT NULL DEFAULT '0' COMMENT '逻辑删除字段：deleted_at（时间戳，单位：毫秒）\r\n     * - 未删除：0\r\n     * - 已删除：当前时间戳（如 UNIX_TIMESTAMP() * 1000）',
  PRIMARY KEY (`id`) USING BTREE,
  KEY `idx_document_id` (`document_id`) USING BTREE,
  KEY `idx_deleted` (`deleted`) USING BTREE,
  KEY `idx_es_doc_id` (`es_doc_id`) USING BTREE,
  KEY `idx_page_number` (`page_number`) USING BTREE,
  KEY `idx_create_time` (`create_time`) USING BTREE,
  CONSTRAINT `ai_chunks_ibfk_1` FOREIGN KEY (`document_id`) REFERENCES `ai_documents` (`id`) ON DELETE CASCADE ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 ROW_FORMAT=DYNAMIC COMMENT='AI文档分块表';

-- ----------------------------
-- ai_dict_word
-- ----------------------------
CREATE TABLE IF NOT EXISTS `ai_dict_word` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `index_name` varchar(100) NOT NULL COMMENT 'Elasticsearch 索引别名',
  `word` varchar(100) NOT NULL COMMENT '词条',
  `type` tinyint(4) NOT NULL COMMENT '1=扩展词, 2=停用词',
  `remark` varchar(255) DEFAULT NULL,
  `create_time` datetime DEFAULT CURRENT_TIMESTAMP,
  `updated_time` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `create_by` varchar(64) DEFAULT NULL COMMENT '创建者',
  `update_by` varchar(64) DEFAULT NULL COMMENT '更新者',
  PRIMARY KEY (`id`) USING BTREE,
  UNIQUE KEY `uk_index_type_word` (`index_name`,`type`,`word`) USING BTREE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 ROW_FORMAT=DYNAMIC;

-- ----------------------------
-- ai_documents
-- ----------------------------
CREATE TABLE IF NOT EXISTS `ai_documents` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '文档ID',
  `knowledge_id` bigint(20) NOT NULL COMMENT '所属知识库ID（必须为 level=2）',
  `title` varchar(255) NOT NULL COMMENT '文档标题',
  `doc_type` varchar(20) NOT NULL COMMENT '文档类型：text=纯文本，pdf=PDF文件',
  `file_path` varchar(512) DEFAULT NULL COMMENT '原始文件存储路径（如 OSS/S3）',
  `html_path` varchar(512) DEFAULT NULL COMMENT 'html 路径',
  `preview_status` varchar(32) DEFAULT NULL COMMENT 'none/pending/success/failed，预览子流程状态',
  `preview_error` varchar(500) DEFAULT NULL COMMENT '预览失败摘要',
  `total_pages` int(11) DEFAULT NULL COMMENT 'PDF总页数；text 类型可为1或NULL',
  `file_size` bigint(20) DEFAULT NULL COMMENT '主文件大小（单位：字节），用于统计与限流',
  `attachments` longtext COMMENT '附件列表',
  `tags` json DEFAULT NULL COMMENT '关键词',
  `status` varchar(10) NOT NULL DEFAULT 'enabled' COMMENT '文档状态：enabled=启用，disabled=禁用',
  `process_error` text COMMENT '处理失败原因',
  `create_time` datetime DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '最后更新时间',
  `create_by` varchar(255) DEFAULT NULL COMMENT '创建人',
  `update_by` varchar(255) DEFAULT NULL COMMENT '最后更新人',
  `deleted` bigint(20) NOT NULL DEFAULT '0' COMMENT '逻辑删除字段：deleted_at（时间戳，单位：毫秒）\r\n     * - 未删除：0\r\n     * - 已删除：当前时间戳（如 UNIX_TIMESTAMP() * 1000）',
  `version` int(11) DEFAULT '0',
  `process_retry_count` int(11) DEFAULT '0' COMMENT '已自动重试次数(0=未重试)',
  `next_retry_at` datetime DEFAULT NULL COMMENT '下次允许自动重试的时间(退避到期点;null=无需按时间等待)',
  `retryable` tinyint(4) DEFAULT '1' COMMENT '该失败是否可自动重试(1=可,0=确定类终态)',
  `need_audit` tinyint(4) DEFAULT '0' COMMENT '该批文档处理完成后是否需要审核(0=免审直接启用,1=待审核)',
  PRIMARY KEY (`id`) USING BTREE,
  KEY `idx_kb_id` (`knowledge_id`) USING BTREE,
  KEY `idx_doc_type` (`doc_type`) USING BTREE,
  KEY `idx_deleted` (`deleted`) USING BTREE,
  KEY `idx_status` (`status`) USING BTREE,
  KEY `idx_knowledge_id` (`knowledge_id`) USING BTREE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 ROW_FORMAT=DYNAMIC COMMENT='AI文档表';

-- ----------------------------
-- ai_document_audit
-- ----------------------------
CREATE TABLE IF NOT EXISTS `ai_document_audit` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '主键',
  `document_id` bigint(20) NOT NULL COMMENT '文档ID',
  `operation` varchar(20) DEFAULT 'approve' COMMENT '操作类型：add/delete/edit/approve',
  `applicant_id` varchar(64) DEFAULT NULL COMMENT '申请人',
  `applicant_name` varchar(100) DEFAULT NULL COMMENT '申请人姓名',
  `auditor_id` varchar(64) DEFAULT NULL COMMENT '审核人',
  `auditor_name` varchar(100) DEFAULT NULL COMMENT '审核人姓名',
  `result` varchar(20) NOT NULL COMMENT '审核结果：pass/reject',
  `comment` varchar(500) DEFAULT NULL COMMENT '反馈原因',
  `score` tinyint(4) DEFAULT NULL COMMENT '知识质量分：通过1或2；驳回0；历史未打分为NULL',
  `content_snapshot` longtext COMMENT '审核时文档内容快照(JSON)，含title/tags/contentFormatted/attachments/htmlPath等',
  `audit_time` datetime NOT NULL COMMENT '审核时间',
  `create_time` datetime DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  PRIMARY KEY (`id`) USING BTREE,
  KEY `idx_document_id` (`document_id`) USING BTREE,
  KEY `idx_create_time` (`create_time`) USING BTREE,
  KEY `idx_result` (`result`) USING BTREE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 ROW_FORMAT=DYNAMIC COMMENT='文档审核记录表';

-- ----------------------------
-- ai_document_flow
-- ----------------------------
CREATE TABLE IF NOT EXISTS `ai_document_flow` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '主键',
  `document_id` bigint(20) NOT NULL COMMENT '文档ID',
  `node_type` varchar(30) NOT NULL COMMENT '节点类型：create/submit/approve/resubmit/withdraw/edit',
  `node_status` varchar(20) NOT NULL COMMENT '节点状态：processing/pending/pass/reject/withdrawn',
  `operator_id` varchar(64) DEFAULT NULL COMMENT '操作人',
  `operator_name` varchar(100) DEFAULT NULL COMMENT '操作人姓名',
  `comment` varchar(500) DEFAULT NULL COMMENT '备注/反馈原因',
  `snapshot_json` longtext COMMENT '节点时的文档快照(JSON)',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '节点时间',
  PRIMARY KEY (`id`) USING BTREE,
  KEY `idx_document_time` (`document_id`,`create_time`) USING BTREE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 ROW_FORMAT=DYNAMIC COMMENT='文档流程节点表';

-- ----------------------------
-- ai_external_channel
-- ----------------------------
CREATE TABLE IF NOT EXISTS `ai_external_channel` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '主键',
  `channel_name` varchar(100) NOT NULL COMMENT '渠道名称',
  `channel_type` varchar(32) NOT NULL COMMENT '渠道类型：feishu等',
  `access_mode` varchar(16) NOT NULL DEFAULT 'im_bot' COMMENT '接入方式：im_bot聊天框 h5_app应用跳转',
  `agent_id` bigint(20) NOT NULL COMMENT '绑定智能体ID，关联 ai_agent.id',
  `web_search_enabled` char(1) NOT NULL DEFAULT '0' COMMENT '是否开启联网检索：0否 1是',
  `status` char(1) NOT NULL DEFAULT '0' COMMENT '0停用 1启用',
  `config` text COMMENT '渠道扩展配置JSON（飞书含 appId、appSecret）',
  `ws_holder` varchar(128) DEFAULT NULL COMMENT '当前持有 WS 的实例标识（Pod 名等）',
  `ws_lease_until` datetime DEFAULT NULL COMMENT 'WS 租约过期时间',
  `remark` varchar(500) DEFAULT NULL COMMENT '备注',
  `create_time` datetime DEFAULT CURRENT_TIMESTAMP,
  `update_time` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `create_by` varchar(64) DEFAULT '',
  `update_by` varchar(64) DEFAULT '',
  `del_flag` char(1) DEFAULT '0' COMMENT '0存在 2删除',
  PRIMARY KEY (`id`) USING BTREE,
  KEY `idx_channel_type` (`channel_type`) USING BTREE,
  KEY `idx_agent_id` (`agent_id`) USING BTREE,
  KEY `idx_status` (`status`) USING BTREE,
  KEY `idx_access_mode` (`access_mode`) USING BTREE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 ROW_FORMAT=DYNAMIC COMMENT='外部渠道配置表';

-- ----------------------------
-- ai_external_channel_session
-- ----------------------------
CREATE TABLE IF NOT EXISTS `ai_external_channel_session` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '主键',
  `channel_id` bigint(20) NOT NULL COMMENT '外部渠道配置ID',
  `feishu_open_id` varchar(128) NOT NULL COMMENT '飞书用户 open_id',
  `chat_id` varchar(128) NOT NULL DEFAULT '' COMMENT '飞书 chat_id，单聊群聊区分上下文',
  `session_id` bigint(20) DEFAULT NULL COMMENT 'ai_chat_session.id，首次对话成功后写入',
  `selected_knowledge_ids` varchar(500) DEFAULT NULL COMMENT '用户选中的知识库ID，逗号分隔',
  `update_time` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`) USING BTREE,
  UNIQUE KEY `uk_channel_user_chat` (`channel_id`,`feishu_open_id`,`chat_id`) USING BTREE,
  KEY `idx_session_id` (`session_id`) USING BTREE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 ROW_FORMAT=DYNAMIC COMMENT='外部渠道会话映射';

-- ----------------------------
-- ai_knowledge
-- ----------------------------
CREATE TABLE IF NOT EXISTS `ai_knowledge` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '主键ID',
  `parent_id` bigint(20) DEFAULT NULL COMMENT '父节点ID，NULL表示一级知识库',
  `name` varchar(100) NOT NULL COMMENT '知识库名称',
  `description` text COMMENT '描述信息',
  `level` tinyint(4) NOT NULL COMMENT '层级：1=一级知识库，2=二级知识库',
  `dept_id` bigint(20) NOT NULL COMMENT '所属部门ID，用于数据权限',
  `shared` tinyint(4) NOT NULL DEFAULT '0' COMMENT '是否共享：0=否，1=是（仅level=2）',
  `create_time` datetime DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '最后更新时间',
  `create_by` varchar(255) DEFAULT NULL COMMENT '创建人',
  `update_by` varchar(255) DEFAULT NULL COMMENT '最后更新人',
  `deleted` bigint(20) NOT NULL DEFAULT '0' COMMENT '逻辑删除标志：0=未删除，>0=删除时间戳（毫秒）',
  PRIMARY KEY (`id`) USING BTREE,
  UNIQUE KEY `uk_parent_name_deleted` (`parent_id`,`name`,`deleted`) USING BTREE,
  KEY `idx_parent_id` (`parent_id`) USING BTREE,
  KEY `idx_dept_id` (`dept_id`) USING BTREE,
  KEY `idx_level` (`level`) USING BTREE,
  KEY `idx_deleted` (`deleted`) USING BTREE,
  KEY `idx_dept_level` (`dept_id`,`level`) USING BTREE,
  CONSTRAINT `ai_knowledge_ibfk_1` FOREIGN KEY (`parent_id`) REFERENCES `ai_knowledge` (`id`) ON DELETE NO ACTION ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 ROW_FORMAT=DYNAMIC COMMENT='AI知识库节点表';

-- ----------------------------
-- ai_knowledge_share_dept
-- ----------------------------
CREATE TABLE IF NOT EXISTS `ai_knowledge_share_dept` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '主键',
  `knowledge_id` bigint(20) NOT NULL COMMENT '二级知识库ID',
  `dept_id` bigint(20) NOT NULL COMMENT '被共享的部门ID',
  `create_time` datetime DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  PRIMARY KEY (`id`) USING BTREE,
  UNIQUE KEY `uk_knowledge_dept` (`knowledge_id`,`dept_id`) USING BTREE,
  KEY `idx_dept_id` (`dept_id`) USING BTREE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 ROW_FORMAT=DYNAMIC COMMENT='知识库共享部门范围';

-- ----------------------------
-- ai_mcp_server
-- ----------------------------
CREATE TABLE IF NOT EXISTS `ai_mcp_server` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '主键',
  `name` varchar(64) NOT NULL COMMENT '唯一名称，用于工具前缀 mcp_<name>_<tool>',
  `display_name` varchar(128) NOT NULL COMMENT '展示名',
  `description` varchar(512) DEFAULT NULL COMMENT '用途说明',
  `transport` varchar(32) NOT NULL DEFAULT 'streamable-http' COMMENT 'streamable-http / sse',
  `url` varchar(1024) NOT NULL COMMENT '服务地址，http/https',
  `auth_header_name` varchar(64) DEFAULT 'Authorization' COMMENT '认证请求头名',
  `auth_header_value` varchar(2048) DEFAULT NULL COMMENT '认证请求头值；仅管理员可见',
  `tools_include` varchar(2048) DEFAULT NULL COMMENT '允许暴露的工具名，逗号分隔；空为全部',
  `enabled` tinyint(4) NOT NULL DEFAULT '1' COMMENT '全局启用开关',
  `del_flag` char(1) NOT NULL DEFAULT '0',
  `create_by` varchar(64) DEFAULT NULL,
  `create_time` datetime DEFAULT NULL,
  `update_by` varchar(64) DEFAULT NULL,
  `update_time` datetime DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_mcp_name` (`name`,`del_flag`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='工作台 MCP 服务配置';

-- ----------------------------
-- ai_mcp_user_preference
-- ----------------------------
CREATE TABLE IF NOT EXISTS `ai_mcp_user_preference` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '主键',
  `user_key` varchar(64) NOT NULL COMMENT '用户标识',
  `server_id` bigint(20) NOT NULL COMMENT 'MCP 服务 ID',
  `enabled` tinyint(4) NOT NULL DEFAULT '1' COMMENT '用户级启用开关',
  `disabled_tools` varchar(2048) DEFAULT NULL COMMENT '用户禁用的工具名，逗号分隔',
  `create_time` datetime DEFAULT NULL,
  `update_time` datetime DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_mcp_user_server` (`user_key`,`server_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='工作台 MCP 用户偏好';

-- ----------------------------
-- ai_model
-- ----------------------------
CREATE TABLE IF NOT EXISTS `ai_model` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '主键ID',
  `model_name` varchar(100) NOT NULL COMMENT '模型名称',
  `model_url` varchar(500) NOT NULL COMMENT '模型API地址',
  `api_key` varchar(500) DEFAULT NULL COMMENT 'API密钥',
  `model_desc` varchar(500) DEFAULT NULL COMMENT '模型描述',
  `provider_name` varchar(50) NOT NULL COMMENT '服务商标识(openai/ollama等)',
  `model_type` varchar(20) NOT NULL COMMENT '模型类型(embedding/chat)',
  `is_multimodal` tinyint(1) NOT NULL DEFAULT 0 COMMENT '对话模型是否支持多模态图片输入(0否 1是)',
  `status` char(1) NOT NULL DEFAULT '0' COMMENT '状态(0关闭 1开启)',
  `config` varchar(2000) DEFAULT NULL COMMENT '额外配置JSON',
  `create_time` datetime DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `create_by` varchar(64) DEFAULT '' COMMENT '创建人',
  `update_by` varchar(64) DEFAULT '' COMMENT '更新人',
  `del_flag` char(1) DEFAULT '0' COMMENT '删除标志(0存在 2删除)',
  PRIMARY KEY (`id`) USING BTREE,
  KEY `idx_model_type` (`model_type`) USING BTREE,
  KEY `idx_status` (`status`) USING BTREE,
  KEY `idx_del_flag` (`del_flag`) USING BTREE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 ROW_FORMAT=DYNAMIC COMMENT='AI模型管理表';

-- ----------------------------
-- ai_partner_chat_message
-- ----------------------------
CREATE TABLE IF NOT EXISTS `ai_partner_chat_message` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '主键',
  `session_id` bigint(20) NOT NULL COMMENT '会话ID',
  `role` varchar(20) NOT NULL COMMENT 'user / assistant / system',
  `content` mediumtext NOT NULL COMMENT '消息内容',
  `message_order` int(11) NOT NULL COMMENT '排序序号',
  `context_instance_id` bigint(20) DEFAULT NULL COMMENT '用户消息关联的技能实例（可选）',
  `context_agent_unique_key` varchar(64) DEFAULT NULL COMMENT '用户消息关联的知识库 Agent',
  `reply_to_message_id` bigint(20) DEFAULT NULL COMMENT '助手消息回复的用户消息 id',
  `quote_preview` varchar(200) DEFAULT NULL COMMENT '被回复问题摘要',
  `elapsed_ms` bigint(20) DEFAULT NULL COMMENT '生成耗时毫秒',
  `create_by` varchar(64) DEFAULT NULL,
  `create_time` datetime DEFAULT NULL,
  `update_by` varchar(64) DEFAULT NULL,
  `update_time` datetime DEFAULT NULL,
  `new_topic` tinyint(1) NOT NULL DEFAULT '0' COMMENT '该用户消息是否开启新话题（截断更早上下文）',
  PRIMARY KEY (`id`) USING BTREE,
  KEY `idx_partner_session_order` (`session_id`,`message_order`) USING BTREE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 ROW_FORMAT=DYNAMIC COMMENT='智能伙伴首页消息';

-- ----------------------------
-- ai_partner_chat_session
-- ----------------------------
CREATE TABLE IF NOT EXISTS `ai_partner_chat_session` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '主键',
  `title` varchar(200) NOT NULL DEFAULT '主对话' COMMENT '会话标题',
  `session_key` varchar(64) NOT NULL COMMENT '会话唯一标识',
  `user_key` varchar(64) NOT NULL COMMENT '用户标识（登录用户名）',
  `deleted` bigint(20) DEFAULT '0' COMMENT '逻辑删除时间戳（毫秒），0/NULL 表示未删除',
  `create_by` varchar(64) DEFAULT NULL,
  `create_time` datetime DEFAULT NULL,
  `update_by` varchar(64) DEFAULT NULL,
  `update_time` datetime DEFAULT NULL,
  PRIMARY KEY (`id`) USING BTREE,
  KEY `idx_partner_chat_user` (`user_key`,`deleted`) USING BTREE,
  KEY `idx_partner_session_key` (`session_key`) USING BTREE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 ROW_FORMAT=DYNAMIC COMMENT='智能伙伴首页会话';

-- ----------------------------
-- ai_skill
-- ----------------------------
CREATE TABLE IF NOT EXISTS `ai_skill` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `name` varchar(128) NOT NULL,
  `display_name` varchar(256) NOT NULL,
  `description` text,
  `icon_url` varchar(512) DEFAULT NULL,
  `tags` varchar(512) DEFAULT NULL,
  `is_public` tinyint(4) NOT NULL DEFAULT '0' COMMENT '0私有 1公开',
  `status` varchar(32) NOT NULL DEFAULT 'pending' COMMENT 'pending|active',
  `usage_count` bigint(20) DEFAULT '0',
  `product_count` bigint(20) DEFAULT '0',
  `del_flag` char(1) NOT NULL DEFAULT '0' COMMENT '0正常 1删除',
  `create_by` varchar(64) DEFAULT NULL,
  `create_time` datetime DEFAULT NULL,
  `update_by` varchar(64) DEFAULT NULL,
  `update_time` datetime DEFAULT NULL,
  `publish_key` varchar(64) DEFAULT NULL COMMENT '对外发布标识，首次发布生成，重新发布保持不变',
  `publish_status` varchar(16) NOT NULL DEFAULT 'close' COMMENT 'close=未发布或已下线 open=已对外发布',
  `publish_url` varchar(512) DEFAULT NULL COMMENT '页面访问路径快照',
  `skill_type` varchar(16) NOT NULL DEFAULT 'skill' COMMENT 'skill=技能型 tool=工具型',
  `model_id` bigint(20) DEFAULT NULL COMMENT '绑定的模型 id',
  PRIMARY KEY (`id`) USING BTREE,
  UNIQUE KEY `uk_ai_skill_name` (`name`) USING BTREE,
  UNIQUE KEY `uk_ai_skill_publish_key` (`publish_key`) USING BTREE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 ROW_FORMAT=DYNAMIC COMMENT='技能元数据';

-- ----------------------------
-- ai_skill_chat_message
-- ----------------------------
CREATE TABLE IF NOT EXISTS `ai_skill_chat_message` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '主键',
  `session_id` bigint(20) NOT NULL COMMENT '会话ID',
  `role` varchar(20) NOT NULL COMMENT 'user / assistant / system',
  `content` mediumtext NOT NULL COMMENT '消息内容',
  `message_order` int(11) NOT NULL COMMENT '排序序号',
  `reply_to_message_id` bigint(20) DEFAULT NULL COMMENT '助手消息回复的用户消息 id',
  `quote_preview` varchar(200) DEFAULT NULL COMMENT '被回复问题摘要',
  `elapsed_ms` bigint(20) DEFAULT NULL COMMENT '生成耗时毫秒',
  `create_by` varchar(64) DEFAULT NULL,
  `create_time` datetime DEFAULT NULL,
  `update_by` varchar(64) DEFAULT NULL,
  `update_time` datetime DEFAULT NULL,
  PRIMARY KEY (`id`) USING BTREE,
  KEY `idx_session_order` (`session_id`,`message_order`) USING BTREE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 ROW_FORMAT=DYNAMIC COMMENT='技能使用页消息';

-- ----------------------------
-- ai_skill_chat_session
-- ----------------------------
CREATE TABLE IF NOT EXISTS `ai_skill_chat_session` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '主键',
  `skill_id` bigint(20) NOT NULL COMMENT '技能ID',
  `instance_id` bigint(20) DEFAULT NULL COMMENT '技能实例ID',
  `title` varchar(200) NOT NULL COMMENT '会话标题',
  `session_key` varchar(64) NOT NULL COMMENT '会话唯一标识',
  `user_key` varchar(64) NOT NULL COMMENT '用户标识（登录用户名）',
  `deleted` bigint(20) DEFAULT '0' COMMENT '逻辑删除时间戳（毫秒），0/NULL 表示未删除',
  `create_by` varchar(64) DEFAULT NULL,
  `create_time` datetime DEFAULT NULL,
  `update_by` varchar(64) DEFAULT NULL,
  `update_time` datetime DEFAULT NULL,
  PRIMARY KEY (`id`) USING BTREE,
  KEY `idx_skill_user` (`skill_id`,`user_key`) USING BTREE,
  KEY `idx_session_key` (`session_key`) USING BTREE,
  KEY `idx_instance_user` (`instance_id`,`user_key`) USING BTREE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 ROW_FORMAT=DYNAMIC COMMENT='技能使用页会话';

-- ----------------------------
-- ai_skill_file
-- ----------------------------
CREATE TABLE IF NOT EXISTS `ai_skill_file` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `skill_id` bigint(20) NOT NULL,
  `file_path` varchar(512) NOT NULL,
  `file_content` mediumtext,
  PRIMARY KEY (`id`) USING BTREE,
  KEY `idx_ai_skill_file_skill` (`skill_id`) USING BTREE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 ROW_FORMAT=DYNAMIC COMMENT='技能包文件';

-- ----------------------------
-- ai_skill_instance
-- ----------------------------
CREATE TABLE IF NOT EXISTS `ai_skill_instance` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '实例ID，对应磁盘 users/{user}/skills/{id}/',
  `user_key` varchar(64) NOT NULL COMMENT '归属用户',
  `catalog_skill_id` bigint(20) NOT NULL COMMENT '目录技能 ai_skill.id',
  `source_instance_id` bigint(20) DEFAULT NULL COMMENT '安装来源实例',
  `instance_type` varchar(16) NOT NULL DEFAULT 'owned' COMMENT 'owned|installed',
  `workspace_path` varchar(512) DEFAULT NULL COMMENT '相对 profile 的工作区路径快照',
  `display_name` varchar(256) DEFAULT NULL COMMENT '实例展示名（默认同 catalog）',
  `status` varchar(16) NOT NULL DEFAULT 'active' COMMENT 'active|removed',
  `installed_at` datetime DEFAULT NULL,
  `del_flag` char(1) NOT NULL DEFAULT '0',
  `create_by` varchar(64) DEFAULT NULL,
  `create_time` datetime DEFAULT NULL,
  `update_by` varchar(64) DEFAULT NULL,
  `update_time` datetime DEFAULT NULL,
  PRIMARY KEY (`id`) USING BTREE,
  UNIQUE KEY `uk_user_catalog` (`user_key`,`catalog_skill_id`,`del_flag`) USING BTREE,
  KEY `idx_instance_user` (`user_key`,`status`) USING BTREE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 ROW_FORMAT=DYNAMIC COMMENT='技能个人实例';

-- ----------------------------
-- ai_web_search_dept_config
-- ----------------------------
CREATE TABLE IF NOT EXISTS `ai_web_search_dept_config` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '主键ID',
  `dept_id` bigint(20) NOT NULL COMMENT '部门ID',
  `enabled` tinyint(4) NOT NULL DEFAULT '0' COMMENT '是否允许该部门使用联网检索：0-否，1-是',
  `monthly_quota_per_user` int(11) NOT NULL DEFAULT '0' COMMENT '每人每月额度（次），0表示不限制',
  `create_by` varchar(64) DEFAULT NULL COMMENT '创建者',
  `create_time` datetime DEFAULT NULL COMMENT '创建时间',
  `update_by` varchar(64) DEFAULT NULL COMMENT '更新者',
  `update_time` datetime DEFAULT NULL COMMENT '更新时间',
  PRIMARY KEY (`id`) USING BTREE,
  UNIQUE KEY `uk_dept_id` (`dept_id`) USING BTREE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 ROW_FORMAT=DYNAMIC COMMENT='联网检索部门配置表';

-- ----------------------------
-- ai_web_search_usage
-- ----------------------------
CREATE TABLE IF NOT EXISTS `ai_web_search_usage` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '主键ID',
  `user_id` bigint(20) NOT NULL COMMENT '用户ID',
  `year_month` varchar(7) NOT NULL COMMENT '年月，格式 YYYY-MM',
  `usage_count` int(11) NOT NULL DEFAULT '0' COMMENT '当月已使用次数',
  `create_time` datetime DEFAULT NULL COMMENT '创建时间',
  `update_time` datetime DEFAULT NULL ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`) USING BTREE,
  UNIQUE KEY `uk_user_year_month` (`user_id`,`year_month`) USING BTREE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 ROW_FORMAT=DYNAMIC COMMENT='联网检索用量表';

-- ----------------------------
-- ai_workbench_skill
-- ----------------------------
CREATE TABLE IF NOT EXISTS `ai_workbench_skill` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '主键',
  `name` varchar(64) NOT NULL COMMENT '技能目录名，全局唯一',
  `display_name` varchar(128) NOT NULL COMMENT '展示名',
  `description` varchar(1024) DEFAULT NULL COMMENT '描述',
  `source` varchar(16) NOT NULL COMMENT 'BUILTIN/IMPORTED/GENERATED/EXTERNAL',
  `visibility` varchar(16) NOT NULL DEFAULT 'PRIVATE' COMMENT 'PUBLIC/PRIVATE',
  `owner_user_key` varchar(64) NOT NULL DEFAULT '' COMMENT '原始所有者/创建者；内置与外部为空串',
  `scope_key` varchar(64) GENERATED ALWAYS AS (if(`visibility` = 'PUBLIC','',`owner_user_key`)) STORED COMMENT '公开为空串，私有为 owner_user_key',
  `publish_status` varchar(16) NOT NULL DEFAULT 'NONE' COMMENT 'NONE/PENDING/APPROVED/REJECTED/OFFLINE',
  `published_at` datetime DEFAULT NULL COMMENT '最近一次公开时间',
  `published_by` varchar(64) DEFAULT NULL COMMENT '最近一次审核通过/下架操作人',
  `external_path` varchar(512) DEFAULT NULL COMMENT '外部技能绝对目录，仅 EXTERNAL',
  `version` varchar(32) NOT NULL DEFAULT '0.1.0' COMMENT '版本',
  `requires_mcp` varchar(512) DEFAULT NULL COMMENT '依赖的 MCP 服务，逗号分隔',
  `produces_files` tinyint(4) NOT NULL DEFAULT '0' COMMENT '是否产出文件',
  `status` varchar(16) NOT NULL DEFAULT 'active' COMMENT 'active/disabled',
  `del_flag` char(1) NOT NULL DEFAULT '0' COMMENT '0正常 1删除',
  `create_by` varchar(64) DEFAULT NULL,
  `create_time` datetime DEFAULT NULL,
  `update_by` varchar(64) DEFAULT NULL,
  `update_time` datetime DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_wb_skill_scope_name` (`scope_key`,`name`,`del_flag`),
  CONSTRAINT `chk_wb_skill_private_owner` CHECK ((`visibility` = 'PUBLIC') or (`owner_user_key` <> ''))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='工作台技能目录';

-- ----------------------------
-- ai_workbench_skill_file
-- ----------------------------
CREATE TABLE IF NOT EXISTS `ai_workbench_skill_file` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '主键',
  `skill_id` bigint(20) NOT NULL COMMENT '技能ID',
  `file_path` varchar(512) NOT NULL COMMENT '虚拟路径，如 /SKILL.md',
  `file_content` mediumtext COMMENT '文本文件内容',
  `file_data` longblob COMMENT '二进制文件内容，例如 docx 模板',
  PRIMARY KEY (`id`),
  KEY `idx_wb_skill_file` (`skill_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='工作台技能包文件';

-- ----------------------------
-- ai_workbench_skill_instance
-- ----------------------------
CREATE TABLE IF NOT EXISTS `ai_workbench_skill_instance` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '主键',
  `user_key` varchar(64) NOT NULL COMMENT '用户标识',
  `skill_id` bigint(20) NOT NULL COMMENT '技能ID',
  `workspace_path` varchar(512) DEFAULT NULL COMMENT '相对 profile 的工作区路径',
  `enabled` tinyint(4) NOT NULL DEFAULT '1' COMMENT '用户级启用开关',
  `status` varchar(16) NOT NULL DEFAULT 'active' COMMENT 'active/removed',
  `del_flag` char(1) NOT NULL DEFAULT '0' COMMENT '0正常 1删除',
  `create_time` datetime DEFAULT NULL,
  `update_time` datetime DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_wb_instance` (`user_key`,`skill_id`,`del_flag`),
  KEY `idx_wb_instance_user` (`user_key`,`status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='工作台用户技能实例';

-- ----------------------------
-- ai_workbench_skill_publish_request
-- ----------------------------
CREATE TABLE IF NOT EXISTS `ai_workbench_skill_publish_request` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `skill_id` bigint(20) NOT NULL COMMENT '技能ID',
  `skill_name` varchar(64) DEFAULT NULL COMMENT '申请时技能名快照',
  `applicant_user_key` varchar(64) NOT NULL COMMENT '申请人',
  `applicant_dept_id` bigint(20) DEFAULT NULL COMMENT '申请人部门快照',
  `status` varchar(16) NOT NULL COMMENT 'PENDING/APPROVED/REJECTED/CANCELLED/OFFLINE',
  `review_mode` varchar(16) NOT NULL DEFAULT 'REVIEW' COMMENT 'REVIEW/EXEMPT',
  `apply_reason` varchar(1024) DEFAULT NULL COMMENT '申请说明或免审查公开原因',
  `assigned_reviewer_user_key` varchar(64) DEFAULT NULL COMMENT '申请时指定的审核人；免审查时为空',
  `assigned_reviewer_dept_id` bigint(20) DEFAULT NULL COMMENT '指定审核人部门快照',
  `assigned_time` datetime DEFAULT NULL COMMENT '指派时间',
  `review_comment` varchar(1024) DEFAULT NULL COMMENT '审核意见；驳回时必填',
  `reviewer_user_key` varchar(64) DEFAULT NULL COMMENT '实际审核人',
  `reviewer_dept_id` bigint(20) DEFAULT NULL COMMENT '实际审核人部门快照',
  `review_time` datetime DEFAULT NULL,
  `skill_version` varchar(32) DEFAULT NULL COMMENT '申请时的技能版本',
  `content_hash` varchar(64) DEFAULT NULL COMMENT '申请内容哈希',
  `content_manifest` mediumtext DEFAULT NULL COMMENT '申请时文件清单快照 JSON',
  `create_time` datetime DEFAULT NULL,
  `update_time` datetime DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_wb_publish_status` (`status`,`create_time`),
  KEY `idx_wb_publish_reviewer` (`assigned_reviewer_user_key`,`status`),
  KEY `idx_wb_publish_skill` (`skill_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='工作台技能公开申请与审核记录';

-- ----------------------------
-- ai_workbench_skill_publish_log
-- ----------------------------
CREATE TABLE IF NOT EXISTS `ai_workbench_skill_publish_log` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `request_id` bigint(20) DEFAULT NULL COMMENT '申请ID；迁移遗留下架等无申请记录时为空',
  `skill_id` bigint(20) NOT NULL COMMENT '技能ID',
  `skill_name` varchar(64) DEFAULT NULL COMMENT '操作时技能名快照',
  `action` varchar(32) NOT NULL COMMENT 'APPLY/PASS/REJECT/CANCEL/OFFLINE/REASSIGN/EXEMPT_PUBLISH/CONFLICT_REJECT',
  `operator_user_key` varchar(64) NOT NULL COMMENT '操作人',
  `from_reviewer_user_key` varchar(64) DEFAULT NULL COMMENT '改派前审核人',
  `to_reviewer_user_key` varchar(64) DEFAULT NULL COMMENT '改派后审核人',
  `reason` varchar(1024) DEFAULT NULL COMMENT '改派/下架/冲突消解原因',
  `detail` mediumtext DEFAULT NULL COMMENT '操作明细 JSON，如审核检查项勾选快照',
  `create_time` datetime DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_wb_publish_log_request` (`request_id`),
  KEY `idx_wb_publish_log_skill` (`skill_id`,`create_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='工作台技能公开流程操作日志';

-- ----------------------------
-- batch_qa_item
-- ----------------------------
CREATE TABLE IF NOT EXISTS `batch_qa_item` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `run_id` bigint(20) NOT NULL,
  `task_id` bigint(20) DEFAULT NULL,
  `seq` int(11) NOT NULL COMMENT '题号 1..N',
  `variant_idx` int(11) NOT NULL DEFAULT '0' COMMENT '同一题多模型时下标 0..M-1',
  `question` text NOT NULL,
  `answer` mediumtext,
  `model` varchar(256) NOT NULL DEFAULT '' COMMENT '实际模型展示名',
  `ai_model_id` bigint(20) DEFAULT NULL COMMENT 'ai_model.id，默认模型为 NULL',
  `enable_web_search` tinyint(1) NOT NULL DEFAULT '0',
  `agent_unique_key` varchar(128) DEFAULT NULL,
  `knowledge_snapshot` text COMMENT '知识库 ID 列表 JSON',
  `started_at` datetime DEFAULT NULL,
  `ended_at` datetime DEFAULT NULL,
  `latency_ms` bigint(20) DEFAULT NULL,
  `status` varchar(32) NOT NULL DEFAULT 'pending' COMMENT 'pending/success/failed/skipped/cancelled/timeout',
  `error_message` varchar(2000) DEFAULT NULL,
  `references_json` mediumtext COMMENT '结构化参考来源 JSON（与聊天 references 一致）',
  `rating_score` tinyint(4) DEFAULT NULL COMMENT '人工评分 1-10（与强反馈一致）',
  `rating_comment` varchar(2000) DEFAULT NULL COMMENT '评分备注',
  `rated_at` datetime DEFAULT NULL,
  `rated_by` varchar(64) DEFAULT NULL,
  `create_time` datetime DEFAULT NULL,
  `update_time` datetime DEFAULT NULL,
  PRIMARY KEY (`id`) USING BTREE,
  UNIQUE KEY `uk_run_seq_variant` (`run_id`,`seq`,`variant_idx`) USING BTREE,
  KEY `idx_batch_item_run` (`run_id`) USING BTREE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 ROW_FORMAT=DYNAMIC COMMENT='批量评测明细';

-- ----------------------------
-- batch_qa_run
-- ----------------------------
CREATE TABLE IF NOT EXISTS `batch_qa_run` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '执行记录 run_id',
  `task_id` bigint(20) NOT NULL COMMENT '任务ID',
  `snapshot_json` mediumtext NOT NULL COMMENT '开跑时配置快照 JSON',
  `status` varchar(32) NOT NULL DEFAULT 'queued' COMMENT 'queued/running/succeeded/partial_failed/aborted',
  `total_items` int(11) NOT NULL DEFAULT '0' COMMENT '计划明细数',
  `done_count` int(11) NOT NULL DEFAULT '0',
  `success_count` int(11) NOT NULL DEFAULT '0',
  `fail_count` int(11) NOT NULL DEFAULT '0',
  `cancel_requested` tinyint(1) NOT NULL DEFAULT '0' COMMENT '请求终止',
  `started_at` datetime DEFAULT NULL,
  `finished_at` datetime DEFAULT NULL,
  `error_summary` varchar(2000) DEFAULT NULL,
  `create_by` varchar(64) DEFAULT NULL,
  `create_time` datetime DEFAULT NULL,
  `update_by` varchar(64) DEFAULT NULL,
  `update_time` datetime DEFAULT NULL,
  PRIMARY KEY (`id`) USING BTREE,
  KEY `idx_batch_run_task` (`task_id`) USING BTREE,
  KEY `idx_batch_run_status` (`status`) USING BTREE,
  KEY `idx_batch_run_create_time` (`create_time`) USING BTREE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 ROW_FORMAT=DYNAMIC COMMENT='批量评测执行记录';

-- ----------------------------
-- batch_qa_task
-- ----------------------------
CREATE TABLE IF NOT EXISTS `batch_qa_task` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '主键',
  `name` varchar(256) DEFAULT NULL COMMENT '任务名称',
  `agent_id` bigint(20) DEFAULT NULL COMMENT '智能体ID',
  `agent_unique_key` varchar(128) NOT NULL COMMENT '智能体 uniqueKey',
  `knowledge_ids_json` text NOT NULL COMMENT '选中知识库 ID 列表 JSON',
  `enable_web_search` tinyint(1) NOT NULL DEFAULT '0' COMMENT '是否联网',
  `model_ids_json` text NOT NULL COMMENT 'ai_model.id 列表 JSON，空数组表示使用默认聊天模型',
  `questions_json` mediumtext NOT NULL COMMENT '题目列表 JSON 数组',
  `question_count` int(11) NOT NULL DEFAULT '0' COMMENT '题目数量',
  `status` varchar(32) NOT NULL DEFAULT 'ready' COMMENT 'draft/ready',
  `del_flag` char(1) NOT NULL DEFAULT '0' COMMENT '0正常 1删除',
  `create_by` varchar(64) DEFAULT NULL,
  `create_time` datetime DEFAULT NULL,
  `update_by` varchar(64) DEFAULT NULL,
  `update_time` datetime DEFAULT NULL,
  `remark` varchar(500) DEFAULT NULL,
  PRIMARY KEY (`id`) USING BTREE,
  KEY `idx_batch_task_create_time` (`create_time`) USING BTREE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 ROW_FORMAT=DYNAMIC COMMENT='批量评测任务母本';

-- ----------------------------
-- gen_table
-- ----------------------------
CREATE TABLE IF NOT EXISTS `gen_table` (
  `table_id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '编号',
  `table_name` varchar(200) COLLATE utf8_bin DEFAULT '' COMMENT '表名称',
  `table_comment` varchar(500) COLLATE utf8_bin DEFAULT '' COMMENT '表描述',
  `sub_table_name` varchar(64) COLLATE utf8_bin DEFAULT NULL COMMENT '关联子表的表名',
  `sub_table_fk_name` varchar(64) COLLATE utf8_bin DEFAULT NULL COMMENT '子表关联的外键名',
  `class_name` varchar(100) COLLATE utf8_bin DEFAULT '' COMMENT '实体类名称',
  `tpl_category` varchar(200) COLLATE utf8_bin DEFAULT 'crud' COMMENT '使用的模板（crud单表操作 tree树表操作）',
  `tpl_web_type` varchar(30) COLLATE utf8_bin DEFAULT '' COMMENT '前端模板类型（element-ui模版 element-plus模版）',
  `package_name` varchar(100) COLLATE utf8_bin DEFAULT NULL COMMENT '生成包路径',
  `module_name` varchar(30) COLLATE utf8_bin DEFAULT NULL COMMENT '生成模块名',
  `business_name` varchar(30) COLLATE utf8_bin DEFAULT NULL COMMENT '生成业务名',
  `function_name` varchar(50) COLLATE utf8_bin DEFAULT NULL COMMENT '生成功能名',
  `function_author` varchar(50) COLLATE utf8_bin DEFAULT NULL COMMENT '生成功能作者',
  `gen_type` char(1) COLLATE utf8_bin DEFAULT '0' COMMENT '生成代码方式（0zip压缩包 1自定义路径）',
  `gen_path` varchar(200) COLLATE utf8_bin DEFAULT '/' COMMENT '生成路径（不填默认项目路径）',
  `options` varchar(1000) COLLATE utf8_bin DEFAULT NULL COMMENT '其它生成选项',
  `create_by` varchar(64) COLLATE utf8_bin DEFAULT '' COMMENT '创建者',
  `create_time` datetime DEFAULT NULL COMMENT '创建时间',
  `update_by` varchar(64) COLLATE utf8_bin DEFAULT '' COMMENT '更新者',
  `update_time` datetime DEFAULT NULL COMMENT '更新时间',
  `remark` varchar(500) COLLATE utf8_bin DEFAULT NULL COMMENT '备注',
  PRIMARY KEY (`table_id`) USING BTREE
) ENGINE=InnoDB DEFAULT CHARSET=utf8 COLLATE=utf8_bin ROW_FORMAT=DYNAMIC COMMENT='代码生成业务表';

-- ----------------------------
-- gen_table_column
-- ----------------------------
CREATE TABLE IF NOT EXISTS `gen_table_column` (
  `column_id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '编号',
  `table_id` bigint(20) DEFAULT NULL COMMENT '归属表编号',
  `column_name` varchar(200) COLLATE utf8_bin DEFAULT NULL COMMENT '列名称',
  `column_comment` varchar(500) COLLATE utf8_bin DEFAULT NULL COMMENT '列描述',
  `column_type` varchar(100) COLLATE utf8_bin DEFAULT NULL COMMENT '列类型',
  `java_type` varchar(500) COLLATE utf8_bin DEFAULT NULL COMMENT 'JAVA类型',
  `java_field` varchar(200) COLLATE utf8_bin DEFAULT NULL COMMENT 'JAVA字段名',
  `is_pk` char(1) COLLATE utf8_bin DEFAULT NULL COMMENT '是否主键（1是）',
  `is_increment` char(1) COLLATE utf8_bin DEFAULT NULL COMMENT '是否自增（1是）',
  `is_required` char(1) COLLATE utf8_bin DEFAULT NULL COMMENT '是否必填（1是）',
  `is_insert` char(1) COLLATE utf8_bin DEFAULT NULL COMMENT '是否为插入字段（1是）',
  `is_edit` char(1) COLLATE utf8_bin DEFAULT NULL COMMENT '是否编辑字段（1是）',
  `is_list` char(1) COLLATE utf8_bin DEFAULT NULL COMMENT '是否列表字段（1是）',
  `is_query` char(1) COLLATE utf8_bin DEFAULT NULL COMMENT '是否查询字段（1是）',
  `query_type` varchar(200) COLLATE utf8_bin DEFAULT 'EQ' COMMENT '查询方式（等于、不等于、大于、小于、范围）',
  `html_type` varchar(200) COLLATE utf8_bin DEFAULT NULL COMMENT '显示类型（文本框、文本域、下拉框、复选框、单选框、日期控件）',
  `dict_type` varchar(200) COLLATE utf8_bin DEFAULT '' COMMENT '字典类型',
  `sort` int(11) DEFAULT NULL COMMENT '排序',
  `create_by` varchar(64) COLLATE utf8_bin DEFAULT '' COMMENT '创建者',
  `create_time` datetime DEFAULT NULL COMMENT '创建时间',
  `update_by` varchar(64) COLLATE utf8_bin DEFAULT '' COMMENT '更新者',
  `update_time` datetime DEFAULT NULL COMMENT '更新时间',
  PRIMARY KEY (`column_id`) USING BTREE
) ENGINE=InnoDB DEFAULT CHARSET=utf8 COLLATE=utf8_bin ROW_FORMAT=DYNAMIC COMMENT='代码生成业务表字段';

-- ----------------------------
-- QRTZ_BLOB_TRIGGERS
-- ----------------------------
CREATE TABLE IF NOT EXISTS `QRTZ_BLOB_TRIGGERS` (
  `sched_name` varchar(120) COLLATE utf8_bin NOT NULL COMMENT '调度名称',
  `trigger_name` varchar(200) COLLATE utf8_bin NOT NULL COMMENT 'qrtz_triggers表trigger_name的外键',
  `trigger_group` varchar(200) COLLATE utf8_bin NOT NULL COMMENT 'qrtz_triggers表trigger_group的外键',
  `blob_data` blob COMMENT '存放持久化Trigger对象',
  PRIMARY KEY (`sched_name`,`trigger_name`,`trigger_group`) USING BTREE,
  CONSTRAINT `QRTZ_BLOB_TRIGGERS_ibfk_1` FOREIGN KEY (`sched_name`, `trigger_name`, `trigger_group`) REFERENCES `QRTZ_TRIGGERS` (`sched_name`, `trigger_name`, `trigger_group`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8 COLLATE=utf8_bin ROW_FORMAT=DYNAMIC COMMENT='Blob类型的触发器表';

-- ----------------------------
-- QRTZ_CALENDARS
-- ----------------------------
CREATE TABLE IF NOT EXISTS `QRTZ_CALENDARS` (
  `sched_name` varchar(120) COLLATE utf8_bin NOT NULL COMMENT '调度名称',
  `calendar_name` varchar(200) COLLATE utf8_bin NOT NULL COMMENT '日历名称',
  `calendar` blob NOT NULL COMMENT '存放持久化calendar对象',
  PRIMARY KEY (`sched_name`,`calendar_name`) USING BTREE
) ENGINE=InnoDB DEFAULT CHARSET=utf8 COLLATE=utf8_bin ROW_FORMAT=DYNAMIC COMMENT='日历信息表';

-- ----------------------------
-- QRTZ_CRON_TRIGGERS
-- ----------------------------
CREATE TABLE IF NOT EXISTS `QRTZ_CRON_TRIGGERS` (
  `sched_name` varchar(120) COLLATE utf8_bin NOT NULL COMMENT '调度名称',
  `trigger_name` varchar(200) COLLATE utf8_bin NOT NULL COMMENT 'qrtz_triggers表trigger_name的外键',
  `trigger_group` varchar(200) COLLATE utf8_bin NOT NULL COMMENT 'qrtz_triggers表trigger_group的外键',
  `cron_expression` varchar(200) COLLATE utf8_bin NOT NULL COMMENT 'cron表达式',
  `time_zone_id` varchar(80) COLLATE utf8_bin DEFAULT NULL COMMENT '时区',
  PRIMARY KEY (`sched_name`,`trigger_name`,`trigger_group`) USING BTREE,
  CONSTRAINT `QRTZ_CRON_TRIGGERS_ibfk_1` FOREIGN KEY (`sched_name`, `trigger_name`, `trigger_group`) REFERENCES `QRTZ_TRIGGERS` (`sched_name`, `trigger_name`, `trigger_group`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8 COLLATE=utf8_bin ROW_FORMAT=DYNAMIC COMMENT='Cron类型的触发器表';

-- ----------------------------
-- QRTZ_FIRED_TRIGGERS
-- ----------------------------
CREATE TABLE IF NOT EXISTS `QRTZ_FIRED_TRIGGERS` (
  `sched_name` varchar(120) COLLATE utf8_bin NOT NULL COMMENT '调度名称',
  `entry_id` varchar(95) COLLATE utf8_bin NOT NULL COMMENT '调度器实例id',
  `trigger_name` varchar(200) COLLATE utf8_bin NOT NULL COMMENT 'qrtz_triggers表trigger_name的外键',
  `trigger_group` varchar(200) COLLATE utf8_bin NOT NULL COMMENT 'qrtz_triggers表trigger_group的外键',
  `instance_name` varchar(200) COLLATE utf8_bin NOT NULL COMMENT '调度器实例名',
  `fired_time` bigint(13) NOT NULL COMMENT '触发的时间',
  `sched_time` bigint(13) NOT NULL COMMENT '定时器制定的时间',
  `priority` int(11) NOT NULL COMMENT '优先级',
  `state` varchar(16) COLLATE utf8_bin NOT NULL COMMENT '状态',
  `job_name` varchar(200) COLLATE utf8_bin DEFAULT NULL COMMENT '任务名称',
  `job_group` varchar(200) COLLATE utf8_bin DEFAULT NULL COMMENT '任务组名',
  `is_nonconcurrent` varchar(1) COLLATE utf8_bin DEFAULT NULL COMMENT '是否并发',
  `requests_recovery` varchar(1) COLLATE utf8_bin DEFAULT NULL COMMENT '是否接受恢复执行',
  PRIMARY KEY (`sched_name`,`entry_id`) USING BTREE
) ENGINE=InnoDB DEFAULT CHARSET=utf8 COLLATE=utf8_bin ROW_FORMAT=DYNAMIC COMMENT='已触发的触发器表';

-- ----------------------------
-- QRTZ_JOB_DETAILS
-- ----------------------------
CREATE TABLE IF NOT EXISTS `QRTZ_JOB_DETAILS` (
  `sched_name` varchar(120) COLLATE utf8_bin NOT NULL COMMENT '调度名称',
  `job_name` varchar(200) COLLATE utf8_bin NOT NULL COMMENT '任务名称',
  `job_group` varchar(200) COLLATE utf8_bin NOT NULL COMMENT '任务组名',
  `description` varchar(250) COLLATE utf8_bin DEFAULT NULL COMMENT '相关介绍',
  `job_class_name` varchar(250) COLLATE utf8_bin NOT NULL COMMENT '执行任务类名称',
  `is_durable` varchar(1) COLLATE utf8_bin NOT NULL COMMENT '是否持久化',
  `is_nonconcurrent` varchar(1) COLLATE utf8_bin NOT NULL COMMENT '是否并发',
  `is_update_data` varchar(1) COLLATE utf8_bin NOT NULL COMMENT '是否更新数据',
  `requests_recovery` varchar(1) COLLATE utf8_bin NOT NULL COMMENT '是否接受恢复执行',
  `job_data` blob COMMENT '存放持久化job对象',
  PRIMARY KEY (`sched_name`,`job_name`,`job_group`) USING BTREE
) ENGINE=InnoDB DEFAULT CHARSET=utf8 COLLATE=utf8_bin ROW_FORMAT=DYNAMIC COMMENT='任务详细信息表';

-- ----------------------------
-- QRTZ_LOCKS
-- ----------------------------
CREATE TABLE IF NOT EXISTS `QRTZ_LOCKS` (
  `sched_name` varchar(120) COLLATE utf8_bin NOT NULL COMMENT '调度名称',
  `lock_name` varchar(40) COLLATE utf8_bin NOT NULL COMMENT '悲观锁名称',
  PRIMARY KEY (`sched_name`,`lock_name`) USING BTREE
) ENGINE=InnoDB DEFAULT CHARSET=utf8 COLLATE=utf8_bin ROW_FORMAT=DYNAMIC COMMENT='存储的悲观锁信息表';

-- ----------------------------
-- QRTZ_PAUSED_TRIGGER_GRPS
-- ----------------------------
CREATE TABLE IF NOT EXISTS `QRTZ_PAUSED_TRIGGER_GRPS` (
  `sched_name` varchar(120) COLLATE utf8_bin NOT NULL COMMENT '调度名称',
  `trigger_group` varchar(200) COLLATE utf8_bin NOT NULL COMMENT 'qrtz_triggers表trigger_group的外键',
  PRIMARY KEY (`sched_name`,`trigger_group`) USING BTREE
) ENGINE=InnoDB DEFAULT CHARSET=utf8 COLLATE=utf8_bin ROW_FORMAT=DYNAMIC COMMENT='暂停的触发器表';

-- ----------------------------
-- QRTZ_SCHEDULER_STATE
-- ----------------------------
CREATE TABLE IF NOT EXISTS `QRTZ_SCHEDULER_STATE` (
  `sched_name` varchar(120) COLLATE utf8_bin NOT NULL COMMENT '调度名称',
  `instance_name` varchar(200) COLLATE utf8_bin NOT NULL COMMENT '实例名称',
  `last_checkin_time` bigint(13) NOT NULL COMMENT '上次检查时间',
  `checkin_interval` bigint(13) NOT NULL COMMENT '检查间隔时间',
  PRIMARY KEY (`sched_name`,`instance_name`) USING BTREE
) ENGINE=InnoDB DEFAULT CHARSET=utf8 COLLATE=utf8_bin ROW_FORMAT=DYNAMIC COMMENT='调度器状态表';

-- ----------------------------
-- QRTZ_SIMPLE_TRIGGERS
-- ----------------------------
CREATE TABLE IF NOT EXISTS `QRTZ_SIMPLE_TRIGGERS` (
  `sched_name` varchar(120) COLLATE utf8_bin NOT NULL COMMENT '调度名称',
  `trigger_name` varchar(200) COLLATE utf8_bin NOT NULL COMMENT 'qrtz_triggers表trigger_name的外键',
  `trigger_group` varchar(200) COLLATE utf8_bin NOT NULL COMMENT 'qrtz_triggers表trigger_group的外键',
  `repeat_count` bigint(7) NOT NULL COMMENT '重复的次数统计',
  `repeat_interval` bigint(12) NOT NULL COMMENT '重复的间隔时间',
  `times_triggered` bigint(10) NOT NULL COMMENT '已经触发的次数',
  PRIMARY KEY (`sched_name`,`trigger_name`,`trigger_group`) USING BTREE,
  CONSTRAINT `QRTZ_SIMPLE_TRIGGERS_ibfk_1` FOREIGN KEY (`sched_name`, `trigger_name`, `trigger_group`) REFERENCES `QRTZ_TRIGGERS` (`sched_name`, `trigger_name`, `trigger_group`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8 COLLATE=utf8_bin ROW_FORMAT=DYNAMIC COMMENT='简单触发器的信息表';

-- ----------------------------
-- QRTZ_SIMPROP_TRIGGERS
-- ----------------------------
CREATE TABLE IF NOT EXISTS `QRTZ_SIMPROP_TRIGGERS` (
  `sched_name` varchar(120) COLLATE utf8_bin NOT NULL COMMENT '调度名称',
  `trigger_name` varchar(200) COLLATE utf8_bin NOT NULL COMMENT 'qrtz_triggers表trigger_name的外键',
  `trigger_group` varchar(200) COLLATE utf8_bin NOT NULL COMMENT 'qrtz_triggers表trigger_group的外键',
  `str_prop_1` varchar(512) COLLATE utf8_bin DEFAULT NULL COMMENT 'String类型的trigger的第一个参数',
  `str_prop_2` varchar(512) COLLATE utf8_bin DEFAULT NULL COMMENT 'String类型的trigger的第二个参数',
  `str_prop_3` varchar(512) COLLATE utf8_bin DEFAULT NULL COMMENT 'String类型的trigger的第三个参数',
  `int_prop_1` int(11) DEFAULT NULL COMMENT 'int类型的trigger的第一个参数',
  `int_prop_2` int(11) DEFAULT NULL COMMENT 'int类型的trigger的第二个参数',
  `long_prop_1` bigint(20) DEFAULT NULL COMMENT 'long类型的trigger的第一个参数',
  `long_prop_2` bigint(20) DEFAULT NULL COMMENT 'long类型的trigger的第二个参数',
  `dec_prop_1` decimal(13,4) DEFAULT NULL COMMENT 'decimal类型的trigger的第一个参数',
  `dec_prop_2` decimal(13,4) DEFAULT NULL COMMENT 'decimal类型的trigger的第二个参数',
  `bool_prop_1` varchar(1) COLLATE utf8_bin DEFAULT NULL COMMENT 'Boolean类型的trigger的第一个参数',
  `bool_prop_2` varchar(1) COLLATE utf8_bin DEFAULT NULL COMMENT 'Boolean类型的trigger的第二个参数',
  PRIMARY KEY (`sched_name`,`trigger_name`,`trigger_group`) USING BTREE,
  CONSTRAINT `QRTZ_SIMPROP_TRIGGERS_ibfk_1` FOREIGN KEY (`sched_name`, `trigger_name`, `trigger_group`) REFERENCES `QRTZ_TRIGGERS` (`sched_name`, `trigger_name`, `trigger_group`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8 COLLATE=utf8_bin ROW_FORMAT=DYNAMIC COMMENT='同步机制的行锁表';

-- ----------------------------
-- QRTZ_TRIGGERS
-- ----------------------------
CREATE TABLE IF NOT EXISTS `QRTZ_TRIGGERS` (
  `sched_name` varchar(120) COLLATE utf8_bin NOT NULL COMMENT '调度名称',
  `trigger_name` varchar(200) COLLATE utf8_bin NOT NULL COMMENT '触发器的名字',
  `trigger_group` varchar(200) COLLATE utf8_bin NOT NULL COMMENT '触发器所属组的名字',
  `job_name` varchar(200) COLLATE utf8_bin NOT NULL COMMENT 'qrtz_job_details表job_name的外键',
  `job_group` varchar(200) COLLATE utf8_bin NOT NULL COMMENT 'qrtz_job_details表job_group的外键',
  `description` varchar(250) COLLATE utf8_bin DEFAULT NULL COMMENT '相关介绍',
  `next_fire_time` bigint(13) DEFAULT NULL COMMENT '上一次触发时间（毫秒）',
  `prev_fire_time` bigint(13) DEFAULT NULL COMMENT '下一次触发时间（默认为-1表示不触发）',
  `priority` int(11) DEFAULT NULL COMMENT '优先级',
  `trigger_state` varchar(16) COLLATE utf8_bin NOT NULL COMMENT '触发器状态',
  `trigger_type` varchar(8) COLLATE utf8_bin NOT NULL COMMENT '触发器的类型',
  `start_time` bigint(13) NOT NULL COMMENT '开始时间',
  `end_time` bigint(13) DEFAULT NULL COMMENT '结束时间',
  `calendar_name` varchar(200) COLLATE utf8_bin DEFAULT NULL COMMENT '日程表名称',
  `misfire_instr` smallint(2) DEFAULT NULL COMMENT '补偿执行的策略',
  `job_data` blob COMMENT '存放持久化job对象',
  PRIMARY KEY (`sched_name`,`trigger_name`,`trigger_group`) USING BTREE,
  KEY `sched_name` (`sched_name`,`job_name`,`job_group`) USING BTREE,
  CONSTRAINT `QRTZ_TRIGGERS_ibfk_1` FOREIGN KEY (`sched_name`, `job_name`, `job_group`) REFERENCES `QRTZ_JOB_DETAILS` (`sched_name`, `job_name`, `job_group`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8 COLLATE=utf8_bin ROW_FORMAT=DYNAMIC COMMENT='触发器详细信息表';

-- ----------------------------
-- sys_api_key
-- ----------------------------
CREATE TABLE IF NOT EXISTS `sys_api_key` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '主键ID',
  `key_hash` varchar(255) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT 'API密钥的PBKDF2哈希值',
  `owner_id` bigint(20) NOT NULL COMMENT '密钥拥有者ID（如用户ID）',
  `name` varchar(100) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '密钥名称',
  `enabled` tinyint(1) DEFAULT '1' COMMENT '是否启用（1=启用，0=禁用）',
  `expires_at` datetime(3) DEFAULT NULL COMMENT '过期时间，NULL表示永久有效',
  `create_by` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '创建者',
  `create_time` datetime DEFAULT NULL COMMENT '创建时间（BaseEntity）',
  `update_by` varchar(64) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '更新者',
  `update_time` datetime DEFAULT NULL COMMENT '更新时间',
  `remark` varchar(500) COLLATE utf8mb4_unicode_ci DEFAULT NULL COMMENT '备注',
  PRIMARY KEY (`id`) USING BTREE,
  UNIQUE KEY `uk_key_hash` (`key_hash`) USING BTREE,
  KEY `idx_owner_id` (`owner_id`) USING BTREE,
  KEY `idx_expires_at` (`expires_at`) USING BTREE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci ROW_FORMAT=DYNAMIC COMMENT='AI模块API密钥表';

-- ----------------------------
-- sys_config
-- ----------------------------
CREATE TABLE IF NOT EXISTS `sys_config` (
  `config_id` int(5) NOT NULL AUTO_INCREMENT COMMENT '参数主键',
  `config_name` varchar(100) COLLATE utf8_bin DEFAULT '' COMMENT '参数名称',
  `config_key` varchar(100) COLLATE utf8_bin DEFAULT '' COMMENT '参数键名',
  `config_value` varchar(500) COLLATE utf8_bin DEFAULT '' COMMENT '参数键值',
  `config_type` char(1) COLLATE utf8_bin DEFAULT 'N' COMMENT '系统内置（Y是 N否）',
  `create_by` varchar(64) COLLATE utf8_bin DEFAULT '' COMMENT '创建者',
  `create_time` datetime DEFAULT NULL COMMENT '创建时间',
  `update_by` varchar(64) COLLATE utf8_bin DEFAULT '' COMMENT '更新者',
  `update_time` datetime DEFAULT NULL COMMENT '更新时间',
  `remark` varchar(500) COLLATE utf8_bin DEFAULT NULL COMMENT '备注',
  PRIMARY KEY (`config_id`) USING BTREE
) ENGINE=InnoDB DEFAULT CHARSET=utf8 COLLATE=utf8_bin ROW_FORMAT=DYNAMIC COMMENT='参数配置表';

-- ----------------------------
-- sys_dept
-- ----------------------------
CREATE TABLE IF NOT EXISTS `sys_dept` (
  `dept_id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '部门id',
  `parent_id` bigint(20) DEFAULT '0' COMMENT '父部门id',
  `ancestors` varchar(50) COLLATE utf8_bin DEFAULT '' COMMENT '祖级列表',
  `dept_name` varchar(30) COLLATE utf8_bin DEFAULT '' COMMENT '部门名称',
  `order_num` int(4) DEFAULT '0' COMMENT '显示顺序',
  `leader` varchar(20) COLLATE utf8_bin DEFAULT NULL COMMENT '负责人',
  `phone` varchar(11) COLLATE utf8_bin DEFAULT NULL COMMENT '联系电话',
  `email` varchar(50) COLLATE utf8_bin DEFAULT NULL COMMENT '邮箱',
  `status` char(1) COLLATE utf8_bin DEFAULT '0' COMMENT '部门状态（0正常 1停用）',
  `del_flag` char(1) COLLATE utf8_bin DEFAULT '0' COMMENT '删除标志（0代表存在 2代表删除）',
  `create_by` varchar(64) COLLATE utf8_bin DEFAULT '' COMMENT '创建者',
  `create_time` datetime DEFAULT NULL COMMENT '创建时间',
  `update_by` varchar(64) COLLATE utf8_bin DEFAULT '' COMMENT '更新者',
  `update_time` datetime DEFAULT NULL COMMENT '更新时间',
  PRIMARY KEY (`dept_id`) USING BTREE
) ENGINE=InnoDB DEFAULT CHARSET=utf8 COLLATE=utf8_bin ROW_FORMAT=DYNAMIC COMMENT='部门表';

-- ----------------------------
-- sys_dict_data
-- ----------------------------
CREATE TABLE IF NOT EXISTS `sys_dict_data` (
  `dict_code` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '字典编码',
  `dict_sort` int(4) DEFAULT '0' COMMENT '字典排序',
  `dict_label` varchar(100) COLLATE utf8_bin DEFAULT '' COMMENT '字典标签',
  `dict_value` varchar(100) COLLATE utf8_bin DEFAULT '' COMMENT '字典键值',
  `dict_type` varchar(100) COLLATE utf8_bin DEFAULT '' COMMENT '字典类型',
  `css_class` varchar(100) COLLATE utf8_bin DEFAULT NULL COMMENT '样式属性（其他样式扩展）',
  `list_class` varchar(100) COLLATE utf8_bin DEFAULT NULL COMMENT '表格回显样式',
  `is_default` char(1) COLLATE utf8_bin DEFAULT 'N' COMMENT '是否默认（Y是 N否）',
  `status` char(1) COLLATE utf8_bin DEFAULT '0' COMMENT '状态（0正常 1停用）',
  `create_by` varchar(64) COLLATE utf8_bin DEFAULT '' COMMENT '创建者',
  `create_time` datetime DEFAULT NULL COMMENT '创建时间',
  `update_by` varchar(64) COLLATE utf8_bin DEFAULT '' COMMENT '更新者',
  `update_time` datetime DEFAULT NULL COMMENT '更新时间',
  `remark` varchar(500) COLLATE utf8_bin DEFAULT NULL COMMENT '备注',
  PRIMARY KEY (`dict_code`) USING BTREE
) ENGINE=InnoDB DEFAULT CHARSET=utf8 COLLATE=utf8_bin ROW_FORMAT=DYNAMIC COMMENT='字典数据表';

-- ----------------------------
-- sys_dict_type
-- ----------------------------
CREATE TABLE IF NOT EXISTS `sys_dict_type` (
  `dict_id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '字典主键',
  `dict_name` varchar(100) COLLATE utf8_bin DEFAULT '' COMMENT '字典名称',
  `dict_type` varchar(100) COLLATE utf8_bin DEFAULT '' COMMENT '字典类型',
  `status` char(1) COLLATE utf8_bin DEFAULT '0' COMMENT '状态（0正常 1停用）',
  `create_by` varchar(64) COLLATE utf8_bin DEFAULT '' COMMENT '创建者',
  `create_time` datetime DEFAULT NULL COMMENT '创建时间',
  `update_by` varchar(64) COLLATE utf8_bin DEFAULT '' COMMENT '更新者',
  `update_time` datetime DEFAULT NULL COMMENT '更新时间',
  `remark` varchar(500) COLLATE utf8_bin DEFAULT NULL COMMENT '备注',
  PRIMARY KEY (`dict_id`) USING BTREE,
  UNIQUE KEY `dict_type` (`dict_type`) USING BTREE
) ENGINE=InnoDB DEFAULT CHARSET=utf8 COLLATE=utf8_bin ROW_FORMAT=DYNAMIC COMMENT='字典类型表';

-- ----------------------------
-- sys_job
-- ----------------------------
CREATE TABLE IF NOT EXISTS `sys_job` (
  `job_id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '任务ID',
  `job_name` varchar(64) COLLATE utf8_bin NOT NULL DEFAULT '' COMMENT '任务名称',
  `job_group` varchar(64) COLLATE utf8_bin NOT NULL DEFAULT 'DEFAULT' COMMENT '任务组名',
  `invoke_target` varchar(500) COLLATE utf8_bin NOT NULL COMMENT '调用目标字符串',
  `cron_expression` varchar(255) COLLATE utf8_bin DEFAULT '' COMMENT 'cron执行表达式',
  `misfire_policy` varchar(20) COLLATE utf8_bin DEFAULT '3' COMMENT '计划执行错误策略（1立即执行 2执行一次 3放弃执行）',
  `concurrent` char(1) COLLATE utf8_bin DEFAULT '1' COMMENT '是否并发执行（0允许 1禁止）',
  `status` char(1) COLLATE utf8_bin DEFAULT '0' COMMENT '状态（0正常 1暂停）',
  `create_by` varchar(64) COLLATE utf8_bin DEFAULT '' COMMENT '创建者',
  `create_time` datetime DEFAULT NULL COMMENT '创建时间',
  `update_by` varchar(64) COLLATE utf8_bin DEFAULT '' COMMENT '更新者',
  `update_time` datetime DEFAULT NULL COMMENT '更新时间',
  `remark` varchar(500) COLLATE utf8_bin DEFAULT '' COMMENT '备注信息',
  PRIMARY KEY (`job_id`,`job_name`,`job_group`) USING BTREE
) ENGINE=InnoDB DEFAULT CHARSET=utf8 COLLATE=utf8_bin ROW_FORMAT=DYNAMIC COMMENT='定时任务调度表';

-- ----------------------------
-- sys_job_log
-- ----------------------------
CREATE TABLE IF NOT EXISTS `sys_job_log` (
  `job_log_id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '任务日志ID',
  `job_name` varchar(64) COLLATE utf8_bin NOT NULL COMMENT '任务名称',
  `job_group` varchar(64) COLLATE utf8_bin NOT NULL COMMENT '任务组名',
  `invoke_target` varchar(500) COLLATE utf8_bin NOT NULL COMMENT '调用目标字符串',
  `job_message` varchar(500) COLLATE utf8_bin DEFAULT NULL COMMENT '日志信息',
  `status` char(1) COLLATE utf8_bin DEFAULT '0' COMMENT '执行状态（0正常 1失败）',
  `exception_info` varchar(2000) COLLATE utf8_bin DEFAULT '' COMMENT '异常信息',
  `create_time` datetime DEFAULT NULL COMMENT '创建时间',
  PRIMARY KEY (`job_log_id`) USING BTREE
) ENGINE=InnoDB DEFAULT CHARSET=utf8 COLLATE=utf8_bin ROW_FORMAT=DYNAMIC COMMENT='定时任务调度日志表';

-- ----------------------------
-- sys_logininfor
-- ----------------------------
CREATE TABLE IF NOT EXISTS `sys_logininfor` (
  `info_id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '访问ID',
  `user_name` varchar(50) COLLATE utf8_bin DEFAULT '' COMMENT '用户账号',
  `ipaddr` varchar(128) COLLATE utf8_bin DEFAULT '' COMMENT '登录IP地址',
  `login_location` varchar(255) COLLATE utf8_bin DEFAULT '' COMMENT '登录地点',
  `browser` varchar(50) COLLATE utf8_bin DEFAULT '' COMMENT '浏览器类型',
  `os` varchar(50) COLLATE utf8_bin DEFAULT '' COMMENT '操作系统',
  `status` char(1) COLLATE utf8_bin DEFAULT '0' COMMENT '登录状态（0成功 1失败）',
  `msg` varchar(255) COLLATE utf8_bin DEFAULT '' COMMENT '提示消息',
  `login_time` datetime DEFAULT NULL COMMENT '访问时间',
  PRIMARY KEY (`info_id`) USING BTREE,
  KEY `idx_sys_logininfor_s` (`status`) USING BTREE,
  KEY `idx_sys_logininfor_lt` (`login_time`) USING BTREE
) ENGINE=InnoDB DEFAULT CHARSET=utf8 COLLATE=utf8_bin ROW_FORMAT=DYNAMIC COMMENT='系统访问记录';

-- ----------------------------
-- sys_menu
-- ----------------------------
CREATE TABLE IF NOT EXISTS `sys_menu` (
  `menu_id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '菜单ID',
  `menu_name` varchar(50) COLLATE utf8_bin NOT NULL COMMENT '菜单名称',
  `parent_id` bigint(20) DEFAULT '0' COMMENT '父菜单ID',
  `order_num` int(4) DEFAULT '0' COMMENT '显示顺序',
  `path` varchar(200) COLLATE utf8_bin DEFAULT '' COMMENT '路由地址',
  `component` varchar(255) COLLATE utf8_bin DEFAULT NULL COMMENT '组件路径',
  `query` varchar(255) COLLATE utf8_bin DEFAULT NULL COMMENT '路由参数',
  `route_name` varchar(50) COLLATE utf8_bin DEFAULT '' COMMENT '路由名称',
  `is_frame` int(1) DEFAULT '1' COMMENT '是否为外链（0是 1否）',
  `is_cache` int(1) DEFAULT '0' COMMENT '是否缓存（0缓存 1不缓存）',
  `menu_type` char(1) COLLATE utf8_bin DEFAULT '' COMMENT '菜单类型（M目录 C菜单 F按钮）',
  `visible` char(1) COLLATE utf8_bin DEFAULT '0' COMMENT '菜单状态（0显示 1隐藏）',
  `status` char(1) COLLATE utf8_bin DEFAULT '0' COMMENT '菜单状态（0正常 1停用）',
  `perms` varchar(100) COLLATE utf8_bin DEFAULT NULL COMMENT '权限标识',
  `icon` varchar(100) COLLATE utf8_bin DEFAULT '#' COMMENT '菜单图标',
  `create_by` varchar(64) COLLATE utf8_bin DEFAULT '' COMMENT '创建者',
  `create_time` datetime DEFAULT NULL COMMENT '创建时间',
  `update_by` varchar(64) COLLATE utf8_bin DEFAULT '' COMMENT '更新者',
  `update_time` datetime DEFAULT NULL COMMENT '更新时间',
  `remark` varchar(500) COLLATE utf8_bin DEFAULT '' COMMENT '备注',
  PRIMARY KEY (`menu_id`) USING BTREE
) ENGINE=InnoDB DEFAULT CHARSET=utf8 COLLATE=utf8_bin ROW_FORMAT=DYNAMIC COMMENT='菜单权限表';

-- ----------------------------
-- sys_notice
-- ----------------------------
CREATE TABLE IF NOT EXISTS `sys_notice` (
  `notice_id` int(4) NOT NULL AUTO_INCREMENT COMMENT '公告ID',
  `notice_title` varchar(50) COLLATE utf8_bin NOT NULL COMMENT '公告标题',
  `notice_type` char(1) COLLATE utf8_bin NOT NULL COMMENT '公告类型（1通知 2公告）',
  `notice_content` longblob COMMENT '公告内容',
  `status` char(1) COLLATE utf8_bin DEFAULT '0' COMMENT '公告状态（0正常 1关闭）',
  `create_by` varchar(64) COLLATE utf8_bin DEFAULT '' COMMENT '创建者',
  `create_time` datetime DEFAULT NULL COMMENT '创建时间',
  `update_by` varchar(64) COLLATE utf8_bin DEFAULT '' COMMENT '更新者',
  `update_time` datetime DEFAULT NULL COMMENT '更新时间',
  `remark` varchar(255) COLLATE utf8_bin DEFAULT NULL COMMENT '备注',
  PRIMARY KEY (`notice_id`) USING BTREE
) ENGINE=InnoDB DEFAULT CHARSET=utf8 COLLATE=utf8_bin ROW_FORMAT=DYNAMIC COMMENT='通知公告表';

-- ----------------------------
-- sys_oper_log
-- ----------------------------
CREATE TABLE IF NOT EXISTS `sys_oper_log` (
  `oper_id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '日志主键',
  `title` varchar(50) COLLATE utf8_bin DEFAULT '' COMMENT '模块标题',
  `business_type` int(2) DEFAULT '0' COMMENT '业务类型（0其它 1新增 2修改 3删除）',
  `method` varchar(200) COLLATE utf8_bin DEFAULT '' COMMENT '方法名称',
  `request_method` varchar(10) COLLATE utf8_bin DEFAULT '' COMMENT '请求方式',
  `operator_type` int(1) DEFAULT '0' COMMENT '操作类别（0其它 1后台用户 2手机端用户）',
  `oper_name` varchar(50) COLLATE utf8_bin DEFAULT '' COMMENT '操作人员',
  `dept_name` varchar(50) COLLATE utf8_bin DEFAULT '' COMMENT '部门名称',
  `oper_url` varchar(255) COLLATE utf8_bin DEFAULT '' COMMENT '请求URL',
  `oper_ip` varchar(128) COLLATE utf8_bin DEFAULT '' COMMENT '主机地址',
  `oper_location` varchar(255) COLLATE utf8_bin DEFAULT '' COMMENT '操作地点',
  `oper_param` varchar(2000) COLLATE utf8_bin DEFAULT '' COMMENT '请求参数',
  `json_result` varchar(2000) COLLATE utf8_bin DEFAULT '' COMMENT '返回参数',
  `status` int(1) DEFAULT '0' COMMENT '操作状态（0正常 1异常）',
  `error_msg` varchar(2000) COLLATE utf8_bin DEFAULT '' COMMENT '错误消息',
  `oper_time` datetime DEFAULT NULL COMMENT '操作时间',
  `cost_time` bigint(20) DEFAULT '0' COMMENT '消耗时间',
  PRIMARY KEY (`oper_id`) USING BTREE,
  KEY `idx_sys_oper_log_bt` (`business_type`) USING BTREE,
  KEY `idx_sys_oper_log_s` (`status`) USING BTREE,
  KEY `idx_sys_oper_log_ot` (`oper_time`) USING BTREE
) ENGINE=InnoDB DEFAULT CHARSET=utf8 COLLATE=utf8_bin ROW_FORMAT=DYNAMIC COMMENT='操作日志记录';

-- ----------------------------
-- sys_post
-- ----------------------------
CREATE TABLE IF NOT EXISTS `sys_post` (
  `post_id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '岗位ID',
  `post_code` varchar(64) COLLATE utf8_bin NOT NULL COMMENT '岗位编码',
  `post_name` varchar(50) COLLATE utf8_bin NOT NULL COMMENT '岗位名称',
  `post_sort` int(4) NOT NULL COMMENT '显示顺序',
  `status` char(1) COLLATE utf8_bin NOT NULL COMMENT '状态（0正常 1停用）',
  `create_by` varchar(64) COLLATE utf8_bin DEFAULT '' COMMENT '创建者',
  `create_time` datetime DEFAULT NULL COMMENT '创建时间',
  `update_by` varchar(64) COLLATE utf8_bin DEFAULT '' COMMENT '更新者',
  `update_time` datetime DEFAULT NULL COMMENT '更新时间',
  `remark` varchar(500) COLLATE utf8_bin DEFAULT NULL COMMENT '备注',
  PRIMARY KEY (`post_id`) USING BTREE
) ENGINE=InnoDB DEFAULT CHARSET=utf8 COLLATE=utf8_bin ROW_FORMAT=DYNAMIC COMMENT='岗位信息表';

-- ----------------------------
-- sys_role
-- ----------------------------
CREATE TABLE IF NOT EXISTS `sys_role` (
  `role_id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '角色ID',
  `role_name` varchar(30) COLLATE utf8_bin NOT NULL COMMENT '角色名称',
  `role_key` varchar(100) COLLATE utf8_bin NOT NULL COMMENT '角色权限字符串',
  `role_sort` int(4) NOT NULL COMMENT '显示顺序',
  `data_scope` char(1) COLLATE utf8_bin DEFAULT '1' COMMENT '数据范围（1：全部数据权限 2：自定数据权限 3：本部门数据权限 4：本部门及以下数据权限）',
  `menu_check_strictly` tinyint(1) DEFAULT '1' COMMENT '菜单树选择项是否关联显示',
  `dept_check_strictly` tinyint(1) DEFAULT '1' COMMENT '部门树选择项是否关联显示',
  `status` char(1) COLLATE utf8_bin NOT NULL COMMENT '角色状态（0正常 1停用）',
  `del_flag` char(1) COLLATE utf8_bin DEFAULT '0' COMMENT '删除标志（0代表存在 2代表删除）',
  `create_by` varchar(64) COLLATE utf8_bin DEFAULT '' COMMENT '创建者',
  `create_time` datetime DEFAULT NULL COMMENT '创建时间',
  `update_by` varchar(64) COLLATE utf8_bin DEFAULT '' COMMENT '更新者',
  `update_time` datetime DEFAULT NULL COMMENT '更新时间',
  `remark` varchar(500) COLLATE utf8_bin DEFAULT NULL COMMENT '备注',
  PRIMARY KEY (`role_id`) USING BTREE
) ENGINE=InnoDB DEFAULT CHARSET=utf8 COLLATE=utf8_bin ROW_FORMAT=DYNAMIC COMMENT='角色信息表';

-- ----------------------------
-- sys_role_dept
-- ----------------------------
CREATE TABLE IF NOT EXISTS `sys_role_dept` (
  `role_id` bigint(20) NOT NULL COMMENT '角色ID',
  `dept_id` bigint(20) NOT NULL COMMENT '部门ID',
  PRIMARY KEY (`role_id`,`dept_id`) USING BTREE
) ENGINE=InnoDB DEFAULT CHARSET=utf8 COLLATE=utf8_bin ROW_FORMAT=DYNAMIC COMMENT='角色和部门关联表';

-- ----------------------------
-- sys_role_menu
-- ----------------------------
CREATE TABLE IF NOT EXISTS `sys_role_menu` (
  `role_id` bigint(20) NOT NULL COMMENT '角色ID',
  `menu_id` bigint(20) NOT NULL COMMENT '菜单ID',
  PRIMARY KEY (`role_id`,`menu_id`) USING BTREE
) ENGINE=InnoDB DEFAULT CHARSET=utf8 COLLATE=utf8_bin ROW_FORMAT=DYNAMIC COMMENT='角色和菜单关联表';

-- ----------------------------
-- sys_user
-- ----------------------------
CREATE TABLE IF NOT EXISTS `sys_user` (
  `user_id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '用户ID',
  `dept_id` bigint(20) DEFAULT NULL COMMENT '部门ID',
  `user_name` varchar(30) COLLATE utf8_bin NOT NULL COMMENT '用户账号',
  `nick_name` varchar(30) COLLATE utf8_bin NOT NULL COMMENT '用户昵称',
  `user_type` varchar(2) COLLATE utf8_bin DEFAULT '00' COMMENT '用户类型（00系统用户）',
  `email` varchar(50) COLLATE utf8_bin DEFAULT '' COMMENT '用户邮箱',
  `phonenumber` varchar(11) COLLATE utf8_bin DEFAULT '' COMMENT '手机号码',
  `sex` char(1) COLLATE utf8_bin DEFAULT '0' COMMENT '用户性别（0男 1女 2未知）',
  `avatar` varchar(100) COLLATE utf8_bin DEFAULT '' COMMENT '头像地址',
  `password` varchar(100) COLLATE utf8_bin DEFAULT '' COMMENT '密码',
  `status` char(1) COLLATE utf8_bin DEFAULT '0' COMMENT '账号状态（0正常 1停用）',
  `del_flag` char(1) COLLATE utf8_bin DEFAULT '0' COMMENT '删除标志（0代表存在 2代表删除）',
  `login_ip` varchar(128) COLLATE utf8_bin DEFAULT '' COMMENT '最后登录IP',
  `login_date` datetime DEFAULT NULL COMMENT '最后登录时间',
  `pwd_update_date` datetime DEFAULT NULL COMMENT '密码最后更新时间',
  `create_by` varchar(64) COLLATE utf8_bin DEFAULT '' COMMENT '创建者',
  `create_time` datetime DEFAULT NULL COMMENT '创建时间',
  `update_by` varchar(64) COLLATE utf8_bin DEFAULT '' COMMENT '更新者',
  `update_time` datetime DEFAULT NULL COMMENT '更新时间',
  `remark` varchar(500) COLLATE utf8_bin DEFAULT NULL COMMENT '备注',
  PRIMARY KEY (`user_id`) USING BTREE
) ENGINE=InnoDB DEFAULT CHARSET=utf8 COLLATE=utf8_bin ROW_FORMAT=DYNAMIC COMMENT='用户信息表';

-- ----------------------------
-- sys_user_post
-- ----------------------------
CREATE TABLE IF NOT EXISTS `sys_user_post` (
  `user_id` bigint(20) NOT NULL COMMENT '用户ID',
  `post_id` bigint(20) NOT NULL COMMENT '岗位ID',
  PRIMARY KEY (`user_id`,`post_id`) USING BTREE
) ENGINE=InnoDB DEFAULT CHARSET=utf8 COLLATE=utf8_bin ROW_FORMAT=DYNAMIC COMMENT='用户与岗位关联表';

-- ----------------------------
-- sys_user_role
-- ----------------------------
CREATE TABLE IF NOT EXISTS `sys_user_role` (
  `user_id` bigint(20) NOT NULL COMMENT '用户ID',
  `role_id` bigint(20) NOT NULL COMMENT '角色ID',
  PRIMARY KEY (`user_id`,`role_id`) USING BTREE
) ENGINE=InnoDB DEFAULT CHARSET=utf8 COLLATE=utf8_bin ROW_FORMAT=DYNAMIC COMMENT='用户和角色关联表';

SET FOREIGN_KEY_CHECKS=1;
