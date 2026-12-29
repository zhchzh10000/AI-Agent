package com.wanji.know.agent.workbench;

import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.wanji.common.exception.ServiceException;
import com.wanji.know.chat.ContextUsage;
import com.wanji.know.constant.AgentType;
import com.wanji.know.domain.AiAgent;
import com.wanji.know.domain.AiAgentRun;
import com.wanji.know.domain.AiAgentRunStep;
import com.wanji.know.domain.AiChatMessage;
import com.wanji.know.domain.AiChatSession;
import com.wanji.know.dto.response.DocumentReference;
import com.wanji.know.exception.GeneralAgentException;
import com.wanji.know.mapper.AiAgentMapper;
import com.wanji.know.mapper.AiAgentRunMapper;
import com.wanji.know.mapper.AiAgentRunStepMapper;
import com.wanji.know.mapper.AiChatMessageMapper;
import com.wanji.know.mapper.AiChatSessionMapper;
import com.wanji.know.service.IGeneralAgentConfigService;
import com.wanji.know.service.IAiChatAttachmentService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 工作台会话与消息（复用 ai_chat_session / ai_chat_message，source=workbench）。
 */
@Service
@RequiredArgsConstructor
public class WorkbenchSessionService {

    public static final String SOURCE = "workbench";

    private final AiChatSessionMapper sessionMapper;

    private final AiChatMessageMapper messageMapper;

    private final AiAgentMapper agentMapper;

    private final IGeneralAgentConfigService generalAgentConfigService;

    private final IAiChatAttachmentService attachmentService;

    private final AiAgentRunStepMapper runStepMapper;

    private final AiAgentRunMapper runMapper;

    private final WorkbenchProperties properties;

    private final WorkbenchAdminGuard adminGuard;

    public AiChatSession create(String userKey, Long agentId, String title) {
        AiChatSession session = new AiChatSession();
        session.setAgentId(agentId);
        session.setTitle(title == null || title.isBlank() ? "新工作台会话" : title.trim());
        session.setSessionKey(UUID.randomUUID().toString().replace("-", ""));
        session.setUserKey(userKey);
        session.setSource(SOURCE);
        session.setDeleted(0L);
        session.setIsTop(false);
        session.setCreateBy(userKey);
        AiAgent agent = agentId == null ? null : agentMapper.selectById(agentId);
        if (agent != null && AgentType.GENERAL.equals(agent.getAgentType())) {
            session.setGeneralConfigSnapshotJson(JSONUtil.toJsonStr(generalAgentConfigService.createSnapshot()));
        }
        Date now = new Date();
        session.setCreateTime(now);
        session.setUpdateTime(now);
        sessionMapper.insert(session);
        return session;
    }

    public List<AiChatSession> list(String userKey, Long agentId) {
        return sessionMapper.selectList(new LambdaQueryWrapper<AiChatSession>()
            .eq(AiChatSession::getUserKey, userKey)
            .eq(AiChatSession::getAgentId, agentId)
            .eq(AiChatSession::getSource, SOURCE)
            .and(w -> w.isNull(AiChatSession::getDeleted).or().eq(AiChatSession::getDeleted, 0L))
            .orderByDesc(AiChatSession::getUpdateTime)
            .last("LIMIT " + Math.max(1, properties.getMaxSessions())));
    }

    public AiChatSession requireOwned(Long sessionId, String userKey) {
        if (sessionId == null) {
            throw new ServiceException("sessionId 不能为空");
        }
        AiChatSession session = sessionMapper.selectById(sessionId);
        if (session == null || !SOURCE.equals(session.getSource())) {
            throw new ServiceException("会话不存在或无权访问");
        }
        AiAgent agent = session.getAgentId() == null ? null : agentMapper.selectById(session.getAgentId());
        if (agent != null && AgentType.GENERAL.equals(agent.getAgentType())) {
            // GENERAL 工作会话：必须开放工作模式、只能本人访问，不放行超级管理员
            if (!generalAgentConfigService.isWorkModeEnabled()) {
                throw new GeneralAgentException("通用智能体工作模式未开放",
                        com.wanji.common.constant.HttpStatus.FORBIDDEN);
            }
            if (!userKey.equals(session.getUserKey())) {
                throw new GeneralAgentException("会话不存在或无权访问",
                        com.wanji.common.constant.HttpStatus.FORBIDDEN);
            }
        } else if (!userKey.equals(session.getUserKey()) && !adminGuard.isSuperAdmin(userKey)) {
            throw new ServiceException("会话不存在或无权访问");
        }
        if (session.getDeleted() != null && session.getDeleted() > 0) {
            throw new ServiceException("会话已删除");
        }
        return session;
    }

