package com.wanji.know.service.impl;

import cn.hutool.core.util.IdUtil;
import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.wanji.common.exception.ServiceException;
import com.wanji.common.utils.DateUtils;
import com.wanji.common.utils.SecurityUtils;
import com.wanji.know.domain.AiSkillChatMessage;
import com.wanji.know.domain.AiSkillChatSession;
import com.wanji.know.mapper.AiSkillChatMessageMapper;
import com.wanji.know.mapper.AiSkillChatSessionMapper;
import com.wanji.know.service.IAiSkillChatService;
import com.wanji.know.service.IAiSkillInstanceService;
import com.wanji.know.service.IAiSkillService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collections;
import java.util.List;

@Service
@RequiredArgsConstructor
public class AiSkillChatServiceImpl implements IAiSkillChatService {

    private final IAiSkillService aiSkillService;
    private final IAiSkillInstanceService aiSkillInstanceService;
    private final AiSkillChatSessionMapper sessionMapper;
    private final AiSkillChatMessageMapper messageMapper;

    private void assertSkillUsable(Long skillId, String username) {
        aiSkillService.getDetailWithFiles(skillId, username);
    }

    private void assertPublishedSkillUsable(Long skillId) {
        aiSkillService.requirePublishedSkill(skillId);
    }

    private AiSkillChatSession requireOwnedSession(Long sessionId, String username) {
        AiSkillChatSession s = sessionMapper.selectById(sessionId);
        if (s == null) {
            throw new ServiceException("会话不存在");
        }
        if (s.getDeleted() != null && s.getDeleted() > 0) {
            throw new ServiceException("会话已删除");
        }
        if (!username.equals(s.getUserKey())) {
            throw new ServiceException("无权访问该会话");
        }
        return s;
    }

    private int nextMessageOrder(Long sessionId) {
        AiSkillChatMessage last = messageMapper.selectOne(
                new LambdaQueryWrapper<AiSkillChatMessage>()
                        .eq(AiSkillChatMessage::getSessionId, sessionId)
                        .orderByDesc(AiSkillChatMessage::getMessageOrder)
                        .last("LIMIT 1"));
        return last == null ? 1 : last.getMessageOrder() + 1;
    }

