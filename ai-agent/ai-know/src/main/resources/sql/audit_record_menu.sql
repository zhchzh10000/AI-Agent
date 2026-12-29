-- 审核记录菜单（挂载在知识库管理下）
-- 执行后需在系统管理-角色管理-菜单权限中为相应角色分配 know:document:audit:list 权限
-- parent_id 需根据实际「知识库管理」菜单 ID 调整，若知识库管理为一级菜单可在执行前手动修改

-- 方式1：若知识库管理菜单 path 为 knowledgeBaseManagement 或类似
INSERT INTO sys_menu (menu_name, parent_id, order_num, path, component, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, remark)
SELECT '审核记录', m.menu_id, 2, 'auditRecord', 'knowledgeBaseManagement/auditRecord', 0, 0, 'C', '0', '0', 'know:document:audit:list', 'documentation', 'admin', NOW(), '文档审核记录'
FROM (SELECT menu_id FROM sys_menu WHERE (path = 'knowledgeBaseManagement' OR path = 'allKnowledgePage' OR component LIKE '%knowledgeBase%') AND menu_type IN ('M', 'C') LIMIT 1) m
WHERE NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'know:document:audit:list');

-- 若上面 subquery 无法匹配，可手动执行（将 2000 替换为实际知识库管理 menu_id）：
-- INSERT INTO sys_menu (menu_name, parent_id, order_num, path, component, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, remark)
-- VALUES ('审核记录', 2000, 2, 'auditRecord', 'knowledgeBaseManagement/auditRecord', 0, 0, 'C', '0', '0', 'know:document:audit:list', 'documentation', 'admin', NOW(), '文档审核记录');