    public List<AiChatMessage> messages(Long sessionId, String userKey) {
        requireOwned(sessionId, userKey);
        List<AiChatMessage> messages = messageMapper.selectList(new LambdaQueryWrapper<AiChatMessage>()
            .eq(AiChatMessage::getSessionId, sessionId)
            .orderByAsc(AiChatMessage::getMessageOrder));
        for (AiChatMessage message : messages) {
            message.setContextUsage(parseContextUsage(message.getContextUsageJson()));
            message.setReferences(parseReferencesJson(message.getReferencesJson()));
        }
        List<AiAgentRunStep> steps = runStepMapper.selectList(new LambdaQueryWrapper<AiAgentRunStep>()
            .eq(AiAgentRunStep::getSessionId, sessionId)
            .isNotNull(AiAgentRunStep::getMessageId)
            .orderByAsc(AiAgentRunStep::getSeq));
        if (!steps.isEmpty()) {
            Map<Long, List<AiAgentRunStep>> byMessage = new HashMap<>();
            for (AiAgentRunStep step : steps) {
                byMessage.computeIfAbsent(step.getMessageId(), key -> new java.util.ArrayList<>()).add(step);
            }
            for (AiChatMessage message : messages) {
                if (message.getId() != null && byMessage.containsKey(message.getId())) {
                    message.setWorkSteps(byMessage.get(message.getId()));
                }
            }
        }
        List<AiAgentRun> runs = runMapper.selectList(new LambdaQueryWrapper<AiAgentRun>()
            .eq(AiAgentRun::getSessionId, sessionId)
            .isNotNull(AiAgentRun::getMessageId)
            .isNotNull(AiAgentRun::getElapsedMs)
            .orderByDesc(AiAgentRun::getId));
        if (!runs.isEmpty()) {
            Map<Long, Long> elapsedByMessage = new HashMap<>();
            for (AiAgentRun run : runs) {
                elapsedByMessage.putIfAbsent(run.getMessageId(), run.getElapsedMs());
            }
            for (AiChatMessage message : messages) {
                if (message.getId() != null && elapsedByMessage.containsKey(message.getId())) {
                    message.setWorkElapsedMs(elapsedByMessage.get(message.getId()));
                }
            }
        }
        return messages;
    }

