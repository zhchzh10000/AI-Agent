-- 火山引擎服务商 + speech2text 示例（status=0 默认关闭，配置密钥后改为 1 启用）
INSERT INTO sys_dict_data (dict_sort, dict_label, dict_value, dict_type, css_class, list_class, is_default, status, create_by, create_time, remark)
SELECT 7, '火山引擎', 'volcano', 'ai_model_provider', '', 'danger', 'N', '0', 'admin', NOW(), '豆包语音 ASR'
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_dict_data WHERE dict_type = 'ai_model_provider' AND dict_value = 'volcano');

INSERT INTO `ai_model` (model_name, model_url, api_key, model_desc, provider_name, model_type, status, config, create_by, update_by, del_flag)
SELECT '火山语音转写', 'https://openspeech.bytedance.com', NULL, '豆包语音大模型录音文件识别2.0', 'volcano', 'speech2text', '0',
       '{"appKey":"","resourceId":"volc.seedasr.auc"}', 'admin', 'admin', '0'
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM ai_model WHERE provider_name = 'volcano' AND model_type = 'speech2text');
