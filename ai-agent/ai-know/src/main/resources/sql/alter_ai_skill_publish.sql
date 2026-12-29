-- 技能对外发布字段（对齐 ai_agent 的 unique_key + status + url）
SET NAMES utf8mb4;

ALTER TABLE `ai_skill`
  ADD COLUMN `publish_key` varchar(64) DEFAULT NULL COMMENT '对外发布标识，首次发布生成，重新发布保持不变',
  ADD COLUMN `publish_status` varchar(16) NOT NULL DEFAULT 'close' COMMENT 'close=未发布或已下线 open=已对外发布',
  ADD COLUMN `publish_url` varchar(512) DEFAULT NULL COMMENT '页面访问路径快照',
  ADD UNIQUE KEY `uk_ai_skill_publish_key` (`publish_key`);
