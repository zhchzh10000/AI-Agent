-- ai_chat_message_version 新增 used_web_search 字段
-- 每个版本保留该版本回答是否使用联网检索：0-未联网，1-联网

ALTER TABLE `ai_chat_message_version`
ADD COLUMN `used_web_search` TINYINT DEFAULT 0 COMMENT '该版本是否使用联网检索：0-否，1-是' AFTER `references_json`;
