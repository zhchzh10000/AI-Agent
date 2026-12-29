-- ai_agent 新增发布页按钮配置字段
-- 执行前请确保 ai_agent 表已存在（含 sentence_cite_enabled 字段）
-- MySQL 5.7 不支持 ADD COLUMN IF NOT EXISTS，请执行一次后用 SHOW COLUMNS 核对
-- 存量智能体默认隐藏，不影响已有发布页

ALTER TABLE `ai_agent`
  ADD COLUMN `publish_button_text` varchar(32) COLLATE utf8_bin DEFAULT NULL
    COMMENT '发布页按钮名称' AFTER `sentence_cite_enabled`,
  ADD COLUMN `publish_button_url` varchar(500) COLLATE utf8_bin DEFAULT NULL
    COMMENT '发布页按钮跳转地址（完整 http/https 链接）' AFTER `publish_button_text`,
  ADD COLUMN `publish_button_visible` tinyint(1) NOT NULL DEFAULT '0'
    COMMENT '发布页按钮是否显示：0隐藏 1显示' AFTER `publish_button_url`;
