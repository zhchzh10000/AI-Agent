package com.wanji.know.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serializable;
import java.util.Date;

/**
 * 批量评测明细 batch_qa_item（含人工评分列，见 alter_batch_qa_item_rating.sql）
 */
@Data
@TableName("batch_qa_item")
public class BatchQaItem implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;
    private Long runId;
    private Long taskId;
    private Integer seq;
    private Integer variantIdx;
    private String question;
    private String answer;
    private String model;
    private Long aiModelId;
    /** 与库表 TINYINT 一致：0/1 */
    private Integer enableWebSearch;
    private String agentUniqueKey;
    private String knowledgeSnapshot;
    private Date startedAt;
    private Date endedAt;
    private Long latencyMs;
    private String status;
    private String errorMessage;
    /** 结构化参考 JSON，与 AiChatMessage.referencesJson 字段含义一致 */
    @TableField("references_json")
    private String referencesJson;
    private Integer ratingScore;
    private String ratingComment;
    private Date ratedAt;
    private String ratedBy;
    private Date createTime;
    private Date updateTime;
}
