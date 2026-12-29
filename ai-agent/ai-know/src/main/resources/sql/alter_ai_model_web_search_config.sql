-- ============================================================
-- 联网检索 - 为已有 ai_model 的 config 补充 search_engine、count
-- 若 config 中缺少 search_engine，补充默认 search_std
-- 若 config 中缺少 count，补充默认 5
-- 执行一次即可（MySQL 5.7+）
-- ============================================================

-- 为 config 中缺少 search_engine 的 web_search 模型补充 search_engine
UPDATE ai_model
SET config = JSON_SET(COALESCE(NULLIF(TRIM(config), ''), '{}'), '$.search_engine', 'search_std')
WHERE model_type = 'web_search'
  AND (config IS NULL OR config = '' OR config NOT LIKE '%search_engine%');

-- 为 config 中缺少 count 的 web_search 模型补充 count
UPDATE ai_model
SET config = JSON_SET(COALESCE(NULLIF(TRIM(config), ''), '{}'), '$.count', 5)
WHERE model_type = 'web_search'
  AND (config IS NULL OR config = '' OR config NOT LIKE '%"count"%');
