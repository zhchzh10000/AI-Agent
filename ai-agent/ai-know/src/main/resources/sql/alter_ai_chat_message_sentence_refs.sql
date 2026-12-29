-- ============================================================================
-- 智能体「句末溯源」：ai_chat_message 增加句级溯源 JSON 列。
-- 仅知识库问答且有合法 [N] 标注时写入；其余（开关关/任务模式/未命中）为 NULL。
--
-- 执行说明（本机无 mysql CLI，用 pymysql 对 v3 / v4 各执行一次，见 docs 双库同步规则）：
--   先查 information_schema.COLUMNS 确认列不存在，再执行，保证幂等。
-- ============================================================================

ALTER TABLE `ai_chat_message`
    ADD COLUMN `sentence_refs_json` TEXT DEFAULT NULL
        COMMENT '句级溯源 JSON:[{sentenceText,startOffset,endOffset,citations:[{docIndex,documentId,documentName,quote,pageNumber}]}]';
