-- 快搜联网检索 - 若依 sys_config 参数配置
-- 配置入口：系统管理 -> 参数设置（无需改 application.yml）
-- 使用方式：ISysConfigService.selectConfigByKey("ai.web.search.xxx")
-- 执行前请确保 config_key 在 sys_config 中唯一，若已存在可手动修改

INSERT INTO sys_config (config_name, config_key, config_value, config_type, create_time, remark)
SELECT '联网检索总开关', 'ai.web.search.enabled', 'false', 'N', NOW(), '启用快搜联网检索，true/false'
FROM DUAL WHERE NOT EXISTS (SELECT 1 FROM sys_config WHERE config_key = 'ai.web.search.enabled');

INSERT INTO sys_config (config_name, config_key, config_value, config_type, create_time, remark)
SELECT '快搜API地址', 'ai.web.search.api.url', 'https://platform.kuaisou.com/api/web-search', 'N', NOW(), '快搜开放平台 Web Search 接口地址'
FROM DUAL WHERE NOT EXISTS (SELECT 1 FROM sys_config WHERE config_key = 'ai.web.search.api.url');

INSERT INTO sys_config (config_name, config_key, config_value, config_type, create_time, remark)
SELECT '快搜API Key', 'ai.web.search.api.key', '', 'N', NOW(), '快搜开放平台 API Key，在 platform.kuaisou.com 注册获取'
FROM DUAL WHERE NOT EXISTS (SELECT 1 FROM sys_config WHERE config_key = 'ai.web.search.api.key');

INSERT INTO sys_config (config_name, config_key, config_value, config_type, create_time, remark)
SELECT '联网检索返回条数', 'ai.web.search.count', '5', 'N', NOW(), '单次搜索返回结果数，建议 5-10'
FROM DUAL WHERE NOT EXISTS (SELECT 1 FROM sys_config WHERE config_key = 'ai.web.search.count');
