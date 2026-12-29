package com.wanji.know.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

/**
 * 批量评测：单轮调用（不落会话/消息表）
 */
@Data
@Schema(description = "批量评测单轮请求（内部调用）")
public class BatchSingleTurnRequest implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "智能体 uniqueKey")
    private String uniqueKey;

    @Schema(description = "用户问题")
    private String message;

    @Schema(description = "知识库 ID 列表")
    private List<Long> selectedKnowledgeIds;

    @Schema(description = "是否联网")
    private Boolean enableWebSearch;

    /**
     * {@code ai_model.id}；null 表示使用当前平台启用的默认 Chat 模型
     */
    @Schema(description = "指定 Chat 模型主键，空则默认")
    private Long aiModelId;
}
