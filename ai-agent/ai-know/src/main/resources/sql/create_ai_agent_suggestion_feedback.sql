-- 智能体建议反馈（聊天页「＋」菜单入口）
CREATE TABLE IF NOT EXISTS `ai_agent_suggestion_feedback` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键',
  `agent_id` BIGINT NOT NULL COMMENT '智能体ID',
  `user_key` VARCHAR(64) NOT NULL COMMENT '用户标识（与会话 user_key 一致，通常为登录名）',
  `user_name` VARCHAR(100) DEFAULT NULL COMMENT '用户展示名',
  `preset_type` VARCHAR(32) NOT NULL COMMENT 'experience=靠经验解决 / none=暂无 / other=其他',
  `content` VARCHAR(1000) DEFAULT NULL COMMENT '补充说明；preset_type=other 时必填',
  `create_time` DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  PRIMARY KEY (`id`),
  KEY `idx_agent_user_time` (`agent_id`, `user_key`, `create_time`),
  KEY `idx_agent_time` (`agent_id`, `create_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='智能体建议反馈';
