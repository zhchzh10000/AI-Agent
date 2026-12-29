-- 联网检索 - 部门级配置表（替代 sys_config 额度配置）
-- 配置入口：智能体管理页面右上角配置图标
-- 按部门配置：是否可开启联网检索、每人每月额度

CREATE TABLE IF NOT EXISTS `ai_web_search_dept_config` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键ID',
  `dept_id` BIGINT NOT NULL COMMENT '部门ID',
  `enabled` TINYINT NOT NULL DEFAULT 0 COMMENT '是否允许该部门使用联网检索：0-否，1-是',
  `monthly_quota_per_user` INT NOT NULL DEFAULT 0 COMMENT '每人每月额度（次），0表示不限制',
  `create_by` VARCHAR(64) DEFAULT NULL COMMENT '创建者',
  `create_time` DATETIME DEFAULT NULL COMMENT '创建时间',
  `update_by` VARCHAR(64) DEFAULT NULL COMMENT '更新者',
  `update_time` DATETIME DEFAULT NULL COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_dept_id` (`dept_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='联网检索部门配置表';
