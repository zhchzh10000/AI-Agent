package com.wanji.know.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serial;
import java.io.Serializable;
import java.util.Date;

/**
 * 文档审核记录实体
 * 对应表：ai_document_audit
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("ai_document_audit")
public class AiDocumentAudit implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;
    private Long documentId;
    private String operation;
    private String applicantId;
    private String applicantName;
    private String auditorId;
    private String auditorName;
    private String result;
    private String comment;
    /** 知识质量分：通过 1-5；驳回 0；历史未打分为 null */
    private Integer score;
    /** 审核时文档内容快照(JSON)，便于查看每条记录对应的当时内容 */
    private String contentSnapshot;
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    private Date auditTime;
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    private Date createTime;
}
