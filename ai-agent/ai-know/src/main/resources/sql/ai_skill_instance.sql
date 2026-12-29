-- 技能个人实例（每人独立工作区）
SET NAMES utf8mb4;

CREATE TABLE IF NOT EXISTS `ai_skill_instance` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '实例ID，对应磁盘 users/{user}/skills/{id}/',
  `user_key` VARCHAR(64) NOT NULL COMMENT '归属用户',
  `catalog_skill_id` BIGINT NOT NULL COMMENT '目录技能 ai_skill.id',
  `source_instance_id` BIGINT NULL COMMENT '安装来源实例',
  `instance_type` VARCHAR(16) NOT NULL DEFAULT 'owned' COMMENT 'owned|installed',
  `workspace_path` VARCHAR(512) NULL COMMENT '相对 profile 的工作区路径快照',
  `display_name` VARCHAR(256) NULL COMMENT '实例展示名（默认同 catalog）',
  `status` VARCHAR(16) NOT NULL DEFAULT 'active' COMMENT 'active|removed',
  `installed_at` DATETIME NULL,
  `del_flag` CHAR(1) NOT NULL DEFAULT '0',
  `create_by` VARCHAR(64) DEFAULT NULL,
  `create_time` DATETIME DEFAULT NULL,
  `update_by` VARCHAR(64) DEFAULT NULL,
  `update_time` DATETIME DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_catalog` (`user_key`, `catalog_skill_id`, `del_flag`),
  KEY `idx_instance_user` (`user_key`, `status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='技能个人实例';

-- 会话绑定实例（可空，过渡期与 skill_id 双写）
ALTER TABLE `ai_skill_chat_session`
  ADD COLUMN `instance_id` BIGINT NULL COMMENT '技能实例ID' AFTER `skill_id`,
  ADD KEY `idx_instance_user` (`instance_id`, `user_key`);
