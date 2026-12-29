-- 外部渠道配置表
CREATE TABLE IF NOT EXISTS `ai_external_channel` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '主键',
  `channel_name` varchar(100) NOT NULL COMMENT '渠道名称',
  `channel_type` varchar(32) NOT NULL COMMENT '渠道类型：feishu等',
  `access_mode` varchar(16) NOT NULL DEFAULT 'im_bot' COMMENT '接入方式：im_bot聊天框 h5_app应用跳转',
  `agent_id` bigint(20) NOT NULL COMMENT '绑定智能体ID，关联 ai_agent.id',
  `web_search_enabled` char(1) NOT NULL DEFAULT '0' COMMENT '是否开启联网检索：0否 1是',
  `status` char(1) NOT NULL DEFAULT '0' COMMENT '0停用 1启用',
  `config` text COMMENT '渠道扩展配置JSON（飞书含 appId、appSecret）',
  `ws_holder` varchar(128) DEFAULT NULL COMMENT '当前持有飞书WS的实例标识（Pod名等）',
  `ws_lease_until` datetime DEFAULT NULL COMMENT '飞书WS租约过期时间',
  `remark` varchar(500) DEFAULT NULL COMMENT '备注',
  `create_time` datetime DEFAULT CURRENT_TIMESTAMP,
  `update_time` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `create_by` varchar(64) DEFAULT '',
  `update_by` varchar(64) DEFAULT '',
  `del_flag` char(1) DEFAULT '0' COMMENT '0存在 2删除',
  PRIMARY KEY (`id`),
  KEY `idx_channel_type` (`channel_type`),
  KEY `idx_agent_id` (`agent_id`),
  KEY `idx_status` (`status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='外部渠道配置表';

-- 外部渠道用户与会话映射（多轮）
CREATE TABLE IF NOT EXISTS `ai_external_channel_session` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '主键',
  `channel_id` bigint(20) NOT NULL COMMENT '外部渠道配置ID',
  `feishu_open_id` varchar(128) NOT NULL COMMENT '飞书用户 open_id',
  `chat_id` varchar(128) NOT NULL DEFAULT '' COMMENT '飞书 chat_id，单聊群聊区分上下文',
  `session_id` bigint(20) NOT NULL COMMENT 'ai_chat_session.id',
  `update_time` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_channel_user_chat` (`channel_id`,`feishu_open_id`,`chat_id`),
  KEY `idx_session_id` (`session_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='外部渠道会话映射';
