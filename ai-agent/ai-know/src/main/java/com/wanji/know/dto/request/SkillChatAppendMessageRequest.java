package com.wanji.know.dto.request;

import lombok.Data;

/**
 * 追加技能会话消息（前端在发送/模拟流结束后写入）
 */
@Data
public class SkillChatAppendMessageRequest {

    private Long sessionId;
    /**
     * user / assistant / system
     */
    private String role;
    private String content;
}
