-- ============================================================
-- 模型管理菜单及权限（第四阶段）
-- 执行前需确保 ai_model 表及字典已创建
-- ============================================================

-- 1. 模型管理菜单（挂在系统工具下，与代码生成同级）
INSERT INTO sys_menu (menu_name, parent_id, order_num, path, component, query, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, remark)
SELECT '模型管理', parent_id, 5, 'model', 'tool/model/index', '', 1, 0, 'C', '0', '0', 'tool:model:list', 'server', 'admin', NOW(), 'AI模型管理'
FROM (SELECT parent_id FROM sys_menu WHERE perms = 'tool:gen:list' LIMIT 1) t
WHERE NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'tool:model:list');

-- 2. 按钮权限：查询、新增、修改、删除（需获取上一步插入的 menu_id）
INSERT INTO sys_menu (menu_name, parent_id, order_num, path, component, query, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, remark)
SELECT '模型查询', menu_id, 1, '#', '', '', 1, 0, 'F', '0', '0', 'tool:model:query', '#', 'admin', NOW(), ''
FROM (SELECT menu_id FROM sys_menu WHERE perms = 'tool:model:list' LIMIT 1) t
WHERE NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'tool:model:query');

INSERT INTO sys_menu (menu_name, parent_id, order_num, path, component, query, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, remark)
SELECT '模型新增', menu_id, 2, '#', '', '', 1, 0, 'F', '0', '0', 'tool:model:add', '#', 'admin', NOW(), ''
FROM (SELECT menu_id FROM sys_menu WHERE perms = 'tool:model:list' LIMIT 1) t
WHERE NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'tool:model:add');

INSERT INTO sys_menu (menu_name, parent_id, order_num, path, component, query, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, remark)
SELECT '模型修改', menu_id, 3, '#', '', '', 1, 0, 'F', '0', '0', 'tool:model:edit', '#', 'admin', NOW(), ''
FROM (SELECT menu_id FROM sys_menu WHERE perms = 'tool:model:list' LIMIT 1) t
WHERE NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'tool:model:edit');

INSERT INTO sys_menu (menu_name, parent_id, order_num, path, component, query, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, remark)
SELECT '模型删除', menu_id, 4, '#', '', '', 1, 0, 'F', '0', '0', 'tool:model:remove', '#', 'admin', NOW(), ''
FROM (SELECT menu_id FROM sys_menu WHERE perms = 'tool:model:list' LIMIT 1) t
WHERE NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'tool:model:remove');
