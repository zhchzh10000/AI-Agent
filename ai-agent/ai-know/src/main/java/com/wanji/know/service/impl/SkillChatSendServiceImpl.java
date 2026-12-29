package com.wanji.know.service.impl;

import cn.hutool.core.util.StrUtil;
import com.wanji.common.exception.ServiceException;
import com.wanji.know.domain.AiSkillChatMessage;
import com.wanji.know.dto.request.SkillChatSendRequest;
import com.wanji.know.dto.request.SkillStreamRequest;
import com.wanji.know.dto.skill.SkillChatSendResponse;
import com.wanji.know.service.IAiSkillChatService;
import com.wanji.know.service.IAiSkillService;
import com.wanji.know.service.IAiSkillInstanceService;
import com.wanji.know.service.ISkillChatSendService;
import com.wanji.know.service.ISkillStreamService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
public class SkillChatSendServiceImpl implements ISkillChatSendService {

    private static final Pattern ATTACHMENT_MARKER = Pattern.compile("\n<<<skill-chat-attachments>>>[\\s\\S]*$");

    private final ISkillStreamService skillStreamService;
    private final IAiSkillChatService aiSkillChatService;
    private final IAiSkillService aiSkillService;
    private final IAiSkillInstanceService aiSkillInstanceService;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SkillChatSendResponse send(SkillChatSendRequest request, String username) {
        if (request == null || request.getSessionId() == null) {
            throw new ServiceException("sessionId 不能为空");
        }
        if (request.getUserMessageId() == null) {
            throw new ServiceException("userMessageId 不能为空");
        }
        Long skillId = request.getSkillId();
        Long instanceId = request.getInstanceId();
        if (instanceId != null) {
            skillId = aiSkillInstanceService.requireOwnedInstance(instanceId, username).getCatalogSkillId();
        } else if (skillId == null) {
            throw new ServiceException("skillId 或 instanceId 不能为空");
        }
        Long sessionId = request.getSessionId();
        aiSkillService.getDetailForSkillStream(skillId, username);

        AiSkillChatMessage userMsg = aiSkillChatService.requireUserMessage(
                request.getUserMessageId(), sessionId, username);

        String modelText = StrUtil.isNotBlank(request.getMessage())
                ? request.getMessage().trim()
                : userMsg.getContent();
        if (StrUtil.isBlank(modelText)) {
            throw new ServiceException("发给模型的消息不能为空");
        }

        String quotePreview = buildQuotePreview(userMsg.getContent());

        SkillStreamRequest streamReq = new SkillStreamRequest();
        streamReq.setSessionId(sessionId);
        streamReq.setMessage(modelText);
        streamReq.setAttachmentUrls(request.getAttachmentUrls());
        streamReq.setRefineSkill(request.getRefineSkill());
        streamReq.setInstanceId(instanceId != null ? instanceId
                : aiSkillInstanceService.resolveInstanceIdForChat(skillId, username));
        streamReq.setSessionReset(shouldResetSimpleClawSession(userMsg, sessionId, username, false));

        long started = System.currentTimeMillis();
        String assistantRaw = null;
        String upstreamError = null;
        try {
            assistantRaw = skillStreamService.completeSkillChat(skillId, streamReq, username);
        } catch (ServiceException e) {
            upstreamError = StrUtil.blankToDefault(e.getMessage(), "技能模型调用失败");
        }
        long elapsedMs = System.currentTimeMillis() - started;

        String assistantContent = PartnerChatSendServiceImpl.buildAssistantContentForSend(assistantRaw, upstreamError);
        AiSkillChatMessage assistant = aiSkillChatService.appendAssistantReply(
                sessionId,
                assistantContent,
                userMsg.getId(),
                quotePreview,
                elapsedMs,
                username);

        SkillChatSendResponse resp = new SkillChatSendResponse();
        resp.setAssistantMessage(assistant);
        resp.setReplyToMessageId(userMsg.getId());
        resp.setQuotePreview(quotePreview);
        resp.setElapsedMs(elapsedMs);
        return resp;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SkillChatSendResponse sendForPublished(SkillChatSendRequest request, String username) {
        if (request == null || request.getSkillId() == null) {
            throw new ServiceException("skillId 不能为空");
        }
        Long skillId = request.getSkillId();
        aiSkillService.requirePublishedSkill(skillId);

        Long sessionId = request.getSessionId();
        if (sessionId == null) {
            String title = StrUtil.isNotBlank(request.getMessage())
                    ? buildSessionTitle(request.getMessage().trim())
                    : "新会话";
            sessionId = aiSkillChatService.createSessionForPublished(skillId, title, username).getId();
            request.setSessionId(sessionId);
        }

        AiSkillChatMessage userMsg;
        if (request.getUserMessageId() != null) {
            userMsg = aiSkillChatService.requireUserMessage(
                    request.getUserMessageId(), sessionId, username);
        } else {
            String userContent = StrUtil.isNotBlank(request.getMessage()) ? request.getMessage().trim() : null;
            if (StrUtil.isBlank(userContent)) {
                throw new ServiceException("message 不能为空");
            }
            userMsg = aiSkillChatService.appendMessageForPublished(sessionId, "user", userContent, username);
            request.setUserMessageId(userMsg.getId());
        }

        String modelText = StrUtil.isNotBlank(request.getMessage())
                ? request.getMessage().trim()
                : userMsg.getContent();
        if (StrUtil.isBlank(modelText)) {
            throw new ServiceException("发给模型的消息不能为空");
        }

        String quotePreview = buildQuotePreview(userMsg.getContent());

        SkillStreamRequest streamReq = new SkillStreamRequest();
        streamReq.setSessionId(sessionId);
        streamReq.setMessage(modelText);
        streamReq.setAttachmentUrls(request.getAttachmentUrls());
        streamReq.setRefineSkill(request.getRefineSkill());
        streamReq.setSessionReset(shouldResetSimpleClawSession(userMsg, sessionId, username, true));

        long started = System.currentTimeMillis();
        String assistantRaw = null;
        String upstreamError = null;
        try {
            assistantRaw = skillStreamService.completeSkillChatForPublished(skillId, streamReq, username);
        } catch (ServiceException e) {
            upstreamError = StrUtil.blankToDefault(e.getMessage(), "技能模型调用失败");
        }
        long elapsedMs = System.currentTimeMillis() - started;

        String assistantContent = PartnerChatSendServiceImpl.buildAssistantContentForSend(assistantRaw, upstreamError);
        AiSkillChatMessage assistant = aiSkillChatService.appendAssistantReplyForPublished(
                sessionId,
                assistantContent,
                userMsg.getId(),
                quotePreview,
                elapsedMs,
                username);

        SkillChatSendResponse resp = new SkillChatSendResponse();
        resp.setSessionId(sessionId);
        resp.setAssistantMessage(assistant);
        resp.setReplyToMessageId(userMsg.getId());
        resp.setQuotePreview(quotePreview);
        resp.setElapsedMs(elapsedMs);
        return resp;
    }

    private static String buildSessionTitle(String message) {
        String t = message.replaceAll("\\s+", " ").trim();
        if (t.length() <= 20) {
            return t;
        }
        return t.substring(0, 20) + "…";
    }

    static String buildQuotePreview(String storedUserContent) {
        if (StrUtil.isBlank(storedUserContent)) {
            return "（无文字）";
        }
        String visible = ATTACHMENT_MARKER.matcher(storedUserContent).replaceAll("").trim();
        if (StrUtil.isBlank(visible)) {
            return "（附带文件）";
        }
        visible = visible.replaceAll("\\s+", " ");
        if (visible.length() <= 48) {
            return visible;
        }
        return visible.substring(0, 48) + "…";
    }

    /** 会话内首条 user 消息（含新建/清空后首条）需 Reset SimpleClaw 侧历史。 */
    private boolean shouldResetSimpleClawSession(AiSkillChatMessage userMsg, Long sessionId, String username,
            boolean published) {
        return findPreviousUserMessage(sessionId, userMsg.getId(), username, published) == null;
    }

    private AiSkillChatMessage findPreviousUserMessage(Long sessionId, Long currentUserMessageId, String username,
            boolean published) {
        List<AiSkillChatMessage> chronological = published
                ? aiSkillChatService.listMessagesForPublished(sessionId, username)
                : aiSkillChatService.listMessages(sessionId, username);
        AiSkillChatMessage previous = null;
        for (AiSkillChatMessage row : chronological) {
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
