package com.wanji.know.dto.skill;

import com.wanji.know.domain.AiSkillChatMessage;
import lombok.Data;

/**
 * 技能对话整包发送结果。
 */
@Data
public class SkillChatSendResponse {

    /** 本次对话所属会话；未传 sessionId 时由系统自动创建 */
    private Long sessionId;

    private AiSkillChatMessage assistantMessage;

    private Long replyToMessageId;

    private String quotePreview;

    private Long elapsedMs;
}
