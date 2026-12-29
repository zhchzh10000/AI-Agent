package com.wanji.know.dto.batchqa;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import lombok.Data;

import java.util.List;

@Data
@Schema(description = "创建批量评测任务")
public class BatchQaTaskCreateRequest {

    @Schema(description = "任务名称")
    private String name;

    @NotBlank
    @Schema(description = "智能体 uniqueKey")
    private String agentUniqueKey;

    @NotEmpty
    @Schema(description = "知识库 ID 列表")
    private List<Long> knowledgeIds;

    @Schema(description = "是否联网")
    private Boolean enableWebSearch;

    @Schema(description = "模型 ai_model.id 列表，空则仅跑默认 Chat 模型一次")
    private List<Long> modelIds;

    @NotEmpty
    @Schema(description = "题目列表")
    private List<String> questions;
}
