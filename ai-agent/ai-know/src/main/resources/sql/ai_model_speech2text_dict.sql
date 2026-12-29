-- 模型类型字典：语音转文字（飞书语音入线等使用，对应 ModelManager speech2text）
INSERT INTO sys_dict_data (dict_sort, dict_label, dict_value, dict_type, css_class, list_class, is_default, status, create_by, create_time, remark)
SELECT 7, '语音转文字', 'speech2text', 'ai_model_type', '', 'warning', 'N', '0', 'admin', NOW(), 'OpenAI 兼容 /v1/audio/transcriptions，飞书语音转写'
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_dict_data WHERE dict_type = 'ai_model_type' AND dict_value = 'speech2text');
