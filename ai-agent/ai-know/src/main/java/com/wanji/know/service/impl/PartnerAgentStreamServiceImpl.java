package com.wanji.know.service.impl;

import cn.hutool.core.util.StrUtil;
import com.wanji.common.exception.ServiceException;
import com.wanji.know.domain.AiAgent;
import com.wanji.know.domain.AiChatSession;
import com.wanji.know.domain.AiPartnerChatMessage;
import com.wanji.know.dto.request.ChatRequest;
import com.wanji.know.dto.request.PartnerChatSendRequest;
import com.wanji.know.mapper.AiKnowledgeMapper;
import com.wanji.know.service.IAiAgentService;
import com.wanji.know.service.IAiChatService;
import com.wanji.know.service.IPartnerAgentStreamService;
import com.wanji.know.service.IPartnerChatService;
import com.wanji.know.util.AgentKnowledgeIdResolver;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import reactor.core.publisher.Flux;

import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
@Slf4j
public class PartnerAgentStreamServiceImpl implements IPartnerAgentStreamService {

    private final IAiChatService aiChatService;
    private final IAiAgentService aiAgentService;
    private final IPartnerChatService partnerChatService;
    private final AiKnowledgeMapper aiKnowledgeMapper;
    private final PartnerAgentChatBridgeService partnerAgentChatBridgeService;

    @Override
    public ChatRequest buildAgentChatRequest(PartnerChatSendRequest partnerReq, String username) {
        if (partnerReq == null || StrUtil.isBlank(partnerReq.getAgentUniqueKey())) {
            throw new ServiceException("agentUniqueKey 不能为空");
        }
        if (StrUtil.isBlank(partnerReq.getMessage())) {
            throw new ServiceException("message 不能为空");
        }
        String uk = partnerReq.getAgentUniqueKey().trim();
        AiAgent agent = findOpenAgent(uk);
        if (agent == null) {
            throw new ServiceException("智能体不存在或未发布");
        }

        Long bridgeSessionId = partnerAgentChatBridgeService.ensureBridgeSession(
                username, agent, partnerReq.getMessage().trim());

        ChatRequest req = new ChatRequest();
        req.setUniqueKey(uk);
        req.setMessage(partnerReq.getMessage().trim());
        req.setExternalUserKey("partner:" + username);
        req.setSessionId(bridgeSessionId);

        List<Long> knowIds = AgentKnowledgeIdResolver.resolveRetrievalLeafIds(aiKnowledgeMapper, agent);
        if (!knowIds.isEmpty()) {
            req.setSelectedKnowledgeIds(knowIds);
        } else if (StrUtil.isNotBlank(agent.getKnowIds())) {
            log.warn("伙伴 Agent 流式未解析到可检索知识库 agent={} knowIds={}", uk, agent.getKnowIds());
        }
        return req;
    }

    @Override
    public Flux<Map<String, String>> streamAgentChat(ChatRequest chatRequest) {
        return aiChatService.streamChatWithMetadata(chatRequest);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void finalizePartnerAssistantMessage(PartnerChatSendRequest partnerReq, String assistantContent,
            long elapsedMs, String username) {
        if (partnerReq == null || partnerReq.getSessionId() == null || partnerReq.getUserMessageId() == null) {
            throw new ServiceException("伙伴会话参数无效");
        }
        if (StrUtil.isBlank(assistantContent)) {
            assistantContent = "（无内容）";
        }
        AiPartnerChatMessage userMsg = partnerChatService.requireUserMessage(
                partnerReq.getUserMessageId(), partnerReq.getSessionId(), username);
        String quotePreview = SkillChatSendServiceImpl.buildQuotePreview(userMsg.getContent());
        partnerChatService.appendAssistantReply(
                partnerReq.getSessionId(),
                assistantContent.trim(),
                userMsg.getId(),
                quotePreview,
                elapsedMs,
                username);
    }

    @Override
    public void rememberBridgeSession(String username, String agentUniqueKey, Long bridgeSessionId) {
        partnerAgentChatBridgeService.storeAgentSessionId(username, agentUniqueKey, bridgeSessionId);
    }

    private AiAgent findOpenAgent(String uniqueKey) {
        List<AiAgent> list = aiAgentService.listPartnerOpenAgents();
        if (list == null || list.isEmpty()) {
            return null;
        }
        return list.stream()
                .filter(a -> uniqueKey.equals(a.getUniqueKey()))
                .findFirst()
                .orElse(null);
    }
}
