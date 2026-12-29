-- 知识库文档免审核角色配置（与 document_audit_require_role_config.sql 成对使用）
-- 配置入口：系统管理 -> 参数设置
-- 免审核角色的 role_key，逗号分隔。请将「免审核角色」在角色管理中的「权限字符」填到此参数。

INSERT INTO sys_config (config_name, config_key, config_value, config_type, create_time, remark)
SELECT '知识库文档免审核角色', 'know.document.audit.skip_role_keys', '', 'Y', NOW(),
       '免审核角色 role_key，逗号分隔；命中则直接生效，优先于需审核角色'
FROM DUAL WHERE NOT EXISTS (SELECT 1 FROM sys_config WHERE config_key = 'know.document.audit.skip_role_keys');
