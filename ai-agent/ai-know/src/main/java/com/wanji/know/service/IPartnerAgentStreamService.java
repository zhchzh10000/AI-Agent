package com.wanji.know.service;

import com.wanji.know.dto.request.ChatRequest;
import com.wanji.know.dto.request.PartnerChatSendRequest;
import reactor.core.publisher.Flux;

import java.util.Map;

/**
 * 智能伙伴首页 — 知识库 Agent 流式对话（内调 /know/chat/stream 管道）
 */
public interface IPartnerAgentStreamService {

    ChatRequest buildAgentChatRequest(PartnerChatSendRequest partnerReq, String username);

    Flux<Map<String, String>> streamAgentChat(ChatRequest chatRequest);

    /**
     * 流式结束后将助手回复写入伙伴消息表
     */
    void finalizePartnerAssistantMessage(PartnerChatSendRequest partnerReq, String assistantContent,
            long elapsedMs, String username);

    void rememberBridgeSession(String username, String agentUniqueKey, Long bridgeSessionId);
}
