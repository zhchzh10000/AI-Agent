-- ai_chat_message 新增 attachment_summary_json 字段
-- 取值规则：仅 assistant 消息有值，存附件处理摘要 JSON（原始/送入字数、是否切片截断、每文件明细），供历史消息回显到对应用户消息的附件上
-- 执行前请确保 ai_chat_message 表已存在

ALTER TABLE `ai_chat_message`
ADD COLUMN `attachment_summary_json` TEXT NULL
  COMMENT '附件处理摘要JSON：原始/送入字数、是否切片截断、每文件明细；仅assistant消息' AFTER `references_json`;
