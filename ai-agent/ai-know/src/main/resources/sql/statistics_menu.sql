-- 统计首页菜单
-- 执行后需在系统管理-角色管理-数据权限中为相应角色分配 know:statistics:list 权限

-- 1. 统计首页菜单（一级，与知识库管理同级，需根据实际 parent_id 调整）
INSERT INTO sys_menu (menu_name, parent_id, order_num, path, component, query, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, remark)
SELECT '统计首页', 0, 1, 'statistics', 'statistics/index', '', 1, 0, 'C', '0', '0', 'know:statistics:list', 'chart', 'admin', NOW(), '数据统计'
WHERE NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'know:statistics:list');
