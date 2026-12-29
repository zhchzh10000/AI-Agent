package com.wanji.know.service;

import com.wanji.know.domain.AiSkillChatMessage;
import com.wanji.know.domain.AiSkillChatSession;

import java.util.List;

/**
 * 技能「立即使用」会话与消息
 */
public interface IAiSkillChatService {

    List<AiSkillChatSession> listSessions(Long skillId, String username);

    AiSkillChatSession createSession(Long skillId, String title, String username);

    void updateSessionTitle(Long sessionId, String title, String username);

    void deleteSession(Long sessionId, String username);

    List<AiSkillChatMessage> listMessages(Long sessionId, String username);

    /**
     * 技能流式模型拼上下文：校验会话属于指定技能与用户，返回该会话消息（升序），不加载技能包文件。
     */
    List<AiSkillChatMessage> listMessagesForSkillStream(Long skillId, Long sessionId, String username);

    AiSkillChatMessage appendMessage(Long sessionId, String role, String content, String username);

    AiSkillChatMessage requireUserMessage(Long messageId, Long sessionId, String username);

    AiSkillChatMessage appendAssistantReply(Long sessionId, String content, Long replyToMessageId,
            String quotePreview, Long elapsedMs, String username);

    void deleteMessage(Long messageId, String username);

    /** 对外已发布技能：已登录用户可用，不校验 know:skill:use */
    List<AiSkillChatSession> listSessionsForPublished(Long skillId, String username);

    AiSkillChatSession createSessionForPublished(Long skillId, String title, String username);

    void updateSessionTitleForPublished(Long sessionId, String title, String username);

    void deleteSessionForPublished(Long sessionId, String username);

    List<AiSkillChatMessage> listMessagesForPublished(Long sessionId, String username);

    AiSkillChatMessage appendMessageForPublished(Long sessionId, String role, String content, String username);

    void deleteMessageForPublished(Long messageId, String username);

    AiSkillChatMessage appendAssistantReplyForPublished(Long sessionId, String content, Long replyToMessageId,
            String quotePreview, Long elapsedMs, String username);
}
