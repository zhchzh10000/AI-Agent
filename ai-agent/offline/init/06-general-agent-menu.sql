SET NAMES utf8mb4;

-- ============================================================================
-- 通用智能体入口：菜单与权限初始化（MySQL）
--
-- 初始化阶段仅管理员获得三个菜单；试点角色由上线单显式补充 know:general:chat。
-- 全量阶段再执行本文件末尾的全角色授权 SQL（默认注释）。
-- 幂等：菜单与角色授权均使用 NOT EXISTS。
-- ============================================================================

-- 1) 通用问答（Web 入口，所有登录用户；初始化仅管理员/试点角色可见）
INSERT INTO `sys_menu`
    (`menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`,
     `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `remark`)
SELECT
    '通用问答', 0, 9, 'generalAgent', 'agentChat/index',
    '{"uniqueKey":"general_kb"}', 'generalAgent',
    1, 0, 'C', '0', '0', 'know:general:chat', 'message', 'admin', NOW(), '通用智能体入口'
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `perms` = 'know:general:chat');

-- 2) 通用智能体设置（管理员）
INSERT INTO `sys_menu`
    (`menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`,
     `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `remark`)
SELECT
    '通用智能体设置', 0, 10, 'generalAgentConfig', 'tool/generalAgent/index', '', 'generalAgentConfig',
    1, 0, 'C', '0', '0', 'know:general:config', 'edit', 'admin', NOW(), '通用智能体配置'
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `perms` = 'know:general:config');

-- 3) 通用智能体审计（管理员）
INSERT INTO `sys_menu`
    (`menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`,
     `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `remark`)
SELECT
    '通用智能体审计', 0, 11, 'generalAgentAudit', 'tool/generalAgent/audit', '', 'generalAgentAudit',
    1, 0, 'C', '0', '0', 'know:general:audit', 'log', 'admin', NOW(), '通用智能体调用审计'
WHERE NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `perms` = 'know:general:audit');

-- 4) 通用工作模式（按钮权限，挂在通用问答下）
INSERT INTO `sys_menu`
    (`menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`,
     `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `remark`)
SELECT
    '通用工作模式', m.`menu_id`, 10, '#', '', NULL, '',
    1, 0, 'F', '0', '0', 'know:general:work', 'suitcase', 'admin', NOW(), '通用工作模式 API 权限'
FROM `sys_menu` m
WHERE m.`perms` = 'know:general:chat'
  AND NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE perms = 'know:general:work');

-- 5) 初始化仅管理员拥有三个菜单与工作模式权限
INSERT INTO `sys_role_menu` (`role_id`, `menu_id`)
SELECT r.`role_id`, m.`menu_id`
FROM `sys_role` r
JOIN `sys_menu` m ON m.`perms` IN ('know:general:chat', 'know:general:config', 'know:general:audit', 'know:general:work')
WHERE r.`role_key` = 'admin'
  AND NOT EXISTS (
    SELECT 1 FROM `sys_role_menu` rm
    WHERE rm.`role_id` = r.`role_id` AND rm.`menu_id` = m.`menu_id`
  );

-- 6) 全量阶段：所有未删除角色授予通用问答（默认注释，按上线单执行）
-- INSERT INTO `sys_role_menu` (`role_id`, `menu_id`)
-- SELECT r.`role_id`, m.`menu_id`
-- FROM `sys_role` r
-- JOIN `sys_menu` m ON m.`perms` = 'know:general:chat'
-- WHERE r.`del_flag` = '0'
--   AND NOT EXISTS (
--     SELECT 1 FROM `sys_role_menu` rm
--     WHERE rm.`role_id` = r.`role_id` AND rm.`menu_id` = m.`menu_id`
--   );

-- 回滚：
-- DELETE rm FROM sys_role_menu rm JOIN sys_menu m ON m.menu_id = rm.menu_id
--   WHERE m.perms IN ('know:general:chat', 'know:general:config', 'know:general:audit', 'know:general:work');
-- DELETE FROM sys_menu WHERE perms IN ('know:general:chat', 'know:general:config', 'know:general:audit', 'know:general:work');
