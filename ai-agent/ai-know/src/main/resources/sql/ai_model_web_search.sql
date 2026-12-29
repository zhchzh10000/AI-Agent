-- ============================================================
-- 联网检索 - 模型管理扩展
-- 1. 字典新增 web_search 模型类型
-- 2. 字典新增 zhipu/alibaba/kuaisou 服务商
-- 3. 字典新增 ai_web_search_engine（搜索引擎，智谱等使用）
-- 4. 智普/阿里联网检索示例数据（按需配置 api_key 后启用）
-- ============================================================

-- 1. web_search 模型类型
INSERT INTO sys_dict_data (dict_sort, dict_label, dict_value, dict_type, css_class, list_class, is_default, status, create_by, create_time, remark)
SELECT 4, '联网检索', 'web_search', 'ai_model_type', '', 'info', 'N', '0', 'admin', NOW(), '联网检索模型' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_dict_data WHERE dict_type = 'ai_model_type' AND dict_value = 'web_search');

-- 2. 服务商：智普、阿里、快搜
INSERT INTO sys_dict_data (dict_sort, dict_label, dict_value, dict_type, css_class, list_class, is_default, status, create_by, create_time, remark)
SELECT 4, '智普', 'zhipu', 'ai_model_provider', '', 'primary', 'N', '0', 'admin', NOW(), '' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_dict_data WHERE dict_type = 'ai_model_provider' AND dict_value = 'zhipu');

INSERT INTO sys_dict_data (dict_sort, dict_label, dict_value, dict_type, css_class, list_class, is_default, status, create_by, create_time, remark)
SELECT 5, '阿里百炼', 'alibaba', 'ai_model_provider', '', 'success', 'N', '0', 'admin', NOW(), '' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_dict_data WHERE dict_type = 'ai_model_provider' AND dict_value = 'alibaba');

INSERT INTO sys_dict_data (dict_sort, dict_label, dict_value, dict_type, css_class, list_class, is_default, status, create_by, create_time, remark)
SELECT 6, '快搜', 'kuaisou', 'ai_model_provider', '', 'warning', 'N', '0', 'admin', NOW(), '' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_dict_data WHERE dict_type = 'ai_model_provider' AND dict_value = 'kuaisou');

-- 3. 联网检索搜索引擎（智谱：search_std/search_pro/search_pro_sogou/search_pro_quark）
INSERT INTO sys_dict_type (dict_name, dict_type, status, create_by, create_time, remark)
SELECT '联网检索搜索引擎', 'ai_web_search_engine', '0', 'admin', NOW(), '智谱等支持的搜索工具选择' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_dict_type WHERE dict_type = 'ai_web_search_engine');

INSERT INTO sys_dict_data (dict_sort, dict_label, dict_value, dict_type, css_class, list_class, is_default, status, create_by, create_time, remark)
SELECT 1, 'Search-Std 基础版', 'search_std', 'ai_web_search_engine', '', 'primary', 'Y', '0', 'admin', NOW(), '0.01元/次' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_dict_data WHERE dict_type = 'ai_web_search_engine' AND dict_value = 'search_std');
INSERT INTO sys_dict_data (dict_sort, dict_label, dict_value, dict_type, css_class, list_class, is_default, status, create_by, create_time, remark)
SELECT 2, 'Search-Pro Pro版', 'search_pro', 'ai_web_search_engine', '', 'success', 'N', '0', 'admin', NOW(), '0.03元/次' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_dict_data WHERE dict_type = 'ai_web_search_engine' AND dict_value = 'search_pro');
INSERT INTO sys_dict_data (dict_sort, dict_label, dict_value, dict_type, css_class, list_class, is_default, status, create_by, create_time, remark)
SELECT 3, 'Search-Pro 搜狗', 'search_pro_sogou', 'ai_web_search_engine', '', 'info', 'N', '0', 'admin', NOW(), '0.05元/次' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_dict_data WHERE dict_type = 'ai_web_search_engine' AND dict_value = 'search_pro_sogou');
INSERT INTO sys_dict_data (dict_sort, dict_label, dict_value, dict_type, css_class, list_class, is_default, status, create_by, create_time, remark)
SELECT 4, 'Search-Pro 夸克', 'search_pro_quark', 'ai_web_search_engine', '', 'info', 'N', '0', 'admin', NOW(), '0.05元/次' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_dict_data WHERE dict_type = 'ai_web_search_engine' AND dict_value = 'search_pro_quark');

-- 4. 智普联网检索示例（status=0 默认关闭，配置 api_key 后改为 1 启用）
-- config: search_engine 搜索引擎, count 返回条数(1-50)
INSERT INTO `ai_model` (model_name, model_url, api_key, model_desc, provider_name, model_type, status, config, create_by, update_by, del_flag)
SELECT '智普联网检索', 'https://open.bigmodel.cn/api/paas/v4', NULL, '智普 GlM 联网检索', 'zhipu', 'web_search', '0', '{"search_engine":"search_std","count":5}', 'admin', 'admin', '0'
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM ai_model WHERE provider_name = 'zhipu' AND model_type = 'web_search');

-- 5. 阿里联网检索示例（同上）
INSERT INTO `ai_model` (model_name, model_url, api_key, model_desc, provider_name, model_type, status, config, create_by, update_by, del_flag)
SELECT '阿里联网检索', 'https://dashscope.aliyuncs.com/compatible-mode/v1', NULL, '阿里百炼联网检索', 'alibaba', 'web_search', '0', '{"search_engine":"search_std","count":5}', 'admin', 'admin', '0'
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM ai_model WHERE provider_name = 'alibaba' AND model_type = 'web_search');
