-- 工作台 API 权限初始化（MySQL）
-- 适用：ai-agent 工作台接口 @PreAuthorize("@ss.hasPermi('know:workbench:use')")
-- 说明：权限挂在「智能体管理」菜单下，作为按钮权限，不新增侧边栏入口。
-- 幂等：重复执行不会产生重复菜单/角色授权。

SET @agent_menu_id = (
    SELECT menu_id
    FROM sys_menu
    WHERE perms = 'know:agent:list'
      AND menu_type = 'C'
    LIMIT 1
);

-- 1. 新增按钮权限
INSERT INTO sys_menu (
    menu_name, parent_id, order_num, path, component, query, route_name,
    is_frame, is_cache, menu_type, visible, status, perms, icon,
    create_by, create_time, remark
)
SELECT
    '工作台使用', @agent_menu_id, 10, '#', '', NULL, '',
    1, 0, 'F', '0', '0', 'know:workbench:use', '#',
    'admin', NOW(), '工作模式 API 权限'
FROM DUAL
WHERE @agent_menu_id IS NOT NULL
  AND NOT EXISTS (
      SELECT 1 FROM sys_menu WHERE perms = 'know:workbench:use'
  );

-- 2. 授权给已拥有「智能体管理」菜单的有效角色
INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.role_id, m.menu_id
FROM sys_role r
JOIN sys_role_menu rm
  ON rm.role_id = r.role_id
 AND rm.menu_id = @agent_menu_id
JOIN sys_menu m
  ON m.perms = 'know:workbench:use'
WHERE r.del_flag = '0'
  AND r.status = '0'
  AND NOT EXISTS (
      SELECT 1
      FROM sys_role_menu x
      WHERE x.role_id = r.role_id
        AND x.menu_id = m.menu_id
  );

-- 回滚（按需手动执行）：
-- DELETE rm FROM sys_role_menu rm
-- JOIN sys_menu m ON m.menu_id = rm.menu_id
-- WHERE m.perms = 'know:workbench:use';
-- DELETE FROM sys_menu WHERE perms = 'know:workbench:use';
