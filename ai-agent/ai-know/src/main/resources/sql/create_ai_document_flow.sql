-- 文档流程节点表：记录从创建到审核各节点及快照，用于流程查看
-- 执行前请确认 ai_documents 表存在

CREATE TABLE IF NOT EXISTS `ai_document_flow` (
  `id`            BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键',
  `document_id`   BIGINT NOT NULL COMMENT '文档ID',
  `node_type`     VARCHAR(30) NOT NULL COMMENT '节点类型：create/submit/approve/resubmit/withdraw/edit',
  `node_status`   VARCHAR(20) NOT NULL COMMENT '节点状态：processing/pending/pass/reject/withdrawn/edited',
  `operator_id`   VARCHAR(64) DEFAULT NULL COMMENT '操作人',
  `operator_name` VARCHAR(100) DEFAULT NULL COMMENT '操作人姓名',
  `comment`       VARCHAR(500) DEFAULT NULL COMMENT '备注/反馈原因',
  `snapshot_json` LONGTEXT DEFAULT NULL COMMENT '节点时的文档快照(JSON)',
  `create_time`   DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '节点时间',
  PRIMARY KEY (`id`),
  KEY `idx_document_time` (`document_id`,`create_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='文档流程节点表';
