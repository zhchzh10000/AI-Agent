-- ----------------------------
-- 定时任务工作模式：存量库增量迁移
-- 仅执行一次；MySQL 5.7 不支持 ADD COLUMN IF NOT EXISTS
-- 执行前核对：
--   SHOW COLUMNS FROM ai_scheduled_task;
--   SHOW COLUMNS FROM ai_scheduled_task_run;
-- ----------------------------

ALTER TABLE `ai_scheduled_task`
  ADD COLUMN `mode` varchar(16) NOT NULL DEFAULT 'chat'
  COMMENT '执行模式：chat/work' AFTER `state`;

ALTER TABLE `ai_scheduled_task_run`
  ADD COLUMN `mode` varchar(16) NOT NULL DEFAULT 'chat'
  COMMENT '运行模式：chat/work' AFTER `state`,
  ADD COLUMN `workbench_run_id` varchar(64) DEFAULT NULL
  COMMENT '关联 ai_agent_run.run_id，工作模式 start 事件后绑定' AFTER `chat_task_id`,
  ADD KEY `ix_schedule_workbench_run` (`workbench_run_id`);
