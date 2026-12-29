-- 技能中心表结构（在目标库中执行，库名以实际环境为准）
-- ----------------------------

SET NAMES utf8mb4;

CREATE TABLE IF NOT EXISTS `ai_skill` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `name` varchar(128) NOT NULL,
  `display_name` varchar(256) NOT NULL,
  `description` text,
  `icon_url` varchar(512) DEFAULT NULL,
  `tags` varchar(512) DEFAULT NULL,
  `is_public` tinyint NOT NULL DEFAULT '0' COMMENT '0私有 1公开',
  `status` varchar(32) NOT NULL DEFAULT 'pending' COMMENT 'pending|active',
  `usage_count` bigint DEFAULT '0',
  `product_count` bigint DEFAULT '0',
  `del_flag` char(1) NOT NULL DEFAULT '0' COMMENT '0正常 1删除',
  `create_by` varchar(64) DEFAULT NULL,
  `create_time` datetime DEFAULT NULL,
  `update_by` varchar(64) DEFAULT NULL,
  `update_time` datetime DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_ai_skill_name` (`name`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='技能元数据';

CREATE TABLE IF NOT EXISTS `ai_skill_file` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `skill_id` bigint NOT NULL,
  `file_path` varchar(512) NOT NULL,
  `file_content` mediumtext,
  PRIMARY KEY (`id`),
  KEY `idx_ai_skill_file_skill` (`skill_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='技能包文件';

-- 以下菜单/权限为示例：parent_id 请按 sys_menu 中「知识/智能体」等父菜单 id 实际修改后再执行；若已有 know 菜单组，可将其挂为同级。

-- 目录：技能中心（M）
-- INSERT INTO sys_menu (menu_name, parent_id, order_num, path, component, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark)
-- VALUES ('技能中心', <PARENT_ID>, 6, 'skillCenter', 'skillCenter/index', 1, 0, 'C', '0', '0', 'know:skill:list', 'skill', 'admin', sysdate(), '', null, '技能中心');
-- 取得刚插入的 menu_id 后，再插按钮权限 F：know:skill:query, know:skill:add, know:skill:edit, know:skill:remove, know:skill:use
