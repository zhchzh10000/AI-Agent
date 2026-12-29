-- ============================================================
-- 智能伙伴菜单与按钮权限（sys_menu）
-- 智能伙伴 REST 接口复用 know:skill:* 权限标识，需在菜单中登记后角色才可勾选。
--
-- PartnerController（/know/partner）接口与权限对应关系：
--   GET  /my-instances              → know:skill:list 或 know:skill:use
--   GET  /instances/{id}            → know:skill:list 或 know:skill:use
--   GET  /workspace                 → know:skill:list 或 know:skill:use
--   GET  /instances/{id}/workspace  → know:skill:list 或 know:skill:use
--   GET  /catalog/public            → know:skill:list 或 know:skill:use
--   GET  /skill-models              → know:skill:list 或 know:skill:use
--   GET  /preferences               → know:skill:list 或 know:skill:use
--   POST /catalog/{id}/install      → know:skill:use
--   DELETE /instances/{id}          → know:skill:use
--   PUT  /preferences               → know:skill:use
--
-- 技能聊天（/know/skill/chat/*）→ 技能使用页 / 创建向导，与首页聊天分离
--
-- 智能伙伴首页聊天（/know/partner/chat/*）需先执行 ai_partner_chat_tables.sql
--   GET  /chat/sessions, /chat/session/current, /chat/messages/{id}
--   POST /chat/message, /chat/send
--   权限：know:skill:list / know:skill:use（send 需 use）
-- 工作区编辑（/know/skill/workspace/*）创建向导     → know:skill:add / edit
-- 技能 CRUD（/know/skill/*）                       → know:skill:query/add/edit/remove
--
-- 执行前：SELECT menu_id, menu_name, path, perms FROM sys_menu WHERE perms LIKE 'know:skill:%' OR path IN ('skillCenter','partner');
-- 执行后：重新登录或刷新权限缓存；在「角色管理」中为角色勾选智能伙伴菜单及按钮。
-- ============================================================

SET NAMES utf8mb4;

-- 1) 将已有「技能中心」入口改为「智能伙伴」（推荐，角色权限无需重配）
UPDATE sys_menu
SET menu_name   = '智能伙伴',
    path        = 'partner',
    component   = 'partner/index',
    remark      = '智能伙伴主入口（聊天 / 设置 / 个人工作区）',
    update_time = NOW()
WHERE menu_type = 'C'
  AND perms = 'know:skill:list'
  AND path = 'skillCenter';

-- 若已是 partner 路径，仅同步名称与组件
UPDATE sys_menu
SET menu_name   = '智能伙伴',
    component   = 'partner/index',
    remark      = '智能伙伴主入口（聊天 / 设置 / 个人工作区）',
    update_time = NOW()
WHERE menu_type = 'C'
  AND perms = 'know:skill:list'
  AND path = 'partner';

-- 2) 尚无列表菜单时新建（将 @p 换为父级目录 menu_id，如知识/智能体目录）
-- SET @p = 0;
-- INSERT INTO sys_menu (menu_name, parent_id, order_num, `path`, component, query, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, remark)
-- SELECT '智能伙伴', @p, 6, 'partner', 'partner/index', '', 1, 0, 'C', '0', '0', 'know:skill:list', 'skill', 'admin', NOW(), '智能伙伴'
-- FROM DUAL
-- WHERE @p > 0
--   AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'know:skill:list' AND menu_type = 'C');

-- 3) 智能伙伴页面菜单 ID（按钮权限挂在此节点下）
SET @mid = (
    SELECT menu_id FROM sys_menu
    WHERE menu_type = 'C' AND perms = 'know:skill:list'
    ORDER BY menu_id
    LIMIT 1
);

-- 4) 按钮权限（F）：智能伙伴及技能中心共用，幂等插入
INSERT INTO sys_menu (menu_name, parent_id, order_num, `path`, component, query, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, remark)
SELECT '技能查询', @mid, 1, '#', '', '', 1, 0, 'F', '0', '0', 'know:skill:query', '#', 'admin', NOW(),
       '技能/实例详情、公开目录查询等'
FROM DUAL
WHERE @mid IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'know:skill:query');

INSERT INTO sys_menu (menu_name, parent_id, order_num, `path`, component, query, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, remark)
SELECT '技能新增', @mid, 2, '#', '', '', 1, 0, 'F', '0', '0', 'know:skill:add', '#', 'admin', NOW(),
       '创建技能、工作区初始化/导入、创建向导内对话'
FROM DUAL
WHERE @mid IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'know:skill:add');

INSERT INTO sys_menu (menu_name, parent_id, order_num, `path`, component, query, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, remark)
SELECT '技能修改', @mid, 3, '#', '', '', 1, 0, 'F', '0', '0', 'know:skill:edit', '#', 'admin', NOW(),
       '编辑技能元数据、发布、工作区文件合并等'
FROM DUAL
WHERE @mid IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'know:skill:edit');

INSERT INTO sys_menu (menu_name, parent_id, order_num, `path`, component, query, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, remark)
SELECT '技能删除', @mid, 4, '#', '', '', 1, 0, 'F', '0', '0', 'know:skill:remove', '#', 'admin', NOW(),
       '删除技能目录项'
FROM DUAL
WHERE @mid IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'know:skill:remove');

INSERT INTO sys_menu (menu_name, parent_id, order_num, `path`, component, query, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, remark)
SELECT '技能使用', @mid, 5, '#', '', '', 1, 0, 'F', '0', '0', 'know:skill:use', '#', 'admin', NOW(),
       '智能伙伴聊天、安装/卸载实例、偏好设置、工作区只读等'
FROM DUAL
WHERE @mid IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'know:skill:use');

-- 5) 校验
SELECT menu_id, menu_name, parent_id, menu_type, perms, path, component
FROM sys_menu
WHERE perms LIKE 'know:skill:%'
   OR (menu_type = 'C' AND path = 'partner')
ORDER BY parent_id, order_num;
