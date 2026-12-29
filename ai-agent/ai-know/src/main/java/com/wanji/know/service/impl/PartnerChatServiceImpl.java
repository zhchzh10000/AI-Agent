package com.wanji.know.service.impl;

import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.wanji.common.exception.ServiceException;
import com.wanji.common.utils.DateUtils;
import com.wanji.common.utils.SecurityUtils;
import com.wanji.know.domain.AiPartnerChatMessage;
import com.wanji.know.domain.AiPartnerChatSession;
import com.wanji.know.dto.partner.PartnerChatThreadVo;
import com.wanji.know.mapper.AiPartnerChatMessageMapper;
import com.wanji.know.mapper.AiPartnerChatSessionMapper;
import com.wanji.know.service.IPartnerChatService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collections;
import java.util.List;

@Service
@RequiredArgsConstructor
public class PartnerChatServiceImpl implements IPartnerChatService {

    /** 每用户唯一主线，对标 Aily 单 Session 连续对话 */
    public static final String MAIN_THREAD_SESSION_KEY = "thread_main";

    private final AiPartnerChatSessionMapper sessionMapper;
    private final AiPartnerChatMessageMapper messageMapper;

    private AiPartnerChatSession requireOwnedSession(Long sessionId, String username) {
        AiPartnerChatSession s = sessionMapper.selectById(sessionId);
        if (s == null) {
            throw new ServiceException("对话主线不存在");
        }
        if (s.getDeleted() != null && s.getDeleted() > 0) {
            throw new ServiceException("对话主线已删除");
        }
        if (!username.equals(s.getUserKey())) {
            throw new ServiceException("无权访问该对话");
        }
        return s;
    }

