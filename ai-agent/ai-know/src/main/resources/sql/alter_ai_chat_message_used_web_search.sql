-- ai_chat_message 新增 used_web_search 字段
-- 取值规则：用户只勾选知识库(未勾选联网)→0；不论是否勾选知识库，只要勾选了联网→1
-- 执行前请确保 ai_chat_message 表已存在

ALTER TABLE `ai_chat_message`
ADD COLUMN `used_web_search` TINYINT DEFAULT 0 
  COMMENT '生成该回复时是否启用联网检索：0-未勾选联网，1-勾选了联网，null-旧数据' AFTER `document_ids`;
