-- ============================================================================
-- 句末溯源 quote 上限由 300 字调整为 800 字：sentence_refs_json 扩到 MEDIUMTEXT。
--
-- 原因：一句可挂多条引用，同一条 quote 会按句重复序列化；20 条/消息 × 800 字
-- （UTF-8 中文约 3 字节/字）在多引用情况下会超过 TEXT 的 65535 字节上限，
-- 写入会被截断或报错，因此列类型升级为 MEDIUMTEXT（16MB）。
--
-- 执行说明（本机无 mysql CLI，用 pymysql 对 v3 / v4 各执行一次，见 docs 双库同步规则）：
--   MODIFY COLUMN 本身幂等（重复执行无副作用），可直接执行；执行前可先查
--   information_schema.COLUMNS 确认当前 DATA_TYPE 为 text 再改。
-- ============================================================================

ALTER TABLE `ai_chat_message`
    MODIFY COLUMN `sentence_refs_json` MEDIUMTEXT DEFAULT NULL
        COMMENT '句级溯源 JSON:[{sentenceText,startOffset,endOffset,citations:[{docIndex,documentId,documentName,quote,pageNumber}]}]';

ALTER TABLE `ai_chat_message_version`
    MODIFY COLUMN `sentence_refs_json` MEDIUMTEXT DEFAULT NULL
        COMMENT '句级溯源 JSON:[{sentenceText,startOffset,endOffset,citations:[{docIndex,documentId,documentName,quote,pageNumber}]}]';
