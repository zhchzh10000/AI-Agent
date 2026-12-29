-- 模型类型：技能模型（技能中心「立即使用」对话，model_type = skill）
-- 在目标库执行一次即可（幂等）

INSERT INTO sys_dict_data (dict_sort, dict_label, dict_value, dict_type, css_class, list_class, is_default, status, create_by, create_time, remark)
SELECT 15, '技能模型', 'skill', 'ai_model_type', '', 'warning', 'N', '0', 'admin', NOW(), '技能问答专用，与对话模型配置隔离'
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_dict_data WHERE dict_type = 'ai_model_type' AND dict_value = 'skill');
