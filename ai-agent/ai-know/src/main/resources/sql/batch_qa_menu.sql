-- 批量评测问答：侧边栏菜单与权限（若依）
-- 执行后请在「角色管理」中为需要使用该功能的角色勾选 know:batchQa:list
-- 与「统计首页」同级：parent_id=0；若需挂到其它目录请自行改 parent_id

INSERT INTO sys_menu (menu_name, parent_id, order_num, path, component, query, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, remark)
SELECT '批量评测', 0, 3, 'batchQa', 'batchQa/index', '', 1, 0, 'C', '0', '0', 'know:batchQa:list', 'chart', 'admin', NOW(), '批量测试问答'
WHERE NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'know:batchQa:list');
