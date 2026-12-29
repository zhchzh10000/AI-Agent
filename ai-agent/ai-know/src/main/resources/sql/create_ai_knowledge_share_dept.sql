-- 知识库共享范围：无记录 + shared=1 表示全部其他部门；有记录则仅共享给所列部门
CREATE TABLE IF NOT EXISTS `ai_knowledge_share_dept` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键',
  `knowledge_id` BIGINT NOT NULL COMMENT '二级知识库ID',
  `dept_id` BIGINT NOT NULL COMMENT '被共享的部门ID',
  `create_time` DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_knowledge_dept` (`knowledge_id`, `dept_id`),
  KEY `idx_dept_id` (`dept_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='知识库共享部门范围';
