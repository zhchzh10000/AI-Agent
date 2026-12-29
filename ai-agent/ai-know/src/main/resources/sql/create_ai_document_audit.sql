-- 文档审核记录表
-- 执行前请确认 ai_documents 表存在

CREATE TABLE IF NOT EXISTS `ai_document_audit` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键',
  `document_id` BIGINT NOT NULL COMMENT '文档ID',
  `operation` VARCHAR(20) DEFAULT 'approve' COMMENT '操作类型：add/delete/edit/approve/withdraw/submit/resubmit',
  `applicant_id` VARCHAR(64) DEFAULT NULL COMMENT '申请人',
  `applicant_name` VARCHAR(100) DEFAULT NULL COMMENT '申请人姓名',
  `auditor_id` VARCHAR(64) DEFAULT NULL COMMENT '审核人',
  `auditor_name` VARCHAR(100) DEFAULT NULL COMMENT '审核人姓名',
  `result` VARCHAR(20) NOT NULL COMMENT '审核结果：pass/reject/withdrawn/pending/edited',
  `comment` VARCHAR(500) DEFAULT NULL COMMENT '反馈原因',
  `audit_time` DATETIME NOT NULL COMMENT '审核时间',
  `create_time` DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  PRIMARY KEY (`id`),
  KEY `idx_document_id` (`document_id`),
  KEY `idx_create_time` (`create_time`),
  KEY `idx_result` (`result`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='文档审核记录表';
