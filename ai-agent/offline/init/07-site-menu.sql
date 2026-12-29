SET NAMES utf8mb4;

-- ============================================================================
-- 站点外观设置菜单（MySQL）
--
-- 在「系统管理」下新增「站点外观」页面，用于维护站点名称与 Logo。
-- 幂等：菜单与角色授权均使用 NOT EXISTS，可重复执行。
-- ============================================================================

-- 1) 菜单：挂在「系统管理」下
INSERT INTO `sys_menu`
    (`menu_name`, `parent_id`, `order_num`, `path`, `component`, `query`, `route_name`,
     `is_frame`, `is_cache`, `menu_type`, `visible`, `status`, `perms`, `icon`, `create_by`, `create_time`, `remark`)
SELECT
    '站点外观', m.`menu_id`, 100, 'site', 'system/site/index',
    '', 'SiteSetting',
    1, 0, 'C', '0', '0', 'system:site:edit', 'theme', 'admin', NOW(), '站点名称与Logo设置'
FROM `sys_menu` m
WHERE m.`path` = 'system'
  AND m.`parent_id` = 0
  AND m.`menu_type` = 'M'
  AND NOT EXISTS (SELECT 1 FROM `sys_menu` WHERE `perms` = 'system:site:edit')
LIMIT 1;

-- 2) 管理员授权（admin 角色本身可看全部菜单，此处保持与其它初始化脚本一致）
INSERT INTO `sys_role_menu` (`role_id`, `menu_id`)
SELECT r.`role_id`, m.`menu_id`
FROM `sys_role` r
JOIN `sys_menu` m ON m.`perms` = 'system:site:edit'
WHERE r.`role_key` = 'admin'
  AND NOT EXISTS (
    SELECT 1 FROM `sys_role_menu` rm
    WHERE rm.`role_id` = r.`role_id` AND rm.`menu_id` = m.`menu_id`
  );
