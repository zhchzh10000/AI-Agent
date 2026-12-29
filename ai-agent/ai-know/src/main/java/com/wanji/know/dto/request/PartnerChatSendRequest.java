package com.wanji.know.dto.request;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 智能伙伴首页对话整包发送
 */
@Data
public class PartnerChatSendRequest {

    private Long sessionId;

    private Long userMessageId;

    private String message;

    /** 本回合选用的技能实例；为空则为通用对话 */
    private Long instanceId;

    /** 本回合选用的知识库 Agent；与 instanceId 互斥 */
    private String agentUniqueKey;

    private List<String> attachmentUrls = new ArrayList<>();
}
