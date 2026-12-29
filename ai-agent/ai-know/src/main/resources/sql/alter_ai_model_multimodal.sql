-- 对话模型多模态开关：ai_model.is_multimodal
-- 适用：已有 ai_model 表的环境
-- 幂等说明：先查 information_schema.COLUMNS，再执行 DDL，可重复执行。
-- 存量模型默认 0，保持原有 OCR 行为；发布时仅将已验证视觉模型的开关置 1。

SET @has_is_multimodal := (
    SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'ai_model' AND COLUMN_NAME = 'is_multimodal'
);
SET @ddl := IF(@has_is_multimodal = 0,
    'ALTER TABLE `ai_model` ADD COLUMN `is_multimodal` tinyint(1) NOT NULL DEFAULT 0 COMMENT ''对话模型是否支持多模态图片输入(0否 1是)'' AFTER `model_type`',
    'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
