-- 联网检索 - 每用户每月用量表
-- 按自然月统计，每次成功调用 +1

CREATE TABLE IF NOT EXISTS `ai_web_search_usage` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键ID',
  `user_id` BIGINT NOT NULL COMMENT '用户ID',
  `year_month` VARCHAR(7) NOT NULL COMMENT '年月，格式 YYYY-MM',
  `usage_count` INT NOT NULL DEFAULT 0 COMMENT '当月已使用次数',
  `create_time` DATETIME DEFAULT NULL COMMENT '创建时间',
  `update_time` DATETIME DEFAULT NULL ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_year_month` (`user_id`, `year_month`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='联网检索用量表';
