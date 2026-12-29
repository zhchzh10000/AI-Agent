package com.wanji.know.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

@Data
@Schema(description = "智能体聊天补充录入统计（当前用户）")
public class ChatKbSupplementStatsResponse {

    @Schema(description = "已提交总数")
    private int totalSubmitted;

    @Schema(description = "待审核（含处理中）")
    private int pendingCount;

    @Schema(description = "已生效")
    private int enabledCount;

    @Schema(description = "已驳回")
    private int rejectedCount;

    @Schema(description = "已撤回")
    private int withdrawnCount;

    @Schema(description = "处理失败")
    private int failedCount;
}
