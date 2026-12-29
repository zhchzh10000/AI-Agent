-- 知识库文档需审核角色配置（与 document_audit_skip_role_config.sql 成对使用）
-- 配置入口：系统管理 -> 参数设置
-- 需审核角色的 role_key，逗号分隔。请将「需审核角色」在角色管理中的「权限字符」填到此参数。
-- 示例：若需审核角色 role_key 为 kb_audit_required，则 config_value 填 kb_audit_required

INSERT INTO sys_config (config_name, config_key, config_value, config_type, create_time, remark)
SELECT '知识库文档需审核角色', 'know.document.audit.require_role_keys', '', 'Y', NOW(),
       '需审核角色 role_key，逗号分隔；与免审角色二选一或组合使用，免审优先'
FROM DUAL WHERE NOT EXISTS (SELECT 1 FROM sys_config WHERE config_key = 'know.document.audit.require_role_keys');
