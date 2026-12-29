package com.wanji.know.service.impl;

import cn.hutool.core.util.StrUtil;
import com.wanji.common.constant.CacheConstants;
import com.wanji.common.core.redis.RedisCache;
import com.wanji.common.exception.ServiceException;
import com.wanji.know.domain.AiAgent;
import com.wanji.know.domain.AiChatSession;
import com.wanji.know.dto.request.ChatRequest;
import com.wanji.know.dto.response.ChatResponseRsult;
import com.wanji.know.service.IAiAgentService;
import com.wanji.know.service.IAiChatService;
import com.wanji.know.mapper.AiKnowledgeMapper;
import com.wanji.know.util.AgentKnowledgeIdResolver;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Collection;

/**
 * 伙伴首页 Agent 问答：内调知识库 Agent 对话管道（chat 模型 + RAG），结果写回伙伴消息表。
 * 后台 ai_chat_session 仅作管道运行时上下文，用户无多会话 UI。
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class PartnerAgentChatBridgeService {

    private static final String AGENT_SESSION_CACHE_PREFIX = CacheConstants.PARTNER_USER_SETTINGS_KEY + "agent_sess:";

    private final IAiChatService aiChatService;
    private final IAiAgentService aiAgentService;
    private final AiKnowledgeMapper aiKnowledgeMapper;
    private final RedisCache redisCache;

    public String complete(String username, String agentUniqueKey, String message) {
        if (StrUtil.isBlank(username) || StrUtil.isBlank(agentUniqueKey)) {
            throw new ServiceException("Agent 参数无效");
        }
        String uk = agentUniqueKey.trim();
        AiAgent agent = findOpenAgent(uk);
        if (agent == null) {
            throw new ServiceException("智能体不存在或未发布");
        }

        ChatRequest req = new ChatRequest();
        req.setUniqueKey(uk);
        req.setMessage(message.trim());
        req.setExternalUserKey("partner:" + username);
        Long bridgeSessionId = ensureBridgeSession(username, agent, message.trim());
        req.setSessionId(bridgeSessionId);
        List<Long> knowIds = AgentKnowledgeIdResolver.resolveRetrievalLeafIds(aiKnowledgeMapper, agent);
        if (!knowIds.isEmpty()) {
            req.setSelectedKnowledgeIds(knowIds);
        } else if (StrUtil.isNotBlank(agent.getKnowIds())) {
            log.warn("伙伴 Agent 对话未解析到可检索知识库 agent={} knowIds={}", uk, agent.getKnowIds());
        }

        ChatResponseRsult result = aiChatService.chat(req);
        if (result == null || StrUtil.isBlank(result.getReply())) {
            return "（无内容）";
        }
        if (result.getSessionId() != null) {
            storeAgentSessionId(username, uk, result.getSessionId());
        }
        return result.getReply().trim();
    }

    /**
     * 确保 shadow ai_chat_session 存在，供流式/非流式 Agent 管道续聊。
     */
    public Long ensureBridgeSession(String username, AiAgent agent, String message) {
        String uk = agent.getUniqueKey();
        Long stored = getStoredAgentSessionId(username, uk);
        if (stored != null) {
            return stored;
        }
        String title = message.length() > 50 ? message.substring(0, 50) : message;
        AiChatSession session = aiChatService.createSession(agent.getId(), title, "partner:" + username);
        storeAgentSessionId(username, uk, session.getId());
        return session.getId();
    }

    public void storeAgentSessionId(String username, String uniqueKey, Long sessionId) {
        if (sessionId == null) {
            return;
        }
        redisCache.setCacheObject(AGENT_SESSION_CACHE_PREFIX + username + ":" + uniqueKey, sessionId);
    }

    /** 清空伙伴页 Agent shadow 会话缓存（清空上下文时调用） */
    public void clearAgentSessionCache(String username) {
        if (StrUtil.isBlank(username)) {
            return;
        }
        Collection<String> keys = redisCache.keys(AGENT_SESSION_CACHE_PREFIX + username + ":*");
        if (keys != null && !keys.isEmpty()) {
            redisCache.deleteObject(keys);
        }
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

    private Long getStoredAgentSessionId(String username, String uniqueKey) {
        Object v = redisCache.getCacheObject(AGENT_SESSION_CACHE_PREFIX + username + ":" + uniqueKey);
        if (v instanceof Number) {
            return ((Number) v).longValue();
        }
        if (v instanceof String && StrUtil.isNotBlank((String) v)) {
            try {
                return Long.parseLong((String) v);
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }
}
