-- ============================================================================
-- 智能体「句末溯源」：ai_chat_message_version 同步增加句级溯源 JSON 列。
-- 重新生成 / 版本切换时，各版本独立保存 sentence_refs，避免标注丢失或串版。
--
-- 执行说明（本机无 mysql CLI，用 pymysql 对 v3 / v4 各执行一次，见 docs 双库同步规则）：
--   先查 information_schema.COLUMNS 确认列不存在，再执行，保证幂等。
-- ============================================================================

ALTER TABLE `ai_chat_message_version`
    ADD COLUMN `sentence_refs_json` TEXT DEFAULT NULL
        COMMENT '句级溯源 JSON:[{sentenceText,startOffset,endOffset,citations:[{docIndex,documentId,documentName,quote,pageNumber}]}]';