    private static ContextUsage parseContextUsage(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            JSONObject obj = JSONUtil.parseObj(json);
            return ContextUsage.builder()
                .usedChars(obj.getInt("usedChars", 0))
                .maxChars(obj.getInt("maxChars", 0))
                .usedTokens(obj.getInt("usedTokens", 0))
                .maxTokens(obj.getInt("maxTokens", 0))
                .percent(obj.getInt("percent", 0))
                .cumulativeTokens(obj.getLong("cumulativeTokens", 0L))
                .source(obj.getStr("source", null))
                .capacitySource(obj.getStr("capacitySource", null))
                .build();
        } catch (Exception ignored) {
            return null;
        }
    }

    static List<DocumentReference> parseReferencesJson(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            List<?> list = JSONUtil.toList(json, Map.class);
            List<DocumentReference> refs = new ArrayList<>();
            for (Object item : list) {
                if (!(item instanceof Map<?, ?> map)) {
                    continue;
                }
                String documentId = mapString(map, "documentId");
                if (documentId == null || documentId.isBlank()) {
                    documentId = mapString(map, "document_id");
                }
                String documentName = mapString(map, "documentName");
                if (documentName == null || documentName.isBlank()) {
                    documentName = mapString(map, "document_name");
                }
                if (documentName == null || documentName.isBlank()) {
                    documentName = mapString(map, "title");
                }
                String url = mapString(map, "url");
                if (url == null || url.isBlank()) {
                    url = mapString(map, "link");
                }
                String sourceType = mapString(map, "sourceType");
                if (sourceType == null || sourceType.isBlank()) {
                    sourceType = mapString(map, "source_type");
                }
                String title = mapString(map, "title");
                if (title == null || title.isBlank()) {
                    title = documentName;
                }
                refs.add(new DocumentReference(documentId, documentName,
                    mapString(map, "snippet"), url, title, sourceType));
            }
            return refs;
        } catch (Exception ignored) {
            return List.of();
        }
    }

    private static String mapString(Map<?, ?> map, String key) {
        Object value = map.get(key);
        return value == null ? null : String.valueOf(value);
    }

    public AiChatMessage appendUserMessage(Long sessionId, String content, String userKey) {
        AiChatSession session = requireOwned(sessionId, userKey);
        String text = content == null ? "" : content.trim();
        if (text.isEmpty()) {
            throw new ServiceException("message 不能为空");
        }
        AiChatMessage message = new AiChatMessage();
        message.setSessionId(sessionId);
        message.setRole("user");
        message.setContent(text);
        message.setMessageOrder(nextOrder(sessionId));
        message.setCreateBy(userKey);
        applyRequestSource(message, session);
        Date now = new Date();
        message.setCreateTime(now);
        message.setUpdateTime(now);
        messageMapper.insert(message);
        if (isDefaultTitle(session.getTitle())) {
            String title = text.length() > 50 ? text.substring(0, 50) + "..." : text;
            sessionMapper.update(null, new LambdaUpdateWrapper<AiChatSession>()
                .eq(AiChatSession::getId, sessionId)
                .set(AiChatSession::getTitle, title));
        }
        touch(sessionId);
        return message;
    }

    /**
     * 写用户消息 + 原子认领附件：同一短事务，认领失败时消息/标题/touch 一并回滚。
     */
    @Transactional
    public AiChatMessage appendUserMessageAndClaim(Long sessionId, String content, String userKey,
            List<Long> attachmentIds) {
        AiChatMessage message = appendUserMessage(sessionId, content, userKey);
        attachmentService.claimAttachmentsForMessage(
                sessionId, attachmentIds, message.getId(), userKey);
        return message;
    }

    private static boolean isDefaultTitle(String title) {
        return title == null || title.isBlank()
            || "新工作台会话".equals(title)
            || "新会话".equals(title);
    }

    /** GENERAL 工作消息写入逐轮来源；普通智能体保持原值为空。 */
    private void applyRequestSource(AiChatMessage message, AiChatSession session) {
        if (message == null || session == null || session.getAgentId() == null) {
            return;
        }
        AiAgent agent = agentMapper.selectById(session.getAgentId());
        if (agent != null && AgentType.GENERAL.equals(agent.getAgentType())) {
            message.setRequestSource(com.wanji.know.constant.ChatSource.WORKBENCH.getCode());
        }
    }

    public AiChatMessage appendAssistantMessage(Long sessionId, String content, String userKey, String modelName,
            ContextUsage contextUsage, String referencesJson) {
        AiChatSession session = requireOwned(sessionId, userKey);
        AiChatMessage message = new AiChatMessage();
        message.setSessionId(sessionId);
        message.setRole("assistant");
        message.setContent(safeAssistantContent(content));
        message.setMessageOrder(nextOrder(sessionId));
        message.setChatModelName(modelName);
        message.setContextUsageJson(contextUsage == null ? null : JSONUtil.toJsonStr(contextUsage));
        message.setReferencesJson(referencesJson);
        message.setCreateBy(userKey);
        applyRequestSource(message, session);
        Date now = new Date();
        message.setCreateTime(now);
        message.setUpdateTime(now);
        messageMapper.insert(message);
        touch(sessionId);
        return message;
    }

    /** 运行开始时先插入 assistant 占位，流式期间增量更新，刷新后可看到部分正文。 */
    public AiChatMessage appendAssistantDraft(Long sessionId, String userKey, String modelName) {
        AiChatSession session = requireOwned(sessionId, userKey);
        AiChatMessage message = new AiChatMessage();
        message.setSessionId(sessionId);
        message.setRole("assistant");
        message.setContent("");
        message.setMessageOrder(nextOrder(sessionId));
        message.setChatModelName(modelName);
        message.setCreateBy(userKey);
        applyRequestSource(message, session);
        Date now = new Date();
        message.setCreateTime(now);
        message.setUpdateTime(now);
        messageMapper.insert(message);
        touch(sessionId);
        return message;
    }

    /** 流式增量落库：只更新正文，不写 "（无内容）" 占位文案。 */
    public void updateAssistantDraft(Long messageId, String content) {
        if (messageId == null) {
            return;
        }
        int max = Math.max(1_000, properties.getMaxAssistantContentChars());
        String text = content == null ? "" : content;
        if (text.length() > max) {
            text = text.substring(0, max);
        }
        messageMapper.update(null, new LambdaUpdateWrapper<AiChatMessage>()
            .eq(AiChatMessage::getId, messageId)
            .set(AiChatMessage::getContent, text)
            .set(AiChatMessage::getUpdateTime, new Date()));
    }

    /** 收尾：把占位消息更新为最终正文、模型、引用和上下文用量。 */
    public AiChatMessage finishAssistantDraft(Long messageId, String content, String userKey, String modelName,
            ContextUsage contextUsage, String referencesJson) {
        if (messageId == null) {
            return null;
        }
        AiChatMessage existing = messageMapper.selectById(messageId);
        if (existing == null) {
            return null;
        }
        existing.setContent(safeAssistantContent(content));
        existing.setChatModelName(modelName);
        existing.setContextUsageJson(contextUsage == null ? null : JSONUtil.toJsonStr(contextUsage));
        existing.setReferencesJson(referencesJson);
        existing.setUpdateTime(new Date());
        messageMapper.updateById(existing);
        touch(existing.getSessionId());
        return existing;
    }

    private String safeAssistantContent(String content) {
        String text = content == null || content.isBlank() ? "（无内容）" : content;
        int max = Math.max(1_000, properties.getMaxAssistantContentChars());
        if (text.length() <= max) {
            return text;
        }
        String suffix = "\n\n...（内容过长，已截断）";
        return text.substring(0, Math.max(0, max - suffix.length())) + suffix;
    }

    public void rename(Long sessionId, String title, String userKey) {
        requireOwned(sessionId, userKey);
        if (title == null || title.isBlank()) {
            throw new ServiceException("标题不能为空");
        }
        sessionMapper.update(null, new LambdaUpdateWrapper<AiChatSession>()
            .eq(AiChatSession::getId, sessionId)
            .set(AiChatSession::getTitle, title.trim())
            .set(AiChatSession::getUpdateTime, new Date()));
    }

    public void delete(Long sessionId, String userKey) {
        requireOwned(sessionId, userKey);
        sessionMapper.update(null, new LambdaUpdateWrapper<AiChatSession>()
            .eq(AiChatSession::getId, sessionId)
            .set(AiChatSession::getDeleted, System.currentTimeMillis())
            .set(AiChatSession::getUpdateTime, new Date()));
    }

    public void touch(Long sessionId) {
        sessionMapper.update(null, new LambdaUpdateWrapper<AiChatSession>()
            .eq(AiChatSession::getId, sessionId)
            .set(AiChatSession::getUpdateTime, new Date()));
    }

    private int nextOrder(Long sessionId) {
        AiChatMessage last = messageMapper.selectOne(new LambdaQueryWrapper<AiChatMessage>()
            .eq(AiChatMessage::getSessionId, sessionId)
            .orderByDesc(AiChatMessage::getMessageOrder)
            .last("LIMIT 1"));
        return last == null || last.getMessageOrder() == null ? 1 : last.getMessageOrder() + 1;
    }
}