    private int nextMessageOrder(Long sessionId) {
        AiPartnerChatMessage last = messageMapper.selectOne(
                new LambdaQueryWrapper<AiPartnerChatMessage>()
                        .eq(AiPartnerChatMessage::getSessionId, sessionId)
                        .orderByDesc(AiPartnerChatMessage::getMessageOrder)
                        .last("LIMIT 1"));
        return last == null ? 1 : last.getMessageOrder() + 1;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AiPartnerChatSession getOrCreateMainThread(String username) {
        AiPartnerChatSession main = sessionMapper.selectOne(
                new LambdaQueryWrapper<AiPartnerChatSession>()
                        .eq(AiPartnerChatSession::getUserKey, username)
                        .eq(AiPartnerChatSession::getSessionKey, MAIN_THREAD_SESSION_KEY)
                        .and(w -> w.isNull(AiPartnerChatSession::getDeleted).or().eq(AiPartnerChatSession::getDeleted, 0L))
                        .last("LIMIT 1"));
        if (main != null) {
            return main;
        }
        List<AiPartnerChatSession> legacy = sessionMapper.selectList(
                new LambdaQueryWrapper<AiPartnerChatSession>()
                        .eq(AiPartnerChatSession::getUserKey, username)
                        .and(w -> w.isNull(AiPartnerChatSession::getDeleted).or().eq(AiPartnerChatSession::getDeleted, 0L))
                        .orderByDesc(AiPartnerChatSession::getUpdateTime)
                        .last("LIMIT 1"));
        if (!legacy.isEmpty()) {
            AiPartnerChatSession adopt = legacy.get(0);
            adopt.setSessionKey(MAIN_THREAD_SESSION_KEY);
            adopt.setTitle("智能伙伴");
            adopt.setUpdateTime(DateUtils.getNowDate());
            sessionMapper.updateById(adopt);
            return adopt;
        }
        AiPartnerChatSession s = new AiPartnerChatSession();
        s.setTitle("智能伙伴");
        s.setSessionKey(MAIN_THREAD_SESSION_KEY);
        s.setUserKey(username);
        s.setDeleted(0L);
        s.setCreateTime(DateUtils.getNowDate());
        s.setCreateBy(username);
        s.setUpdateTime(s.getCreateTime());
        sessionMapper.insert(s);
        return s;
    }

    @Override
    public PartnerChatThreadVo loadMainThread(String username) {
        AiPartnerChatSession thread = getOrCreateMainThread(username);
        PartnerChatThreadVo vo = new PartnerChatThreadVo();
        vo.setThreadId(thread.getId());
        vo.setMessages(listMessages(thread.getId(), username));
        return vo;
    }

    @Override
    public List<AiPartnerChatMessage> listMessages(Long sessionId, String username) {
        requireOwnedSession(sessionId, username);
        return messageMapper.selectList(
                new LambdaQueryWrapper<AiPartnerChatMessage>()
                        .eq(AiPartnerChatMessage::getSessionId, sessionId)
                        .orderByAsc(AiPartnerChatMessage::getMessageOrder));
    }

    @Override
    public List<AiPartnerChatMessage> listMessagesForStream(Long sessionId, String username) {
        requireOwnedSession(sessionId, username);
        List<AiPartnerChatMessage> newest = messageMapper.selectList(
                new LambdaQueryWrapper<AiPartnerChatMessage>()
                        .eq(AiPartnerChatMessage::getSessionId, sessionId)
                        .orderByDesc(AiPartnerChatMessage::getMessageOrder)
                        .last("LIMIT 50"));
        Collections.reverse(newest);
        return newest;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AiPartnerChatMessage appendMessage(Long sessionId, String role, String content, Long contextInstanceId,
            String contextAgentUniqueKey, Boolean newTopic, String username) {
        String r = StrUtil.trim(role);
        if (!"user".equalsIgnoreCase(r) && !"assistant".equalsIgnoreCase(r) && !"system".equalsIgnoreCase(r)) {
            throw new ServiceException("非法消息角色");
        }
        if (StrUtil.isBlank(content)) {
            throw new ServiceException("消息内容不能为空");
        }
        requireOwnedSession(sessionId, username);
        AiPartnerChatMessage m = new AiPartnerChatMessage();
        m.setSessionId(sessionId);
        m.setRole(r.toLowerCase());
        m.setContent(content);
        m.setMessageOrder(nextMessageOrder(sessionId));
        m.setNewTopic(0);
        if ("user".equalsIgnoreCase(r)) {
            if (contextInstanceId != null) {
                m.setContextInstanceId(contextInstanceId);
            }
            if (StrUtil.isNotBlank(contextAgentUniqueKey)) {
                m.setContextAgentUniqueKey(contextAgentUniqueKey.trim());
            }
            if (Boolean.TRUE.equals(newTopic)) {
                m.setNewTopic(1);
            }
        }
        m.setCreateTime(DateUtils.getNowDate());
        m.setCreateBy(username);
        m.setUpdateTime(m.getCreateTime());
        messageMapper.insert(m);
        touchSession(sessionId, username);
        return m;
    }

    @Override
    public AiPartnerChatMessage requireUserMessage(Long messageId, Long sessionId, String username) {
        if (messageId == null || sessionId == null) {
            throw new ServiceException("消息或会话参数无效");
        }
        AiPartnerChatMessage m = messageMapper.selectById(messageId);
        if (m == null) {
            throw new ServiceException("用户消息不存在");
        }
        if (!sessionId.equals(m.getSessionId())) {
            throw new ServiceException("消息不属于当前对话");
        }
        if (!"user".equalsIgnoreCase(m.getRole())) {
            throw new ServiceException("仅支持对用户消息生成回复");
        }
        requireOwnedSession(sessionId, username);
        return m;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AiPartnerChatMessage appendAssistantReply(Long sessionId, String content, Long replyToMessageId,
            String quotePreview, Long elapsedMs, String username) {
        if (StrUtil.isBlank(content)) {
            throw new ServiceException("消息内容不能为空");
        }
        requireOwnedSession(sessionId, username);
        if (replyToMessageId != null) {
            requireUserMessage(replyToMessageId, sessionId, username);
        }
        AiPartnerChatMessage m = new AiPartnerChatMessage();
        m.setSessionId(sessionId);
        m.setRole("assistant");
        m.setContent(content);
        m.setMessageOrder(nextMessageOrder(sessionId));
        m.setReplyToMessageId(replyToMessageId);
        m.setQuotePreview(StrUtil.blankToDefault(quotePreview, null));
        m.setElapsedMs(elapsedMs);
        m.setCreateTime(DateUtils.getNowDate());
        m.setCreateBy(username);
        m.setUpdateTime(m.getCreateTime());
        messageMapper.insert(m);
        touchSession(sessionId, username);
        return m;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteMessage(Long messageId, String username) {
        if (messageId == null) {
            throw new ServiceException("消息 id 无效");
        }
        AiPartnerChatMessage m = messageMapper.selectById(messageId);
        if (m == null) {
            throw new ServiceException("消息不存在");
        }
        requireOwnedSession(m.getSessionId(), username);
        if ("user".equalsIgnoreCase(m.getRole())) {
            messageMapper.delete(
                    new LambdaQueryWrapper<AiPartnerChatMessage>()
                            .eq(AiPartnerChatMessage::getSessionId, m.getSessionId())
                            .eq(AiPartnerChatMessage::getReplyToMessageId, messageId));
        }
        messageMapper.deleteById(messageId);
        touchSession(m.getSessionId(), username);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void clearThreadMessages(Long sessionId, String username) {
        requireOwnedSession(sessionId, username);
        messageMapper.delete(
                new LambdaQueryWrapper<AiPartnerChatMessage>()
                        .eq(AiPartnerChatMessage::getSessionId, sessionId));
        touchSession(sessionId, username);
    }

    private void touchSession(Long sessionId, String username) {
        String updater;
        try {
            updater = SecurityUtils.getUsername();
        } catch (Exception e) {
            updater = username;
        }
        AiPartnerChatSession patch = new AiPartnerChatSession();
        patch.setId(sessionId);
        patch.setUpdateTime(DateUtils.getNowDate());
        patch.setUpdateBy(updater);
        sessionMapper.updateById(patch);
    }
}
