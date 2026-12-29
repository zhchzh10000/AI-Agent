SET NAMES utf8mb4;

-- 工作台技能私有/公开权限初始化（MySQL）
-- 空库初始化使用；与 ../sql-migrations/ai_workbench_skill_permissions.sql 内容保持一致。
-- 幂等：重复执行不会产生重复菜单/角色授权。

SET @agent_menu_id = (
    SELECT menu_id
    FROM sys_menu
    WHERE perms = 'know:agent:list'
      AND menu_type = 'C'
    LIMIT 1
);

INSERT INTO sys_menu (
    menu_name, parent_id, order_num, path, component, query, route_name,
    is_frame, is_cache, menu_type, visible, status, perms, icon,
    create_by, create_time, remark
)
SELECT '技能上传', @agent_menu_id, 20, '#', '', NULL, '', 1, 0, 'F', '0', '0',
       'know:workbench:skill:import', '#', 'admin', NOW(), '上传/更新本人私有技能'
FROM DUAL
WHERE @agent_menu_id IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'know:workbench:skill:import');

INSERT INTO sys_menu (
    menu_name, parent_id, order_num, path, component, query, route_name,
    is_frame, is_cache, menu_type, visible, status, perms, icon,
    create_by, create_time, remark
)
SELECT '技能删除', @agent_menu_id, 21, '#', '', NULL, '', 1, 0, 'F', '0', '0',
       'know:workbench:skill:delete', '#', 'admin', NOW(), '删除本人私有技能'
FROM DUAL
WHERE @agent_menu_id IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'know:workbench:skill:delete');

INSERT INTO sys_menu (
    menu_name, parent_id, order_num, path, component, query, route_name,
    is_frame, is_cache, menu_type, visible, status, perms, icon,
    create_by, create_time, remark
)
SELECT '申请公开', @agent_menu_id, 22, '#', '', NULL, '', 1, 0, 'F', '0', '0',
       'know:workbench:skill:publish:apply', '#', 'admin', NOW(), '申请公开/撤回申请'
FROM DUAL
WHERE @agent_menu_id IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'know:workbench:skill:publish:apply');

INSERT INTO sys_menu (
    menu_name, parent_id, order_num, path, component, query, route_name,
    is_frame, is_cache, menu_type, visible, status, perms, icon,
    create_by, create_time, remark
)
SELECT '下架技能', @agent_menu_id, 23, '#', '', NULL, '', 1, 0, 'F', '0', '0',
       'know:workbench:skill:publish:offline', '#', 'admin', NOW(), '下架本人公开技能'
FROM DUAL
WHERE @agent_menu_id IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'know:workbench:skill:publish:offline');

INSERT INTO sys_menu (
    menu_name, parent_id, order_num, path, component, query, route_name,
    is_frame, is_cache, menu_type, visible, status, perms, icon,
    create_by, create_time, remark
)
SELECT '审核公开申请', @agent_menu_id, 24, '#', '', NULL, '', 1, 0, 'F', '0', '0',
       'know:workbench:skill:publish:review', '#', 'admin', NOW(), '审核公开申请/下架任意公开技能'
FROM DUAL
WHERE @agent_menu_id IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'know:workbench:skill:publish:review');

-- 授权给已拥有「工作台使用」权限的角色；审核资格仍由 role_key 名单与数据范围二次校验。
INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.role_id, m.menu_id
FROM sys_role r
JOIN sys_role_menu rm
  ON rm.role_id = r.role_id
 AND rm.menu_id = (SELECT menu_id FROM sys_menu WHERE perms = 'know:workbench:use' LIMIT 1)
JOIN sys_menu m
  ON m.perms IN (
      'know:workbench:skill:import',
      'know:workbench:skill:delete',
      'know:workbench:skill:publish:apply',
      'know:workbench:skill:publish:offline',
      'know:workbench:skill:publish:review'
  )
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
-- WHERE m.perms LIKE 'know:workbench:skill:%';
-- DELETE FROM sys_menu WHERE perms LIKE 'know:workbench:skill:%';
