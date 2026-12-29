-- 修复 ai_chat_attachment 表字符集，解决 content_text 写入中文报错：
-- Incorrect string value: '\xE5\xAD\x98\xE5\x82\xA8...' for column 'content_text'
-- 若表已存在且为 latin1/utf8，执行以下语句改为 utf8mb4 后，智能体附件解析即可正常写入中文。
ALTER TABLE ai_chat_attachment CONVERT TO CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
