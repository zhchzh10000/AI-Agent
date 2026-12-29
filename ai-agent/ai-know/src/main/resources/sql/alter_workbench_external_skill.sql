-- 工作台外部技能支持
-- EXTERNAL 技能的文件不写入 ai_workbench_skill_file，只记录外部目录。
-- 外部目录由部署侧只读挂载，例如 /opt/ai-agent/skills/ppt-master。

ALTER TABLE `ai_workbench_skill`
  ADD COLUMN `external_path` VARCHAR(512) DEFAULT NULL COMMENT '外部技能绝对目录，仅 EXTERNAL' AFTER `source`;

ALTER TABLE `ai_workbench_skill`
  MODIFY COLUMN `source` VARCHAR(16) NOT NULL COMMENT 'BUILTIN/IMPORTED/GENERATED/EXTERNAL';
