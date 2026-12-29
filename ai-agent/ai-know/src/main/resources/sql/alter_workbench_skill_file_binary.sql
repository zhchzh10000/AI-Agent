-- 工作台技能包允许二进制样板文件（当前支持 docx）
-- 文本仍存 file_content；docx 等二进制存 file_data。
--
-- 执行前可先确认列是否已存在：
--   SHOW COLUMNS FROM ai_workbench_skill_file LIKE 'file_data';

ALTER TABLE `ai_workbench_skill_file`
  ADD COLUMN `file_data` LONGBLOB COMMENT '二进制文件内容，例如 docx 模板' AFTER `file_content`;

-- 兼容旧版 Base64 方案：如果曾经把 docx 以 Base64 存入 file_content，迁移到 file_data。
UPDATE `ai_workbench_skill_file`
SET `file_data` = FROM_BASE64(`file_content`),
    `file_content` = NULL
WHERE `file_path` LIKE '%.docx'
  AND `file_data` IS NULL
  AND `file_content` IS NOT NULL;
