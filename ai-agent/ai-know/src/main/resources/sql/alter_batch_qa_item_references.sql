-- 批量评测明细：结构化参考来源（评分回显与导出追溯）。已存在列时可忽略报错。
ALTER TABLE batch_qa_item
    ADD COLUMN references_json MEDIUMTEXT DEFAULT NULL COMMENT '结构化参考来源 JSON（与聊天 references 一致）' AFTER error_message;
