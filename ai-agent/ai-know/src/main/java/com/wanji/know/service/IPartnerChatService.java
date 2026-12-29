package com.wanji.know.service;

import com.wanji.know.domain.AiPartnerChatMessage;
import com.wanji.know.domain.AiPartnerChatSession;
import com.wanji.know.dto.partner.PartnerChatThreadVo;

import java.util.List;

public interface IPartnerChatService {

    AiPartnerChatSession getOrCreateMainThread(String username);

    PartnerChatThreadVo loadMainThread(String username);

    List<AiPartnerChatMessage> listMessages(Long sessionId, String username);

    List<AiPartnerChatMessage> listMessagesForStream(Long sessionId, String username);

    AiPartnerChatMessage appendMessage(Long sessionId, String role, String content, Long contextInstanceId,
            String contextAgentUniqueKey, Boolean newTopic, String username);

    AiPartnerChatMessage requireUserMessage(Long messageId, Long sessionId, String username);

    AiPartnerChatMessage appendAssistantReply(Long sessionId, String content, Long replyToMessageId,
            String quotePreview, Long elapsedMs, String username);

    void deleteMessage(Long messageId, String username);

    void clearThreadMessages(Long sessionId, String username);
}
