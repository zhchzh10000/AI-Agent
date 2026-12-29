-- ============================================================================
-- 通用智能体：试点/全量激活脚本（MySQL）
--
-- 仅在支持 GENERAL 的后端发布完成、菜单灰度确认后执行。
-- 试点：enabled=1、status=close（仅 Web）；全量：status=open、enabled=1（开放 API）。
-- 执行前确认 general_kb 为合法的 GENERAL+DYNAMIC+dept_id=null 记录。
-- ============================================================================

-- 试点 Web：开启启用，但保持未公开发布
UPDATE `ai_agent`
SET `status` = 'close', `update_time` = NOW()
WHERE `unique_key` = 'general_kb'
  AND `agent_type` = 'GENERAL'
  AND `scope_mode` = 'DYNAMIC';

UPDATE `ai_general_agent_config` c
JOIN `ai_agent` a ON a.`id` = c.`agent_id`
SET c.`enabled` = 1, c.`update_time` = NOW()
WHERE a.`unique_key` = 'general_kb'
  AND a.`agent_type` = 'GENERAL';

-- 全量：开放公开发布页与三方 API（按上线单执行）
-- UPDATE `ai_agent`
-- SET `status` = 'open', `update_time` = NOW()
-- WHERE `unique_key` = 'general_kb'
--   AND `agent_type` = 'GENERAL'
--   AND `scope_mode` = 'DYNAMIC';

-- 关闭/回滚：先停总开关，再停公开发布
-- UPDATE ai_general_agent_config c JOIN ai_agent a ON a.id = c.agent_id
--   SET c.enabled = 0 WHERE a.unique_key = 'general_kb';
-- UPDATE ai_agent SET status = 'close' WHERE unique_key = 'general_kb';
