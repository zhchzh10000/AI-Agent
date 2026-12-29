package com.wanji.know.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serial;
import java.io.Serializable;

@Data
@NoArgsConstructor
@Schema(description = "批量评测单轮结果")
public class BatchSingleTurnResult implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private String answer;
    private String modelName;
    private Long aiModelId;
    private Long latencyMs;

    /**
     * 结构化参考 JSON 数组（与聊天 assistant 消息的 references 一致：documentId、documentName、url、sourceType）
     */
    @Schema(description = "参考来源 JSON 数组")
    private String referencesJson;

    public BatchSingleTurnResult(String answer, String modelName, Long aiModelId, Long latencyMs) {
        this.answer = answer;
        this.modelName = modelName;
        this.aiModelId = aiModelId;
        this.latencyMs = latencyMs;
    }
}
