-- 工作台技能私有/公开：可见性字段与命名空间唯一键
-- 适用：已有 ai_workbench_skill 表的环境
--
-- 说明：
--   1) visibility 默认 PRIVATE；存量行统一回填 PUBLIC；
--   2) owner_user_key 永久保留原始创建者；
--   3) scope_key 为生成列：公开为 ''，私有为 owner_user_key；
--   4) 唯一键由 (name, del_flag) 改为 (scope_key, name, del_flag)。
--
-- 执行前请备份 ai_workbench_skill。

ALTER TABLE `ai_workbench_skill`
  ADD COLUMN `visibility` VARCHAR(16) NOT NULL DEFAULT 'PRIVATE'
      COMMENT 'PUBLIC/PRIVATE' AFTER `source`,
  ADD COLUMN `owner_user_key` VARCHAR(64) NOT NULL DEFAULT ''
      COMMENT '原始所有者/创建者；内置与外部为空串' AFTER `visibility`,
  ADD COLUMN `publish_status` VARCHAR(16) NOT NULL DEFAULT 'NONE'
      COMMENT 'NONE/PENDING/APPROVED/REJECTED/OFFLINE' AFTER `owner_user_key`,
  ADD COLUMN `published_at` DATETIME DEFAULT NULL COMMENT '最近一次公开时间',
  ADD COLUMN `published_by` VARCHAR(64) DEFAULT NULL COMMENT '最近一次审核通过/下架操作人';

-- 存量全部按公开处理，避免现有用户功能回退
UPDATE `ai_workbench_skill`
SET `visibility` = 'PUBLIC';

-- 存量 IMPORTED / GENERATED 保留原始所有者，标记为历史公开
UPDATE `ai_workbench_skill` s
JOIN `sys_user` u
  ON u.`user_name` = s.`create_by`
 AND u.`del_flag` = '0'
SET s.`owner_user_key` = u.`user_name`
WHERE s.`create_by` IS NOT NULL
  AND s.`create_by` <> ''
  AND s.`source` IN ('IMPORTED', 'GENERATED');

UPDATE `ai_workbench_skill`
SET `publish_status` = 'APPROVED',
    `published_at` = COALESCE(`update_time`, `create_time`),
    `published_by` = 'system'
WHERE `source` IN ('IMPORTED', 'GENERATED')
  AND `publish_status` = 'NONE';

-- 命名空间唯一键
-- 如果 uk_wb_skill_name 不存在，请先确认当前索引名再调整本行。
ALTER TABLE `ai_workbench_skill` DROP INDEX `uk_wb_skill_name`;

ALTER TABLE `ai_workbench_skill`
  ADD COLUMN `scope_key` VARCHAR(64)
    GENERATED ALWAYS AS (IF(`visibility` = 'PUBLIC', '', `owner_user_key`)) STORED
    COMMENT '公开为空串，私有为 owner_user_key' AFTER `owner_user_key`;

ALTER TABLE `ai_workbench_skill`
  ADD UNIQUE KEY `uk_wb_skill_scope_name` (`scope_key`, `name`, `del_flag`);

-- 可选：MySQL 8.0.16+ 强制校验；5.7 解析但不强制
ALTER TABLE `ai_workbench_skill`
  ADD CONSTRAINT `chk_wb_skill_private_owner`
  CHECK (`visibility` = 'PUBLIC' OR `owner_user_key` <> '');

CREATE TABLE IF NOT EXISTS `ai_workbench_skill_publish_request` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `skill_id` bigint(20) NOT NULL COMMENT '技能ID',
  `skill_name` varchar(64) DEFAULT NULL COMMENT '申请时技能名快照',
  `applicant_user_key` varchar(64) NOT NULL COMMENT '申请人',
  `applicant_dept_id` bigint(20) DEFAULT NULL COMMENT '申请人部门快照',
  `status` varchar(16) NOT NULL COMMENT 'PENDING/APPROVED/REJECTED/CANCELLED/OFFLINE',
  `review_mode` varchar(16) NOT NULL DEFAULT 'REVIEW' COMMENT 'REVIEW/EXEMPT',
  `apply_reason` varchar(1024) DEFAULT NULL COMMENT '申请说明或免审查公开原因',
  `assigned_reviewer_user_key` varchar(64) DEFAULT NULL COMMENT '申请时指定的审核人；免审查时为空',
  `assigned_reviewer_dept_id` bigint(20) DEFAULT NULL COMMENT '指定审核人部门快照',
  `assigned_time` datetime DEFAULT NULL COMMENT '指派时间',
  `review_comment` varchar(1024) DEFAULT NULL COMMENT '审核意见；驳回时必填',
  `reviewer_user_key` varchar(64) DEFAULT NULL COMMENT '实际审核人',
  `reviewer_dept_id` bigint(20) DEFAULT NULL COMMENT '实际审核人部门快照',
  `review_time` datetime DEFAULT NULL,
  `skill_version` varchar(32) DEFAULT NULL COMMENT '申请时的技能版本',
  `content_hash` varchar(64) DEFAULT NULL COMMENT '申请内容哈希',
  `content_manifest` mediumtext DEFAULT NULL COMMENT '申请时文件清单快照 JSON',
  `create_time` datetime DEFAULT NULL,
  `update_time` datetime DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_wb_publish_status` (`status`,`create_time`),
  KEY `idx_wb_publish_reviewer` (`assigned_reviewer_user_key`,`status`),
  KEY `idx_wb_publish_skill` (`skill_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='工作台技能公开申请与审核记录';

CREATE TABLE IF NOT EXISTS `ai_workbench_skill_publish_log` (
  `id` bigint(20) NOT NULL AUTO_INCREMENT,
  `request_id` bigint(20) DEFAULT NULL COMMENT '申请ID；迁移遗留下架等无申请记录时为空',
  `skill_id` bigint(20) NOT NULL COMMENT '技能ID',
  `skill_name` varchar(64) DEFAULT NULL COMMENT '操作时技能名快照',
  `action` varchar(32) NOT NULL COMMENT 'APPLY/PASS/REJECT/CANCEL/OFFLINE/REASSIGN/EXEMPT_PUBLISH/CONFLICT_REJECT',
  `operator_user_key` varchar(64) NOT NULL COMMENT '操作人',
  `from_reviewer_user_key` varchar(64) DEFAULT NULL COMMENT '改派前审核人',
  `to_reviewer_user_key` varchar(64) DEFAULT NULL COMMENT '改派后审核人',
  `reason` varchar(1024) DEFAULT NULL COMMENT '改派/下架/冲突消解原因',
  `detail` mediumtext DEFAULT NULL COMMENT '操作明细 JSON，如审核检查项勾选快照',
  `create_time` datetime DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_wb_publish_log_request` (`request_id`),
  KEY `idx_wb_publish_log_skill` (`skill_id`,`create_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='工作台技能公开流程操作日志';
