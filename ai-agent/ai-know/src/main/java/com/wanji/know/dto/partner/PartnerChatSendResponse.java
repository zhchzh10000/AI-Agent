package com.wanji.know.dto.partner;

import com.wanji.know.domain.AiPartnerChatMessage;
import lombok.Data;

@Data
public class PartnerChatSendResponse {

    private Long sessionId;

    private AiPartnerChatMessage assistantMessage;

    private Long replyToMessageId;

    private String quotePreview;

    private Long elapsedMs;
}
