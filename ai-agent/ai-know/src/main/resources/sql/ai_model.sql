-- ============================================================
-- AI 模型管理表及初始化数据
-- 执行顺序：1.建表 2.字典 3.初始化数据
-- ============================================================

-- 1. 建表
CREATE TABLE IF NOT EXISTS `ai_model` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '主键ID',
  `model_name` varchar(100) NOT NULL COMMENT '模型名称',
  `model_url` varchar(500) NOT NULL COMMENT '模型API地址',
  `api_key` varchar(500) DEFAULT NULL COMMENT 'API密钥',
  `model_desc` varchar(500) DEFAULT NULL COMMENT '模型描述',
  `provider_name` varchar(50) NOT NULL COMMENT '服务商标识(openai/ollama等)',
  `model_type` varchar(20) NOT NULL COMMENT '模型类型(embedding/chat)',
  `is_multimodal` tinyint(1) NOT NULL DEFAULT 0 COMMENT '对话模型是否支持多模态图片输入(0否 1是)',
  `status` char(1) NOT NULL DEFAULT '0' COMMENT '状态(0关闭 1开启)',
  `config` varchar(2000) DEFAULT NULL COMMENT '额外配置JSON',
  `create_time` datetime DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `create_by` varchar(64) DEFAULT '' COMMENT '创建人',
  `update_by` varchar(64) DEFAULT '' COMMENT '更新人',
  `del_flag` char(1) DEFAULT '0' COMMENT '删除标志(0存在 2删除)',
  PRIMARY KEY (`id`),
  KEY `idx_model_type` (`model_type`),
  KEY `idx_status` (`status`),
  KEY `idx_del_flag` (`del_flag`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='AI模型管理表';

-- 2. 字典类型（若已存在可跳过）
INSERT INTO sys_dict_type (dict_name, dict_type, status, create_by, create_time, remark)
SELECT '模型类型', 'ai_model_type', '0', 'admin', NOW(), 'AI模型类型' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_dict_type WHERE dict_type = 'ai_model_type');
INSERT INTO sys_dict_type (dict_name, dict_type, status, create_by, create_time, remark)
SELECT '模型状态', 'ai_model_status', '0', 'admin', NOW(), 'AI模型开启关闭状态' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_dict_type WHERE dict_type = 'ai_model_status');
INSERT INTO sys_dict_type (dict_name, dict_type, status, create_by, create_time, remark)
SELECT '模型服务商', 'ai_model_provider', '0', 'admin', NOW(), 'AI模型服务商' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_dict_type WHERE dict_type = 'ai_model_provider');

-- 3. 字典数据
INSERT INTO sys_dict_data (dict_sort, dict_label, dict_value, dict_type, css_class, list_class, is_default, status, create_by, create_time, remark)
SELECT 1, '对话模型', 'chat', 'ai_model_type', '', 'primary', 'N', '0', 'admin', NOW(), '' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_dict_data WHERE dict_type = 'ai_model_type' AND dict_value = 'chat');
INSERT INTO sys_dict_data (dict_sort, dict_label, dict_value, dict_type, css_class, list_class, is_default, status, create_by, create_time, remark)
SELECT 2, '嵌入模型', 'embedding', 'ai_model_type', '', 'success', 'N', '0', 'admin', NOW(), '' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_dict_data WHERE dict_type = 'ai_model_type' AND dict_value = 'embedding');
INSERT INTO sys_dict_data (dict_sort, dict_label, dict_value, dict_type, css_class, list_class, is_default, status, create_by, create_time, remark)
SELECT 15, '技能模型', 'skill', 'ai_model_type', '', 'warning', 'N', '0', 'admin', NOW(), '技能问答专用' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_dict_data WHERE dict_type = 'ai_model_type' AND dict_value = 'skill');

INSERT INTO sys_dict_data (dict_sort, dict_label, dict_value, dict_type, css_class, list_class, is_default, status, create_by, create_time, remark)
SELECT 1, '关闭', '0', 'ai_model_status', '', 'danger', 'Y', '0', 'admin', NOW(), '' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_dict_data WHERE dict_type = 'ai_model_status' AND dict_value = '0');
INSERT INTO sys_dict_data (dict_sort, dict_label, dict_value, dict_type, css_class, list_class, is_default, status, create_by, create_time, remark)
SELECT 2, '开启', '1', 'ai_model_status', '', 'success', 'N', '0', 'admin', NOW(), '' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_dict_data WHERE dict_type = 'ai_model_status' AND dict_value = '1');

INSERT INTO sys_dict_data (dict_sort, dict_label, dict_value, dict_type, css_class, list_class, is_default, status, create_by, create_time, remark)
SELECT 1, 'OpenAI', 'openai', 'ai_model_provider', '', 'primary', 'N', '0', 'admin', NOW(), '' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_dict_data WHERE dict_type = 'ai_model_provider' AND dict_value = 'openai');
INSERT INTO sys_dict_data (dict_sort, dict_label, dict_value, dict_type, css_class, list_class, is_default, status, create_by, create_time, remark)
SELECT 2, 'Ollama', 'ollama', 'ai_model_provider', '', 'info', 'N', '0', 'admin', NOW(), '' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_dict_data WHERE dict_type = 'ai_model_provider' AND dict_value = 'ollama');
INSERT INTO sys_dict_data (dict_sort, dict_label, dict_value, dict_type, css_class, list_class, is_default, status, create_by, create_time, remark)
SELECT 3, 'vLLM', 'vllm', 'ai_model_provider', '', 'warning', 'N', '0', 'admin', NOW(), '' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM sys_dict_data WHERE dict_type = 'ai_model_provider' AND dict_value = 'vllm');

-- 4. 初始化数据（当前 application.yml 中使用的模型，首次执行）
INSERT INTO `ai_model` (
  `model_name`, `model_url`, `api_key`, `model_desc`,
  `provider_name`, `model_type`, `status`, `config`,
  `create_by`, `update_by`, `del_flag`
) VALUES
  ('bge-m3', 'http://localhost:11434', NULL, 'Ollama 嵌入模型，用于知识库向量化',
   'ollama', 'embedding', '1', NULL, 'admin', 'admin', '0'),
  ('gpt-5.2', 'https://api.chatanywhere.tech', NULL,
   'ChatAnywhere 对话模型，OpenAI 兼容 API', 'openai', 'chat', '1',
   '{"temperature":0.7,"maxTokens":1024}', 'admin', 'admin', '0');