    @Override
    public List<AiSkillChatSession> listSessions(Long skillId, String username) {
        assertSkillUsable(skillId, username);
        List<AiSkillChatSession> list = sessionMapper.selectList(
                new LambdaQueryWrapper<AiSkillChatSession>()
                        .eq(AiSkillChatSession::getSkillId, skillId)
                        .eq(AiSkillChatSession::getUserKey, username)
                        .and(w -> w.isNull(AiSkillChatSession::getDeleted).or().eq(AiSkillChatSession::getDeleted, 0L))
                        .orderByDesc(AiSkillChatSession::getCreateTime));
        for (AiSkillChatSession s : list) {
            Long c = messageMapper.selectCount(
                    new LambdaQueryWrapper<AiSkillChatMessage>().eq(AiSkillChatMessage::getSessionId, s.getId()));
            s.setMessageCount(c != null ? c.intValue() : 0);
        }
        return list;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AiSkillChatSession createSession(Long skillId, String title, String username) {
        assertSkillUsable(skillId, username);
        Long instanceId = aiSkillInstanceService.resolveInstanceIdForChat(skillId, username);
        AiSkillChatSession s = new AiSkillChatSession();
        s.setSkillId(skillId);
        s.setInstanceId(instanceId);
        s.setTitle(StrUtil.isNotBlank(title) ? title.trim() : "新会话");
        s.setSessionKey(IdUtil.fastSimpleUUID());
        s.setUserKey(username);
        s.setDeleted(0L);
        s.setCreateTime(DateUtils.getNowDate());
        s.setCreateBy(username);
        s.setUpdateTime(s.getCreateTime());
        sessionMapper.insert(s);
        s.setMessageCount(0);
        return s;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void updateSessionTitle(Long sessionId, String title, String username) {
        if (StrUtil.isBlank(title)) {
            throw new ServiceException("标题不能为空");
        }
        AiSkillChatSession chk = requireOwnedSession(sessionId, username);
        assertSkillUsable(chk.getSkillId(), username);
        String updater;
        try {
            updater = SecurityUtils.getUsername();
        } catch (Exception e) {
            updater = username;
        }
        LambdaUpdateWrapper<AiSkillChatSession> uwr = new LambdaUpdateWrapper<AiSkillChatSession>()
                .eq(AiSkillChatSession::getId, sessionId)
                .set(AiSkillChatSession::getTitle, title.trim())
                .set(AiSkillChatSession::getUpdateTime, DateUtils.getNowDate())
                .set(AiSkillChatSession::getUpdateBy, updater);
        sessionMapper.update(null, uwr);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteSession(Long sessionId, String username) {
        AiSkillChatSession existed = requireOwnedSession(sessionId, username);
        assertSkillUsable(existed.getSkillId(), username);
        String updater;
        try {
            updater = SecurityUtils.getUsername();
        } catch (Exception e) {
            updater = username;
        }
        LambdaUpdateWrapper<AiSkillChatSession> uwr = new LambdaUpdateWrapper<AiSkillChatSession>()
                .eq(AiSkillChatSession::getId, sessionId)
                .set(AiSkillChatSession::getDeleted, System.currentTimeMillis())
                .set(AiSkillChatSession::getUpdateTime, DateUtils.getNowDate())
                .set(AiSkillChatSession::getUpdateBy, updater);
        sessionMapper.update(null, uwr);
    }

    @Override
    public List<AiSkillChatMessage> listMessages(Long sessionId, String username) {
        AiSkillChatSession s = requireOwnedSession(sessionId, username);
        assertSkillUsable(s.getSkillId(), username);
        return messageMapper.selectList(
                new LambdaQueryWrapper<AiSkillChatMessage>()
                        .eq(AiSkillChatMessage::getSessionId, sessionId)
                        .orderByAsc(AiSkillChatMessage::getMessageOrder));
    }

    @Override
    public List<AiSkillChatMessage> listMessagesForSkillStream(Long skillId, Long sessionId, String username) {
        AiSkillChatSession s = requireOwnedSession(sessionId, username);
        aiSkillService.getDetailForSkillStream(skillId, username);
        if (!java.util.Objects.equals(skillId, s.getSkillId())) {
            throw new ServiceException("会话不属于当前技能");
        }
        List<AiSkillChatMessage> newest = messageMapper.selectList(
                new LambdaQueryWrapper<AiSkillChatMessage>()
                        .eq(AiSkillChatMessage::getSessionId, sessionId)
                        .orderByDesc(AiSkillChatMessage::getMessageOrder)
                        .last("LIMIT 50"));
        Collections.reverse(newest);
        return newest;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AiSkillChatMessage appendMessage(Long sessionId, String role, String content, String username) {
        String r = StrUtil.trim(role);
        if (!"user".equalsIgnoreCase(r) && !"assistant".equalsIgnoreCase(r) && !"system".equalsIgnoreCase(r)) {
            throw new ServiceException("非法消息角色");
        }
        if (StrUtil.isBlank(content)) {
            throw new ServiceException("消息内容不能为空");
        }
        AiSkillChatSession s = requireOwnedSession(sessionId, username);
        assertSkillUsable(s.getSkillId(), username);
        AiSkillChatMessage m = new AiSkillChatMessage();
        m.setSessionId(sessionId);
        m.setRole(r.toLowerCase());
        m.setContent(content);
        m.setMessageOrder(nextMessageOrder(sessionId));
        m.setCreateTime(DateUtils.getNowDate());
        m.setCreateBy(username);
        m.setUpdateTime(m.getCreateTime());
        messageMapper.insert(m);
        return m;
    }

    @Override
    public AiSkillChatMessage requireUserMessage(Long messageId, Long sessionId, String username) {
        if (messageId == null || sessionId == null) {
            throw new ServiceException("消息或会话参数无效");
        }
        AiSkillChatMessage m = messageMapper.selectById(messageId);
        if (m == null) {
            throw new ServiceException("用户消息不存在");
        }
        if (!sessionId.equals(m.getSessionId())) {
            throw new ServiceException("消息不属于当前会话");
        }
        if (!"user".equalsIgnoreCase(m.getRole())) {
            throw new ServiceException("仅支持对用户消息生成回复");
        }
        requireOwnedSession(sessionId, username);
        return m;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AiSkillChatMessage appendAssistantReply(Long sessionId, String content, Long replyToMessageId,
            String quotePreview, Long elapsedMs, String username) {
        if (StrUtil.isBlank(content)) {
            throw new ServiceException("消息内容不能为空");
        }
        AiSkillChatSession s = requireOwnedSession(sessionId, username);
        assertSkillUsable(s.getSkillId(), username);
        if (replyToMessageId != null) {
            requireUserMessage(replyToMessageId, sessionId, username);
        }
        AiSkillChatMessage m = new AiSkillChatMessage();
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
        return m;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteMessage(Long messageId, String username) {
        AiSkillChatMessage m = messageMapper.selectById(messageId);
        if (m == null) {
            throw new ServiceException("消息不存在");
        }
        AiSkillChatSession s = requireOwnedSession(m.getSessionId(), username);
        assertSkillUsable(s.getSkillId(), username);
        messageMapper.deleteById(messageId);
    }

    @Override
    public List<AiSkillChatSession> listSessionsForPublished(Long skillId, String username) {
        assertPublishedSkillUsable(skillId);
        List<AiSkillChatSession> list = sessionMapper.selectList(
                new LambdaQueryWrapper<AiSkillChatSession>()
                        .eq(AiSkillChatSession::getSkillId, skillId)
                        .eq(AiSkillChatSession::getUserKey, username)
                        .and(w -> w.isNull(AiSkillChatSession::getDeleted).or().eq(AiSkillChatSession::getDeleted, 0L))
                        .orderByDesc(AiSkillChatSession::getCreateTime));
        for (AiSkillChatSession s : list) {
            Long c = messageMapper.selectCount(
                    new LambdaQueryWrapper<AiSkillChatMessage>().eq(AiSkillChatMessage::getSessionId, s.getId()));
            s.setMessageCount(c != null ? c.intValue() : 0);
        }
        return list;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AiSkillChatSession createSessionForPublished(Long skillId, String title, String username) {
        assertPublishedSkillUsable(skillId);
        AiSkillChatSession s = new AiSkillChatSession();
        s.setSkillId(skillId);
        s.setTitle(StrUtil.isNotBlank(title) ? title.trim() : "新会话");
        s.setSessionKey(IdUtil.fastSimpleUUID());
        s.setUserKey(username);
        s.setDeleted(0L);
        s.setCreateTime(DateUtils.getNowDate());
        s.setCreateBy(username);
        s.setUpdateTime(s.getCreateTime());
        sessionMapper.insert(s);
        s.setMessageCount(0);
        return s;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void updateSessionTitleForPublished(Long sessionId, String title, String username) {
        if (StrUtil.isBlank(title)) {
            throw new ServiceException("标题不能为空");
        }
        AiSkillChatSession chk = requireOwnedSession(sessionId, username);
        assertPublishedSkillUsable(chk.getSkillId());
        String updater;
        try {
            updater = SecurityUtils.getUsername();
        } catch (Exception e) {
            updater = username;
        }
        LambdaUpdateWrapper<AiSkillChatSession> uwr = new LambdaUpdateWrapper<AiSkillChatSession>()
                .eq(AiSkillChatSession::getId, sessionId)
                .set(AiSkillChatSession::getTitle, title.trim())
                .set(AiSkillChatSession::getUpdateTime, DateUtils.getNowDate())
                .set(AiSkillChatSession::getUpdateBy, updater);
        sessionMapper.update(null, uwr);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteSessionForPublished(Long sessionId, String username) {
        AiSkillChatSession existed = requireOwnedSession(sessionId, username);
        assertPublishedSkillUsable(existed.getSkillId());
        String updater;
        try {
            updater = SecurityUtils.getUsername();
        } catch (Exception e) {
            updater = username;
        }
        LambdaUpdateWrapper<AiSkillChatSession> uwr = new LambdaUpdateWrapper<AiSkillChatSession>()
                .eq(AiSkillChatSession::getId, sessionId)
                .set(AiSkillChatSession::getDeleted, System.currentTimeMillis())
                .set(AiSkillChatSession::getUpdateTime, DateUtils.getNowDate())
                .set(AiSkillChatSession::getUpdateBy, updater);
        sessionMapper.update(null, uwr);
    }

    @Override
    public List<AiSkillChatMessage> listMessagesForPublished(Long sessionId, String username) {
        AiSkillChatSession s = requireOwnedSession(sessionId, username);
        assertPublishedSkillUsable(s.getSkillId());
        return messageMapper.selectList(
                new LambdaQueryWrapper<AiSkillChatMessage>()
                        .eq(AiSkillChatMessage::getSessionId, sessionId)
                        .orderByAsc(AiSkillChatMessage::getMessageOrder));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AiSkillChatMessage appendMessageForPublished(Long sessionId, String role, String content, String username) {
        String r = StrUtil.trim(role);
        if (!"user".equalsIgnoreCase(r) && !"assistant".equalsIgnoreCase(r) && !"system".equalsIgnoreCase(r)) {
            throw new ServiceException("非法消息角色");
        }
        if (StrUtil.isBlank(content)) {
            throw new ServiceException("消息内容不能为空");
        }
        AiSkillChatSession s = requireOwnedSession(sessionId, username);
        assertPublishedSkillUsable(s.getSkillId());
        AiSkillChatMessage m = new AiSkillChatMessage();
        m.setSessionId(sessionId);
        m.setRole(r.toLowerCase());
        m.setContent(content);
        m.setMessageOrder(nextMessageOrder(sessionId));
        m.setCreateTime(DateUtils.getNowDate());
        m.setCreateBy(username);
        m.setUpdateTime(m.getCreateTime());
        messageMapper.insert(m);
        return m;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteMessageForPublished(Long messageId, String username) {
        AiSkillChatMessage m = messageMapper.selectById(messageId);
        if (m == null) {
            throw new ServiceException("消息不存在");
        }
        AiSkillChatSession s = requireOwnedSession(m.getSessionId(), username);
        assertPublishedSkillUsable(s.getSkillId());
        messageMapper.deleteById(messageId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AiSkillChatMessage appendAssistantReplyForPublished(Long sessionId, String content, Long replyToMessageId,
            String quotePreview, Long elapsedMs, String username) {
        if (StrUtil.isBlank(content)) {
            throw new ServiceException("消息内容不能为空");
        }
        AiSkillChatSession s = requireOwnedSession(sessionId, username);
        assertPublishedSkillUsable(s.getSkillId());
        if (replyToMessageId != null) {
            requireUserMessage(replyToMessageId, sessionId, username);
        }
        AiSkillChatMessage m = new AiSkillChatMessage();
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
        return m;
    }
}
