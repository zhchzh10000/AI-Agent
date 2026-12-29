package com.wanji.know.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 卡片/对话页展示用：已启用对话模型摘要（不含密钥与完整配置）
 */
@Data
@Schema(description = "已启用对话模型摘要")
public class AiModelChatSummaryVo {

    @Schema(description = "ai_model 主键")
    private Long id;

    @Schema(description = "服务商")
    private String providerName;

    @Schema(description = "模型名")
    private String modelName;

    @Schema(description = "模型类型，固定为 chat")
    private String modelType;

    @Schema(description = "是否支持多模态图片输入")
    private Boolean multimodal;
}
