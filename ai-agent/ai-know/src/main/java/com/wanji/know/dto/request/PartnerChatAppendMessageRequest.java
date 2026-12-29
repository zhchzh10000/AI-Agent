package com.wanji.know.dto.request;

import lombok.Data;

@Data
public class PartnerChatAppendMessageRequest {

    private Long sessionId;
    private String role;
    private String content;
    /** 用户消息可选关联的技能实例 */
    private Long contextInstanceId;

    /** 用户消息可选关联的知识库 Agent */
    private String contextAgentUniqueKey;

    /** 该用户消息是否开启新话题（手动点击或 30 分钟空闲自动触发） */
    private Boolean newTopic;
}
