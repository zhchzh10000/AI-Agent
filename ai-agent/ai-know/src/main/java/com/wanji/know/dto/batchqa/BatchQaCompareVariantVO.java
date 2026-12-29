package com.wanji.know.dto.batchqa;

import lombok.Data;

import java.util.Date;

/**
 * 批量评测对比评分：单条明细（含已有人工评分字段，便于前端回显）
 */
@Data
public class BatchQaCompareVariantVO {

    private Long id;
    private Long runId;
    private Long taskId;
    private Integer seq;
    private Integer variantIdx;
    private String question;
    private String answer;
    private String model;
    private Long aiModelId;
    /** 解析自 ai_model.model_name，默认模型为「默认对话模型」 */
    private String chatModelName;
    /** 该执行记录快照中的对话模型配置摘要（与列表「对话模型」列一致） */
    private String runChatModelNames;
    private Integer enableWebSearch;
    private String agentUniqueKey;
    private String knowledgeSnapshot;
    private String status;
    private String errorMessage;
    private String referencesJson;
    private Long latencyMs;
    private Integer ratingScore;
    private String ratingComment;
    private Date ratedAt;
    private String ratedBy;
}
