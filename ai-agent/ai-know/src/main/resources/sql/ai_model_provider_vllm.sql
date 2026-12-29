-- ============================================================
-- 为已有环境补充 vLLM 服务商字典
-- 执行后【必须】刷新字典缓存，否则下拉框不显示 vLLM：
--   方式一：系统管理 > 字典管理 > 点击「刷新缓存」按钮
--   方式二：重启后端服务
-- ============================================================
INSERT INTO sys_dict_data (dict_sort, dict_label, dict_value, dict_type, css_class, list_class, is_default, status, create_by, create_time, remark)
SELECT 3, 'vLLM', 'vllm', 'ai_model_provider', '', 'warning', 'N', '0', 'admin', NOW(), '' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_dict_data WHERE dict_type = 'ai_model_provider' AND dict_value = 'vllm');
