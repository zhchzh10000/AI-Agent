-- 技能类型 + 绑定模型字段
-- skill_type: skill=技能型（走技能模型 + SKILL.md），tool=工具型（走流模型，仅基本信息+绑模型）
-- model_id: 绑定的 ai_model.id（skill 型绑 skill 模型，tool 型绑 flow 模型）

ALTER TABLE `ai_skill`
  ADD COLUMN `skill_type` varchar(16) NOT NULL DEFAULT 'skill' COMMENT 'skill=技能型 tool=工具型' AFTER `publish_url`,
  ADD COLUMN `model_id` bigint DEFAULT NULL COMMENT '绑定的模型 id' AFTER `skill_type`;
