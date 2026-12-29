package com.wanji.know.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.util.LinkedHashMap;
import java.util.Map;

@Data
@Schema(description = "智能体聊天补充录入统计（按会话分组，当前用户）")
public class ChatKbSupplementStatsGroupedResponse {

    @Schema(description = "本智能体合计")
    private ChatKbSupplementStatsResponse agent = new ChatKbSupplementStatsResponse();

    @Schema(description = "各会话统计，key 为 sessionId")
    private Map<Long, ChatKbSupplementStatsResponse> bySessionId = new LinkedHashMap<>();
}
