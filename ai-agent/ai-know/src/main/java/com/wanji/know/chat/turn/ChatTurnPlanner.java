package com.wanji.know.chat.turn;

import cn.hutool.core.util.StrUtil;
import com.wanji.know.config.ChatTurnConfig;
import com.wanji.know.domain.AiChatMessage;
import com.wanji.know.dto.request.ChatRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.stream.Collectors;

/**
 * 回合规划：默认用轻量规则（追问/新话题、Working Set）直接出计划，不额外调用 LLM。
 * 仅当 {@code query-rewrite.enabled=true} 且用户未开知识库检索时，才可选走 LLM 改写（联网场景）。
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class ChatTurnPlanner {

    private final ChatTurnConfig config;
    private final ChatQueryRewriteService queryRewriteService;

    public ChatTurnPlan plan(ChatRequest request, List<AiChatMessage> historyChronological) {
        String message = StrUtil.trim(request == null ? null : request.getMessage());

        if (request != null && request.getRegenerateMessageId() != null) {
            return ChatTurnPlan.builder()
                    .turnType(ChatTurnType.FOLLOW_UP)
                    .retrievalMode(ChatRetrievalMode.FULL)
                    .displayMessage(message)
                    .retrievalQueries(StrUtil.isBlank(message) ? List.of() : List.of(message))
                    .workingDocIds(List.of())
                    .historyMaxTurns(config.getMaxHistoryTurns())
                    .needRetrieval(true)
                    .build();
        }

        if (isExplicitNewTopic(request) || isIdleNewTopic(historyChronological)) {
            return ChatTurnPlan.builder()
                    .turnType(ChatTurnType.NEW_TOPIC)
                    .retrievalMode(ChatRetrievalMode.FULL)
                    .displayMessage(message)
                    .retrievalQueries(StrUtil.isBlank(message) ? List.of() : List.of(message))
                    .workingDocIds(List.of())
                    .historyMaxTurns(config.getNewTopicHistoryTurns())
                    .needRetrieval(true)
                    .build();
        }

        if (shouldSkipQueryRewrite(request, historyChronological)) {
            ChatTurnPlan fast = planWithoutLlmRewrite(message, historyChronological, request);
            log.info("[TurnPlanner] 跳过 QueryRewrite LLM | kbOn={} webOn={} needRetrieval={} turnType={}",
                    request != null && request.isKnowledgeRetrievalEnabled(),
                    request != null && Boolean.TRUE.equals(request.getEnableWebSearch()),
                    fast.isNeedRetrieval(), fast.getTurnType());
            return fast;
        }

        Long aiModelId = request.getAiModelId();
        ChatQueryPlan llm = queryRewriteService.plan(message, historyChronological, aiModelId);

        boolean followUp = llm.isFollowUp() && !llm.isTopicShifted();
        ChatTurnType turnType = followUp ? ChatTurnType.FOLLOW_UP : ChatTurnType.NEW_TOPIC;

        List<Long> workingDocIds = followUp
                ? findLastAssistantDocumentIds(historyChronological)
                : List.of();

        String query = StrUtil.isNotBlank(llm.getStandaloneQuery()) ? llm.getStandaloneQuery() : message;

        return ChatTurnPlan.builder()
                .turnType(turnType)
                .retrievalMode(ChatRetrievalMode.FULL)
                .displayMessage(message)
                .retrievalQueries(StrUtil.isBlank(query) ? List.of() : List.of(query))
                .workingDocIds(workingDocIds)
                .historyMaxTurns(historyMaxTurnsFor(turnType))
                .needRetrieval(llm.isNeedRetrieval())
                .build();
    }

    /**
     * 轻量规划：不调用 QueryRewrite LLM，直接用用户原句检索；
     * 开知识库时追问仍带 Working Set（上一轮命中文档 id）。
     */
    private ChatTurnPlan planWithoutLlmRewrite(
            String message, List<AiChatMessage> historyChronological, ChatRequest request) {
        boolean kbOn = request != null && request.isKnowledgeRetrievalEnabled();
        boolean webOn = request != null && Boolean.TRUE.equals(request.getEnableWebSearch());
        ChatTurnType turnType = StrUtil.isBlank(findLastUserContent(historyChronological))
                ? ChatTurnType.NEW_TOPIC
                : ChatTurnType.FOLLOW_UP;
        List<Long> workingDocIds = turnType == ChatTurnType.FOLLOW_UP && kbOn
                ? findLastAssistantDocumentIds(historyChronological)
                : List.of();
        return ChatTurnPlan.builder()
                .turnType(turnType)
                .retrievalMode(ChatRetrievalMode.FULL)
                .displayMessage(message)
                .retrievalQueries(StrUtil.isBlank(message) ? List.of() : List.of(message))
                .workingDocIds(workingDocIds)
                .historyMaxTurns(historyMaxTurnsFor(turnType))
                .needRetrieval(kbOn || webOn)
                .build();
    }

    /** 默认跳过 LLM；仅当显式开启 query-rewrite 且未开知识库、且有历史时，才走 LLM（极少用）。 */
    private boolean shouldSkipQueryRewrite(ChatRequest request, List<AiChatMessage> historyChronological) {
        if (!config.getQueryRewrite().isEnabled()) {
            return true;
        }
        if (request == null || request.isKnowledgeRetrievalEnabled()) {
            return true;
        }
        return StrUtil.isBlank(findLastUserContent(historyChronological));
    }

    private boolean isExplicitNewTopic(ChatRequest request) {
        if (request == null) {
            return false;
        }
        String mode = StrUtil.trimToEmpty(request.getConversationMode());
        return "new_topic".equalsIgnoreCase(mode) || "newTopic".equalsIgnoreCase(mode);
    }

    /** 距上一条消息超过配置分钟数，视为新话题（与前端空闲分割线一致） */
    private boolean isIdleNewTopic(List<AiChatMessage> historyChronological) {
        int minutes = config.getIdleNewTopicMinutes();
        if (minutes <= 0 || historyChronological == null || historyChronological.isEmpty()) {
            return false;
        }
        Date lastAt = null;
        for (int i = historyChronological.size() - 1; i >= 0; i--) {
            AiChatMessage m = historyChronological.get(i);
            if (m != null && m.getCreateTime() != null) {
                lastAt = m.getCreateTime();
                break;
            }
        }
        if (lastAt == null) {
            return false;
        }
        long idleMs = minutes * 60_000L;
        return System.currentTimeMillis() - lastAt.getTime() >= idleMs;
    }

    private int historyMaxTurnsFor(ChatTurnType type) {
        return switch (type) {
            case NEW_TOPIC -> config.getNewTopicHistoryTurns();
            case FOLLOW_UP -> config.getMaxHistoryTurns();
        };
    }

    public String findLastUserContent(List<AiChatMessage> historyChronological) {
        if (historyChronological == null || historyChronological.isEmpty()) {
            return null;
        }
        for (int i = historyChronological.size() - 1; i >= 0; i--) {
            AiChatMessage m = historyChronological.get(i);
            if (m != null && "user".equals(m.getRole()) && StrUtil.isNotBlank(m.getContent())) {
                return m.getContent().trim();
            }
        }
        return null;
    }

    public List<Long> findLastAssistantDocumentIds(List<AiChatMessage> historyChronological) {
        if (historyChronological == null || historyChronological.isEmpty()) {
            return List.of();
        }
        for (int i = historyChronological.size() - 1; i >= 0; i--) {
            AiChatMessage m = historyChronological.get(i);
            if (m == null || !"assistant".equals(m.getRole())) {
                continue;
            }
            if (StrUtil.isBlank(m.getDocumentIds())) {
                continue;
            }
            List<Long> ids = new ArrayList<>();
            for (String part : m.getDocumentIds().split(",")) {
                if (StrUtil.isBlank(part)) {
                    continue;
                }
                try {
                    long id = Long.parseLong(part.trim());
                    if (id > 0) {
                        ids.add(id);
                    }
                } catch (NumberFormatException ignored) {
                    // skip
                }
            }
            if (!ids.isEmpty()) {
                return ids.stream().distinct().limit(config.getWorkingSetMaxDocs()).collect(Collectors.toList());
            }
        }
        return List.of();
    }

    public List<AiChatMessage> loadRecentHistoryChronological(
            List<AiChatMessage> historyDesc, boolean skipLatestUser) {
        if (historyDesc == null || historyDesc.isEmpty()) {
            return Collections.emptyList();
        }
        List<AiChatMessage> copy = new ArrayList<>(historyDesc);
        if (skipLatestUser && !copy.isEmpty() && "user".equals(copy.get(0).getRole())) {
            copy.remove(0);
        }
        Collections.reverse(copy);
        return copy;
    }
}
