-- 外部渠道：字典 + 菜单（执行前请先执行 ai_external_channel.sql）

INSERT INTO sys_dict_type (dict_name, dict_type, status, create_by, create_time, remark)
SELECT '外部渠道类型', 'ai_channel_type', '0', 'admin', NOW(), '外部渠道类型'
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_dict_type WHERE dict_type = 'ai_channel_type');

INSERT INTO sys_dict_data (dict_sort, dict_label, dict_value, dict_type, css_class, list_class, is_default, status, create_by, create_time, remark)
SELECT 1, '飞书', 'feishu', 'ai_channel_type', '', 'primary', 'Y', '0', 'admin', NOW(), ''
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_dict_data WHERE dict_type = 'ai_channel_type' AND dict_value = 'feishu');

INSERT INTO sys_menu (menu_name, parent_id, order_num, path, component, query, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, remark)
SELECT '外部渠道', parent_id, 6, 'channel', 'tool/channel/index', '', 1, 0, 'C', '0', '0', 'tool:channel:list', 'link', 'admin', NOW(), '飞书等外部渠道'
FROM (SELECT parent_id FROM sys_menu WHERE perms = 'tool:gen:list' LIMIT 1) t
WHERE NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'tool:channel:list');

INSERT INTO sys_menu (menu_name, parent_id, order_num, path, component, query, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, remark)
SELECT '渠道查询', menu_id, 1, '#', '', '', 1, 0, 'F', '0', '0', 'tool:channel:query', '#', 'admin', NOW(), ''
FROM (SELECT menu_id FROM sys_menu WHERE perms = 'tool:channel:list' LIMIT 1) t
WHERE NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'tool:channel:query');

INSERT INTO sys_menu (menu_name, parent_id, order_num, path, component, query, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, remark)
SELECT '渠道新增', menu_id, 2, '#', '', '', 1, 0, 'F', '0', '0', 'tool:channel:add', '#', 'admin', NOW(), ''
FROM (SELECT menu_id FROM sys_menu WHERE perms = 'tool:channel:list' LIMIT 1) t
WHERE NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'tool:channel:add');

INSERT INTO sys_menu (menu_name, parent_id, order_num, path, component, query, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, remark)
SELECT '渠道修改', menu_id, 3, '#', '', '', 1, 0, 'F', '0', '0', 'tool:channel:edit', '#', 'admin', NOW(), ''
FROM (SELECT menu_id FROM sys_menu WHERE perms = 'tool:channel:list' LIMIT 1) t
WHERE NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'tool:channel:edit');

INSERT INTO sys_menu (menu_name, parent_id, order_num, path, component, query, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, remark)
SELECT '渠道删除', menu_id, 4, '#', '', '', 1, 0, 'F', '0', '0', 'tool:channel:remove', '#', 'admin', NOW(), ''
FROM (SELECT menu_id FROM sys_menu WHERE perms = 'tool:channel:list' LIMIT 1) t
WHERE NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'tool:channel:remove');
