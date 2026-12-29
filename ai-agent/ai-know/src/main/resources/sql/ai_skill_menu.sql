-- 技能中心权限与菜单（在「智能体/知识管理」等父节点下增加；执行前请确认 @parent 或手工改 parent_id）
-- 若不确定父菜单 ID，可先在 sys_menu 中查询，例如： SELECT menu_id, menu_name, path FROM sys_menu WHERE menu_type = 'M' ORDER BY parent_id, order_num;

-- 将下方 0 换为实际父级菜单 ID 后再执行
SET @p = 0;

INSERT INTO sys_menu (menu_name, parent_id, order_num, `path`, component, query, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, remark)
SELECT '技能中心', @p, 6, 'skillCenter', 'skillCenter/index', '', 1, 0, 'C', '0', '0', 'know:skill:list', 'skill', 'admin', NOW(), '技能中心'
WHERE @p > 0;

-- 子按钮（父：技能中心 菜单的 menu_id，需执行完上一步后把 @mid 置为刚插入的 ID）
-- SET @mid = 0;
-- INSERT INTO sys_menu (menu_name, parent_id, order_num, perms, menu_type, visible, status, create_by, create_time) VALUES
-- ('技能查询', @mid, 1, 'know:skill:query', 'F', '0', '0', 'admin', NOW()),
-- ('技能新增', @mid, 2, 'know:skill:add', 'F', '0', '0', 'admin', NOW()),
-- ('技能修改', @mid, 3, 'know:skill:edit', 'F', '0', '0', 'admin', NOW()),
-- ('技能删除', @mid, 4, 'know:skill:remove', 'F', '0', '0', 'admin', NOW()),
-- ('技能使用', @mid, 5, 'know:skill:use', 'F', '0', '0', 'admin', NOW());

-- 在「角色管理」中为目标角色勾选上述菜单/按钮，或为管理员角色分配。
