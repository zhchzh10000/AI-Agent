-- ============================================================================
-- 智能体「工作任务模式」L0：数据模型
-- 1) ai_agent 加 task_mode_enabled（是否给该智能体开放「任务模式」开关，语义同 kb_visible）
-- 2) 新增 ai_chat_task（任务模式执行记录：计划 / 当前步 / 每步产物 / 最终汇总 / assistant 消息id）
--
-- 执行说明（本机无 mysql CLI，用 pymysql 对 v3 / v4 各执行一次，见 docs 双库同步规则）：
--   先查 information_schema.COLUMNS 确认列/表不存在，再执行，保证幂等。
-- ============================================================================

ALTER TABLE `ai_agent`
    ADD COLUMN `task_mode_enabled` TINYINT(1) NOT NULL DEFAULT 0
        COMMENT '聊天页是否开放「任务模式」（0关闭 1开放）';

CREATE TABLE IF NOT EXISTS `ai_chat_task` (
    `id`                BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    `agent_id`          BIGINT       DEFAULT NULL COMMENT '智能体ID',
    `session_id`        BIGINT       DEFAULT NULL COMMENT '会话ID',
    `user_key`          VARCHAR(64)  DEFAULT NULL COMMENT '用户标识（用户名或用户ID）',
    `status`            VARCHAR(16)  DEFAULT 'running' COMMENT '执行状态：running/done/failed/aborted',
    `plan_json`         LONGTEXT     DEFAULT NULL COMMENT '步骤数组 JSON：[{stepType,query,label}]',
    `step_index`        INT          DEFAULT 0 COMMENT '当前步索引（从0起）',
    `step_results_json` LONGTEXT     DEFAULT NULL COMMENT '每步已产出的中间结果 JSON 数组',
    `product_text`      LONGTEXT     DEFAULT NULL COMMENT '最终汇总文本（同时落 assistant 消息）',
    `message_id`        BIGINT       DEFAULT NULL COMMENT '落库的 assistant 消息 id',
    `create_time`       DATETIME     DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time`       DATETIME     DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    KEY `idx_session_id` (`session_id`),
    KEY `idx_agent_id` (`agent_id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '任务模式执行记录';
