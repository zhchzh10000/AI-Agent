-- 批量评测明细：人工评分（§7.8）。已执行过或列已存在时报错可忽略。
ALTER TABLE batch_qa_item
    ADD COLUMN rating_score TINYINT DEFAULT NULL COMMENT '人工评分 1-10（与强反馈一致）' AFTER error_message,
    ADD COLUMN rating_comment VARCHAR(2000) DEFAULT NULL COMMENT '评分备注' AFTER rating_score,
    ADD COLUMN rated_at DATETIME DEFAULT NULL COMMENT '评分时间' AFTER rating_comment,
    ADD COLUMN rated_by VARCHAR(64) DEFAULT NULL COMMENT '评分人' AFTER rated_at;
