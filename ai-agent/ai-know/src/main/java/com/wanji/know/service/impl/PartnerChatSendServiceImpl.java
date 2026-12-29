package com.wanji.know.service.impl;

import cn.hutool.core.util.StrUtil;
import com.wanji.common.exception.ServiceException;
import com.wanji.know.domain.AiPartnerChatMessage;
import com.wanji.know.dto.partner.PartnerChatSendResponse;
import com.wanji.know.dto.request.PartnerChatSendRequest;
import com.wanji.know.dto.request.PartnerStreamRequest;
import com.wanji.know.service.IPartnerChatService;
import com.wanji.know.service.IPartnerChatSendService;
import com.wanji.know.service.ISkillStreamService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Objects;

@Service
@RequiredArgsConstructor
public class PartnerChatSendServiceImpl implements IPartnerChatSendService {

    private final ISkillStreamService skillStreamService;
    private final IPartnerChatService partnerChatService;
    private final PartnerAgentChatBridgeService partnerAgentChatBridgeService;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public PartnerChatSendResponse send(PartnerChatSendRequest request, String username) {
        if (request == null || request.getSessionId() == null) {
            throw new ServiceException("sessionId 不能为空");
        }
        if (request.getUserMessageId() == null) {
            throw new ServiceException("userMessageId 不能为空");
        }
        Long sessionId = request.getSessionId();
        AiPartnerChatMessage userMsg = partnerChatService.requireUserMessage(
                request.getUserMessageId(), sessionId, username);

        String modelText = StrUtil.isNotBlank(request.getMessage())
                ? request.getMessage().trim()
                : userMsg.getContent();
        if (StrUtil.isBlank(modelText)) {
            throw new ServiceException("发给模型的消息不能为空");
        }

        String agentUniqueKey = StrUtil.trimToNull(request.getAgentUniqueKey());
        if (agentUniqueKey == null && StrUtil.isNotBlank(userMsg.getContextAgentUniqueKey())) {
            agentUniqueKey = userMsg.getContextAgentUniqueKey().trim();
        }

        Long instanceId = request.getInstanceId();
        if (instanceId == null && userMsg.getContextInstanceId() != null) {
            instanceId = userMsg.getContextInstanceId();
        }
        if (StrUtil.isNotBlank(agentUniqueKey)) {
            instanceId = null;
        }

        String quotePreview = SkillChatSendServiceImpl.buildQuotePreview(userMsg.getContent());

        long started = System.currentTimeMillis();
        String assistantRaw = null;
        String upstreamError = null;
        try {
            if (StrUtil.isNotBlank(agentUniqueKey)) {
                assistantRaw = partnerAgentChatBridgeService.complete(username, agentUniqueKey, modelText);
            } else {
                PartnerStreamRequest streamReq = new PartnerStreamRequest();
                streamReq.setSessionId(sessionId);
                streamReq.setMessage(modelText);
                streamReq.setInstanceId(instanceId);
                streamReq.setAttachmentUrls(request.getAttachmentUrls());
                streamReq.setSessionReset(shouldResetSimpleClawSession(userMsg, sessionId, username));
                assistantRaw = skillStreamService.completePartnerChat(streamReq, username);
            }
        } catch (ServiceException e) {
            upstreamError = StrUtil.blankToDefault(e.getMessage(), "技能模型调用失败");
        }
        long elapsedMs = System.currentTimeMillis() - started;

        String assistantContent = buildAssistantContentForSend(assistantRaw, upstreamError);
        AiPartnerChatMessage assistant = partnerChatService.appendAssistantReply(
                sessionId,
                assistantContent,
                userMsg.getId(),
                quotePreview,
                elapsedMs,
                username);

        PartnerChatSendResponse resp = new PartnerChatSendResponse();
        resp.setSessionId(sessionId);
        resp.setAssistantMessage(assistant);
        resp.setReplyToMessageId(userMsg.getId());
        resp.setQuotePreview(quotePreview);
        resp.setElapsedMs(elapsedMs);
        return resp;
    }

    static String buildAssistantContentForSend(String assistantRaw, String upstreamError) {
        if (StrUtil.isNotBlank(assistantRaw)) {
            return assistantRaw.trim();
        }
        if (StrUtil.isNotBlank(upstreamError)) {
            return "⚠️ " + upstreamError.trim();
        }
        return "（无内容）";
    }

    /**
     * SimpleClaw server 会话重置：新话题、首条用户消息、清空后首条、切换技能/智能体上下文。
     */
    private boolean shouldResetSimpleClawSession(AiPartnerChatMessage userMsg, Long sessionId, String username) {
        if (userMsg == null) {
            return true;
        }
        if (userMsg.getNewTopic() != null && userMsg.getNewTopic() == 1) {
            return true;
        }
        AiPartnerChatMessage previousUser = findPreviousUserMessage(sessionId, userMsg.getId(), username);
        if (previousUser == null) {
            return true;
        }
        if (!Objects.equals(userMsg.getContextInstanceId(), previousUser.getContextInstanceId())) {
            return true;
        }
        String curAgent = StrUtil.trimToNull(userMsg.getContextAgentUniqueKey());
        String prevAgent = StrUtil.trimToNull(previousUser.getContextAgentUniqueKey());
        return !Objects.equals(
                curAgent != null ? curAgent.toLowerCase() : null,
                prevAgent != null ? prevAgent.toLowerCase() : null);
    }

    private AiPartnerChatMessage findPreviousUserMessage(Long sessionId, Long currentUserMessageId, String username) {
        List<AiPartnerChatMessage> chronological = partnerChatService.listMessages(sessionId, username);
        AiPartnerChatMessage previous = null;
        for (AiPartnerChatMessage row : chronological) {
            if (row == null || !"user".equalsIgnoreCase(row.getRole())) {
                continue;
            }
            if (Objects.equals(row.getId(), currentUserMessageId)) {
                return previous;
            }
            previous = row;
        }
        return previous;
    }
}
