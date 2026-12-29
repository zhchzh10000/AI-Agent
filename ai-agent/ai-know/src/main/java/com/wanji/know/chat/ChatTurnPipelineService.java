package com.wanji.know.chat;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.wanji.know.chat.context.ChatContextAssembler;
import com.wanji.know.chat.context.DocumentNumberRegistry;
import com.wanji.know.chat.retrieval.ChatAttachmentRetrievalQueryBuilder;
import com.wanji.know.chat.retrieval.AttachmentRetrievalQueryResult;
import com.wanji.know.chat.retrieval.ChatAttachmentSnippetSelector;
import com.wanji.know.chat.retrieval.ChatKnowledgeOrchestrator;
import com.wanji.know.chat.retrieval.ChatKnowledgeSearchService;
import com.wanji.know.chat.retrieval.ChatRetrievalCache;
import com.wanji.know.chat.retrieval.RetrievalStageStats;
import com.wanji.know.chat.retrieval.device.DeviceAwareRetrievalPolicy;
import com.wanji.know.chat.retrieval.device.DeviceDocumentFilter;
import com.wanji.know.chat.retrieval.device.DeviceIntent;
import com.wanji.know.chat.retrieval.device.DeviceIntentResolver;
import com.wanji.know.chat.retrieval.device.DeviceVocabularyService;
import com.wanji.know.chat.template.TemplateFieldExtractor;
import com.wanji.know.chat.template.TemplateFieldHit;
import com.wanji.know.chat.template.TemplateField;
import com.wanji.know.chat.template.TemplateFieldSearchLimiter;
import com.wanji.know.chat.turn.AttachmentIntent;
import com.wanji.know.chat.turn.AttachmentIntentDetector;
import com.wanji.know.chat.turn.ChatDocumentQueryIntent;
import com.wanji.know.chat.turn.ChatTurnPlan;
import com.wanji.know.chat.turn.ChatTurnPlanner;
import com.wanji.know.chat.turn.ChatTurnType;
import com.wanji.know.config.ChatTurnConfig;
import com.wanji.know.chat.context.ChatSystemPromptEnhancer;
import com.wanji.know.domain.AiAgent;
import com.wanji.know.domain.AiChatAttachment;
import com.wanji.know.domain.AiChatMessage;
import com.wanji.know.domain.KbDocument;
import com.wanji.know.dto.request.ChatRequest;
import com.wanji.know.dto.response.KbDocumentResponse;
import com.wanji.know.dto.response.WebSearchResult;
import com.wanji.know.mapper.AiChatMessageMapper;
import com.wanji.know.mapper.AiChatSessionMapper;
import com.wanji.know.service.IAiChatAttachmentService;
import com.wanji.know.service.impl.WebSearchHelper;
import com.wanji.know.util.RetrievalLog;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.messages.Message;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import reactor.core.publisher.Sinks;
import com.wanji.know.chat.retrieval.StageEvent;
import com.wanji.know.chat.retrieval.StageProgressEmitter;
import com.wanji.know.chat.retrieval.StageProgressEmitter;

/**
 * Conversation-Aware RAG：回合规划 → 并行检索 → 上下文组装。
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class ChatTurnPipelineService {

    /** 检索总超时（秒）与宽限秒数：已抽为可配置（{@link ChatTurnConfig#getRetrievalTimeoutSeconds()}
     *  / {@link ChatTurnConfig#getRetrievalTimeoutGraceSeconds()}，默认 20/5）。
     *  冷启动/ES 慢时偶发刚过 20s，超时后再宽限 grace 秒收割已在飞结果。 */

    private final ChatTurnConfig turnConfig;
    private final ChatTurnPlanner turnPlanner;
    private final ChatKnowledgeOrchestrator knowledgeOrchestrator;
    private final ChatKnowledgeSearchService knowledgeSearchService;
    private final ChatContextAssembler contextAssembler;
    private final ChatRetrievalCache retrievalCache;
    private final AiChatMessageMapper aiChatMessageMapper;
    private final AiChatSessionMapper aiChatSessionMapper;
    private final IAiChatAttachmentService aiChatAttachmentService;
    private final WebSearchHelper webSearchHelper;
    private final ChatSystemPromptEnhancer systemPromptEnhancer;
    private final ChatAttachmentRetrievalQueryBuilder attachmentRetrievalQueryBuilder;
    private final AttachmentIntentDetector attachmentIntentDetector;
    private final TemplateFieldExtractor templateFieldExtractor;
    private final TemplateFieldSearchLimiter templateFieldSearchLimiter;
    private final ChatAttachmentSnippetSelector attachmentSnippetSelector;
    private final DeviceAwareRetrievalPolicy deviceAwareRetrievalPolicy;
    private final DeviceVocabularyService deviceVocabularyService;
    private final DeviceIntentResolver deviceIntentResolver;
    private final DeviceDocumentFilter deviceDocumentFilter;

    public ChatPipelineResult execute(
            AiAgent agent,
            Long sessionId,
            ChatRequest request,
            Long excludeMessageId,
            Long webSearchUserId,
            Long webSearchDeptId) {
        return execute(agent, sessionId, request, excludeMessageId, webSearchUserId, webSearchDeptId, null);
    }

    /**
     * @param externalProgressSink 非空时由上层提前创建并订阅，检索线程 emit 的事件实时推 SSE；
     *                             为空时内部创建 replay sink（仅测试/非流式路径回放用）。
     */
    public ChatPipelineResult execute(
            AiAgent agent,
            Long sessionId,
            ChatRequest request,
            Long excludeMessageId,
            Long webSearchUserId,
            Long webSearchDeptId,
            Sinks.Many<StageEvent> externalProgressSink) {
        return execute(agent, sessionId, request, excludeMessageId, webSearchUserId, webSearchDeptId,
                externalProgressSink, null);
    }

    /**
     * @param documentNumberRegistry 全轮知识库文档编号表。非空时（任务编排聚合路径）【文档N】
     *                               使用跨步骤全局编号；为空时保持单轮步内编号，行为不变。
     */
    public ChatPipelineResult execute(
            AiAgent agent,
            Long sessionId,
            ChatRequest request,
            Long excludeMessageId,
            Long webSearchUserId,
            Long webSearchDeptId,
            Sinks.Many<StageEvent> externalProgressSink,
            DocumentNumberRegistry documentNumberRegistry) {
        return execute(agent, sessionId, request, excludeMessageId, webSearchUserId, webSearchDeptId,
                externalProgressSink, documentNumberRegistry, request.getAttachmentIds());
    }

    /**
     * @param documentAttachmentIds 进入文本管线的附件 ID；多模态模式下由调用方排除当前轮图片，
     *                              不在方法内覆盖原 {@link ChatRequest#getAttachmentIds()}。
     */
    public ChatPipelineResult execute(
            AiAgent agent,
            Long sessionId,
            ChatRequest request,
            Long excludeMessageId,
            Long webSearchUserId,
            Long webSearchDeptId,
            Sinks.Many<StageEvent> externalProgressSink,
            DocumentNumberRegistry documentNumberRegistry,
            List<Long> documentAttachmentIds) {
        long start = System.nanoTime();

        List<AiChatMessage> historyDesc = loadHistoryDesc(sessionId);
        List<AiChatMessage> historyChronological = turnPlanner.loadRecentHistoryChronological(historyDesc, true);
        if (excludeMessageId != null) {
            historyChronological = excludeRegeneratePairedUserMessage(historyChronological, excludeMessageId);
        }
        // 用户手动压缩上下文后写入的会话级摘要；非空时组装上下文用它替换原始历史
        String historySummary = loadHistorySummary(sessionId);

        ChatTurnPlan plan = turnPlanner.plan(request, historyChronological);
        log.info("[Pipeline] session={} turnType={} needRetrieval={} query=\"{}\" workingDocs={} kbSel={} agentKnowIds={}",
                sessionId, plan.getTurnType(), plan.isNeedRetrieval(),
                RetrievalLog.brief(plan.primaryRetrievalQuery()), plan.getWorkingDocIds().size(),
                CollUtil.size(request.getSelectedKnowledgeIds()),
                agent != null ? StrUtil.blankToDefault(agent.getKnowIds(), "(empty)") : "(no agent)");

        List<AiChatAttachment> attachments = resolveAttachments(
                sessionId, documentAttachmentIds, historyChronological, plan);
        if (CollUtil.isNotEmpty(documentAttachmentIds) && CollUtil.isEmpty(attachments)
                && CollUtil.isEmpty(collectInheritedAttachmentIds(historyChronological, plan))) {
            log.warn("[Pipeline] 请求含 attachmentIds={} 但无可用正文（解析失败或 contentText 为空）",
                    documentAttachmentIds);
        }

        // 附件意图识别（LLM 优先，规则回退；无附件返回 null 不分流）。
        // PURE_ATTACHMENT/IMAGE_EXTRACT：强制跳过 KB，附件独占预算；TEMPLATE_FILL：走字段级检索专属链路。
        // 检索分段统计 + 实时进度通道提前到此创建：意图/附件阶段事件需先于检索 emit。
        final RetrievalStageStats retrievalStats = new RetrievalStageStats();
        final Sinks.Many<StageEvent> progressSink = externalProgressSink != null
                ? externalProgressSink
                : Sinks.many().replay().limit(16);
        final java.util.function.Consumer<StageEvent> progressEmit = StageProgressEmitter.consumer(progressSink);
        boolean kbEnabled = request.isKnowledgeRetrievalEnabled();
        boolean kbSelected = kbEnabled && CollUtil.isNotEmpty(request.getSelectedKnowledgeIds());
        AttachmentIntent attachmentIntent = attachmentIntentDetector.detect(
                request.getMessage(), attachments, kbSelected, request.getAiModelId());
        boolean intentSkipKb = attachmentIntent == AttachmentIntent.PURE_ATTACHMENT
                || attachmentIntent == AttachmentIntent.IMAGE_EXTRACT;
        if (attachmentIntent != null) {
            progressEmit.accept(StageEvent.of("attachment_mode",
                    intentSkipKb ? "仅依据附件作答" : "附件+知识库联合",
                    java.util.Map.of("intent", attachmentIntent.name())));
        }

        // 检索门控：用户关闭知识库开关时不检索；选了知识库则一定检索（避免门控误判漏检）；
        // needRetrieval=false 仅在「未选知识库的纯闲聊」时跳过 KB，并始终用于跳过对闲聊的联网检索。
        boolean skipKb = !kbEnabled
                || (turnConfig.isEnabled() && !plan.isNeedRetrieval() && !kbSelected)
                || intentSkipKb;
        if (skipKb) {
            log.info("[Pipeline] 跳过 KB 检索 | kbEnabled={} needRetrieval={} kbSelected={} intent={} intentSkipKb={}",
                    kbEnabled, plan.isNeedRetrieval(), kbSelected,
                    attachmentIntent != null ? attachmentIntent.name() : "none", intentSkipKb);
        } else if (CollUtil.isEmpty(request.getSelectedKnowledgeIds())) {
            log.info("[Pipeline] KB 检索未执行：selectedKnowledgeIds 为空 session={} agentId={} kbEnabled={} "
                            + "needRetrieval={} agentKnowIds={}",
                    sessionId, agent != null ? agent.getId() : null, kbEnabled, plan.isNeedRetrieval(),
                    agent != null ? StrUtil.blankToDefault(agent.getKnowIds(), "(empty)") : "(no agent)");
        }

        // 会话级检索缓存：新话题/话题切换先失效；同主题追问后续合并复用上一轮命中文档
        if (turnConfig.isEnabled() && plan.getTurnType() == ChatTurnType.NEW_TOPIC) {
            retrievalCache.invalidate(sessionId);
        }

        AttachmentRetrievalQueryResult attachmentQueries = attachmentRetrievalQueryBuilder.build(
                request.getMessage(), plan.primaryRetrievalQuery(), attachments);
        boolean attachmentRetrievalActive = turnConfig.getAttachmentRetrieval().isEnabled()
                && CollUtil.isNotEmpty(attachments);
        boolean skipCacheMerge = attachmentRetrievalActive
                && turnConfig.getAttachmentRetrieval().isSkipRetrievalCacheWhenAttachments();
        boolean skipWorkingSet = attachmentRetrievalActive
                && turnConfig.getAttachmentRetrieval().isSkipWorkingSetWhenAttachments();
        String kbQueryOverride = attachmentRetrievalActive ? attachmentQueries.getKbRetrievalQuery() : null;
        if (attachmentRetrievalActive) {
            log.info("[Pipeline] 附件检索 att={} skipCache={} skipWS={} fallback={}",
                    attachments.size(), skipCacheMerge, skipWorkingSet,
                    CollUtil.size(attachmentQueries.getKbFallbackQueries()));
        }

        boolean reuseCache = turnConfig.isEnabled() && !skipKb
                && plan.getTurnType() == ChatTurnType.FOLLOW_UP
                && !skipCacheMerge;

        final String kbOverrideForAsync = kbQueryOverride;
        final boolean skipWorkingSetForAsync = skipWorkingSet;
        final List<String> kbFallbackForAsync = attachmentRetrievalActive
                ? attachmentQueries.getKbFallbackQueries() : null;

        CompletableFuture<List<KbDocumentResponse>> kbFuture = CompletableFuture.supplyAsync(() -> {
            if (!turnConfig.isEnabled()) {
                if (!request.isKnowledgeRetrievalEnabled()) {
                    return List.<KbDocumentResponse>of();
                }
                String kbQuery = attachmentRetrievalActive
                        ? attachmentQueries.getKbRetrievalQuery()
                        : request.getMessage();
                List<String> fallbacks = attachmentRetrievalActive
                        ? attachmentQueries.getKbFallbackQueries() : null;
                return knowledgeSearchService.search(agent, kbQuery, request.getSelectedKnowledgeIds(), fallbacks,
                        retrievalStats, progressEmit, Boolean.TRUE.equals(request.getKnowledgeScopeValidated()));
            }
            if (skipKb) {
                return List.<KbDocumentResponse>of();
            }
            List<KbDocumentResponse> fresh = knowledgeOrchestrator.retrieve(
                    agent, plan, request.getSelectedKnowledgeIds(),
                    kbOverrideForAsync, skipWorkingSetForAsync, kbFallbackForAsync, retrievalStats,
                    progressEmit);
            if (reuseCache) {
                List<KbDocumentResponse> cached = retrievalCache.get(sessionId);
                if (CollUtil.isNotEmpty(cached)) {
                    fresh = mergeCachedDocs(fresh, cached, agent, request.getMessage(),
                            request.getSelectedKnowledgeIds());
                }
            }
            return fresh;
        });

        String webQuery = attachmentRetrievalActive
                ? attachmentQueries.getWebSearchQuery()
                : (turnConfig.isEnabled() ? plan.primaryRetrievalQuery() : request.getMessage());
        // 联网仍按 needRetrieval 门控：对纯闲聊不发起联网，避免无谓外部调用
        boolean runWebSearch = Boolean.TRUE.equals(request.getEnableWebSearch())
                && (!turnConfig.isEnabled() || plan.isNeedRetrieval());
        CompletableFuture<List<WebSearchResult>> webFuture = runWebSearch
                ? CompletableFuture.supplyAsync(() -> {
                    List<WebSearchResult> res = searchWebSafe(webQuery, webSearchUserId, webSearchDeptId);
                    // 2.9 实时进度：联网完成，推「已检索网络资源 N 条」
                    if (CollUtil.isNotEmpty(res)) {
                        progressEmit.accept(StageEvent.of("web_retrieved",
                                "已检索网络资源 " + res.size() + " 条",
                                java.util.Map.of("webCount", res.size())));
                    }
                    return res;
                })
                : CompletableFuture.completedFuture(List.of());

        List<KbDocumentResponse> searchResults;
        List<WebSearchResult> webResults;
        try {
            // 超时时优先保留/宽限收割已完成的 KB 结果（Hybrid 可能已查出候选），避免「查出却被丢弃」。
            CompletableFuture.allOf(kbFuture, webFuture).get(turnConfig.getRetrievalTimeoutSeconds(), TimeUnit.SECONDS);
            searchResults = kbFuture.join();
            webResults = webFuture.join();
        } catch (Exception e) {
            log.warn("[Pipeline] 检索超时(>{}s)，宽限{}s收割未完成结果: {}",
                    turnConfig.getRetrievalTimeoutSeconds(), turnConfig.getRetrievalTimeoutGraceSeconds(), e.getMessage());
            searchResults = awaitKbFutureWithGrace(kbFuture, turnConfig.getRetrievalTimeoutGraceSeconds());
            webResults = webFuture.isDone() ? webFuture.join() : List.of();
        }

        if (turnConfig.isEnabled() && !skipKb && CollUtil.isNotEmpty(searchResults)) {
            retrievalCache.put(sessionId, searchResults);
        }

        // 总结/章节类问法：对命中文档扩窗（概览、关键词定向或顺序拉取）
        if (!skipKb && turnConfig.getDocSummaryExpand() != null
                && turnConfig.getDocSummaryExpand().isEnabled()
                && ChatDocumentQueryIntent.needsDocumentExpand(request.getMessage())) {
            List<String> indexNames = knowledgeSearchService.resolveIndexNamesPublic(
                    agent, request.getSelectedKnowledgeIds(),
                    Boolean.TRUE.equals(request.getKnowledgeScopeValidated()));
            if (CollUtil.isEmpty(searchResults) && CollUtil.isNotEmpty(plan.getWorkingDocIds())) {
                List<KbDocumentResponse> stubs = new ArrayList<>();
                for (Long docId : plan.getWorkingDocIds()) {
                    if (docId == null || docId <= 0) {
                        continue;
                    }
                    KbDocumentResponse stub = new KbDocumentResponse();
                    stub.setDocumentId(docId);
                    stubs.add(stub);
                }
                searchResults = knowledgeSearchService.expandDocumentContext(
                        stubs, indexNames, request.getMessage());
            } else if (CollUtil.isNotEmpty(searchResults)) {
                searchResults = knowledgeSearchService.expandDocumentContext(
                        searchResults, indexNames, request.getMessage());
            }
            if (CollUtil.isNotEmpty(searchResults)) {
                progressEmit.accept(StageEvent.of("doc_summary_expand",
                        "已扩展文档上下文",
                        java.util.Map.of("docs", CollUtil.size(searchResults))));
            }
        }

        // 超大附件：在附件正文内按问题抽取相关片段（附件不入企业 ES，不再误导「见知识库」）
        List<AiChatAttachment> effectiveAttachments = attachments;
        if (CollUtil.isNotEmpty(attachments) && isAttachmentRetrievalFallbackNeeded(attachments)) {
            effectiveAttachments = attachmentSnippetSelector.selectForPrompt(
                    attachments, request.getMessage());
            progressEmit.accept(StageEvent.of("attachment_fallback",
                    "附件过长，已按问题抽取相关片段",
                    java.util.Map.of("count", CollUtil.size(effectiveAttachments))));
        }

        // 会话已手动压缩附件：用摘要替换全文（PURE_ATTACHMENT/IMAGE_EXTRACT 意图除外，需全文逐字对照）。
        // 放在切片之后作最终覆盖——有摘要时摘要优先于切片结果，且摘要足够短不再触发后续预算问题。
        if (CollUtil.isNotEmpty(effectiveAttachments)
                && attachmentIntent != AttachmentIntent.PURE_ATTACHMENT
                && attachmentIntent != AttachmentIntent.IMAGE_EXTRACT) {
            String attCompactJson = loadAttachmentSummaryCompact(sessionId);
            if (StrUtil.isNotBlank(attCompactJson)) {
                List<AiChatAttachment> compacted = applyCompactedAttachmentSummary(effectiveAttachments, attCompactJson);
                if (compacted != effectiveAttachments) {
                    effectiveAttachments = compacted;
                    progressEmit.accept(StageEvent.of("attachment_compacted",
                            "附件已按压缩摘要替换全文",
                            java.util.Map.of("count", CollUtil.size(effectiveAttachments))));
                }
            }
        }

        // 统计类 + 仅附件：在 prompt 前附加提示，避免模型假装扫完全表
        if (ChatDocumentQueryIntent.isStatsQuery(request.getMessage())
                && CollUtil.isNotEmpty(effectiveAttachments)
                && (skipKb || CollUtil.isEmpty(searchResults))) {
            effectiveAttachments = prependStatsHint(effectiveAttachments);
        }

        // 模板填充分支：抽字段 → 限流并发字段级 KB 检索 → 配对注入骨架。
        // 字段抽取失败则降级回普通链路（attachmentIntent 置为 ATTACHMENT_KB_JOINT 语义）。
        List<TemplateFieldHit> templateFieldHits = null;
        if (attachmentIntent == AttachmentIntent.TEMPLATE_FILL && kbSelected
                && CollUtil.isNotEmpty(effectiveAttachments)) {
            templateFieldHits = runTemplateFieldRetrieval(
                    agent, request, effectiveAttachments, progressSink);
            if (CollUtil.isEmpty(templateFieldHits)) {
                // 字段抽取失败，降级为联合问答
                attachmentIntent = AttachmentIntent.ATTACHMENT_KB_JOINT;
            }
        }

        // 附件加载阶段事件：通知前端附件规模与是否截断
        if (CollUtil.isNotEmpty(effectiveAttachments)) {
            int totalChars = effectiveAttachments.stream()
                    .mapToInt(a -> a.getContentText() == null ? 0 : a.getContentText().length()).sum();
            boolean truncated = effectiveAttachments.size() < attachments.size()
                    || effectiveAttachments.stream().anyMatch(a -> a.getContentText() != null
                    && attachments.stream().filter(x -> x.getId().equals(a.getId())).findFirst()
                            .map(orig -> orig.getContentText() != null
                                    && orig.getContentText().length() > a.getContentText().length())
                            .orElse(false));
            progressEmit.accept(StageEvent.of("attachment_loaded",
                    "已加载附件 " + effectiveAttachments.size() + " 个（共 " + totalChars + " 字符）",
                    java.util.Map.of("count", effectiveAttachments.size(),
                            "totalChars", totalChars, "truncated", truncated)));
        }

        // 句末溯源：该智能体开启且本轮命中知识库时，基础提示词第 4 条改写为逐句标注，并在其后追加标注规则。
        // 仅知识库问答生效；任务模式（多步）由 TaskOrchestrator 聚合路径注入，此处覆盖重新生成/飞书/伙伴流。
        boolean sentenceCiteThisTurn = agent != null
                && Boolean.TRUE.equals(agent.getSentenceCiteEnabled())
                && CollUtil.isNotEmpty(searchResults);
        String systemBase = systemPromptEnhancer.enhance(request,
                contextAssembler.buildAgentSystemBase(agent, sentenceCiteThisTurn));
        if (sentenceCiteThisTurn) {
            systemBase = systemBase + ChatContextAssembler.buildSentenceCiteRule(CollUtil.isNotEmpty(webResults));
        }

        String retrievalBlock;
        // 组装参考资料块时回填每附件真实落进 prompt 的字数（预算截断后的），供统计"原始→送入"真实化
        Map<Long, Integer> fedCharsByFile = new LinkedHashMap<>();
        if (templateFieldHits != null) {
            retrievalBlock = contextAssembler.buildTemplateContextBlock(
                    effectiveAttachments, templateFieldHits,
                    request.getAiModelId(), systemBase.length(), request.getMessage().length(),
                    fedCharsByFile);
        } else {
            retrievalBlock = documentNumberRegistry != null
                    ? contextAssembler.buildRetrievalContextBlock(
                            plan, searchResults, webResults, effectiveAttachments,
                            request.getAiModelId(), systemBase.length(), request.getMessage().length(),
                            fedCharsByFile, documentNumberRegistry)
                    : contextAssembler.buildRetrievalContextBlock(
                            plan, searchResults, webResults, effectiveAttachments,
                            request.getAiModelId(), systemBase.length(), request.getMessage().length(),
                            fedCharsByFile);
        }
        // 设备一致性规则：仅设备感知检索开启、本轮有知识库材料、且非模板字段路径时追加。
        // 追加在检索块末尾，普通回答与任务模式各步骤材料都会带上。
        boolean deviceAwareEnabled = turnConfig.getDeviceAwareRetrieval() != null
                && turnConfig.getDeviceAwareRetrieval().isEnabled();
        if (deviceAwareEnabled && templateFieldHits == null
                && StrUtil.isNotBlank(retrievalBlock) && CollUtil.isNotEmpty(searchResults)) {
            DeviceIntent promptIntent = resolveDeviceIntent(agent, request.getMessage(),
                    request.getSelectedKnowledgeIds());
            if (promptIntent.hasDevice()) {
                retrievalBlock = retrievalBlock
                        + ChatContextAssembler.buildDeviceConsistencyRule(promptIntent.devices());
            } else {
                java.util.Set<String> detectedDevices =
                        ChatContextAssembler.detectDevicesFromTitles(searchResults);
                if (detectedDevices.size() > 1) {
                    retrievalBlock = retrievalBlock + ChatContextAssembler.buildMultiDeviceGroupingRule();
                }
            }
        }
        List<Message> messages = contextAssembler.assembleMessages(
                systemBase,
                retrievalBlock,
                request.getMessage(),
                historyChronological,
                plan,
                excludeMessageId,
                request.getAiModelId(),
                historySummary);

        log.info("[Pipeline] done session={} ms={} kb={} web={} att={} intent={} promptChars={}",
                sessionId, RetrievalLog.msSince(start),
                CollUtil.size(searchResults), CollUtil.size(webResults),
                CollUtil.size(effectiveAttachments),
                attachmentIntent != null ? attachmentIntent.name() : "none",
                systemBase.length() + retrievalBlock.length());

        AttachmentProcessingSummary attachmentSummary = buildAttachmentSummary(
                attachments, effectiveAttachments, systemBase, retrievalBlock, fedCharsByFile);

        return ChatPipelineResult.builder()
                .turnPlan(plan)
                .searchResults(searchResults)
                .uniqueDocuments(contextAssembler.dedupeDocuments(searchResults))
                .webResults(webResults)
                .attachments(effectiveAttachments)
                .messages(messages)
                .systemBase(systemBase)
                .retrievalContextBlock(retrievalBlock)
                .retrievalStats(retrievalStats)
                .progressSink(progressSink)
                .templateFieldHits(templateFieldHits)
                .attachmentSummary(attachmentSummary)
                .build();
    }

    /** 批量单轮：不走多轮 Pipeline，保持原有合并 System 行为。 */
    public ChatPipelineResult executeSingleTurn(
            AiAgent agent,
            ChatRequest request,
            Long webSearchUserId,
            Long webSearchDeptId) {
        Long sessionId = request.getSessionId();
        List<AiChatAttachment> attachments = getSuccessAttachments(sessionId, request.getAttachmentIds());
        AttachmentRetrievalQueryResult attachmentQueries = attachmentRetrievalQueryBuilder.build(
                request.getMessage(), request.getMessage(), attachments);
        boolean attachmentRetrievalActive = turnConfig.getAttachmentRetrieval().isEnabled()
                && CollUtil.isNotEmpty(attachments);
        String kbQuery = attachmentRetrievalActive
                ? attachmentQueries.getKbRetrievalQuery()
                : request.getMessage();
        String webQuery = attachmentRetrievalActive
                ? attachmentQueries.getWebSearchQuery()
                : request.getMessage();

        List<KbDocumentResponse> searchResults = request.isKnowledgeRetrievalEnabled()
                ? knowledgeSearchService.search(agent, kbQuery, request.getSelectedKnowledgeIds(),
                        attachmentRetrievalActive ? attachmentQueries.getKbFallbackQueries() : null,
                        Boolean.TRUE.equals(request.getKnowledgeScopeValidated()))
                : List.of();
        List<WebSearchResult> webResults = Boolean.TRUE.equals(request.getEnableWebSearch())
                ? searchWebSafe(webQuery, webSearchUserId, webSearchDeptId)
                : List.of();
        String systemBase = contextAssembler.buildAgentSystemBase(agent);
        String systemPrompt = contextAssembler.buildLegacyCombinedSystemPrompt(
                agent, searchResults, webResults, attachments,
                request.getAiModelId(), systemBase.length(), request.getMessage().length());
        systemPrompt = systemPromptEnhancer.enhance(request, systemPrompt);
        boolean legacyDeviceAwareEnabled = turnConfig.getDeviceAwareRetrieval() != null
                && turnConfig.getDeviceAwareRetrieval().isEnabled();
        if (legacyDeviceAwareEnabled && CollUtil.isNotEmpty(searchResults)) {
            DeviceIntent legacyIntent = resolveDeviceIntent(agent, request.getMessage(),
                    request.getSelectedKnowledgeIds());
            if (legacyIntent.hasDevice()) {
                systemPrompt = systemPrompt
                        + ChatContextAssembler.buildDeviceConsistencyRule(legacyIntent.devices());
            } else {
                java.util.Set<String> legacyDevices =
                        ChatContextAssembler.detectDevicesFromTitles(searchResults);
                if (legacyDevices.size() > 1) {
                    systemPrompt = systemPrompt + ChatContextAssembler.buildMultiDeviceGroupingRule();
                }
            }
        }
        List<Message> messages = new ArrayList<>();
        messages.add(new org.springframework.ai.chat.messages.SystemMessage(systemPrompt));
        messages.add(new org.springframework.ai.chat.messages.UserMessage(request.getMessage()));
        // 与多轮路径统一：单轮同样执行字符 + token 预算裁剪，避免超模型上下文上限
        messages = contextAssembler.applyContextGuard(messages, request.getAiModelId());
        return ChatPipelineResult.builder()
                .turnPlan(null)
                .searchResults(searchResults)
                .webResults(webResults)
                .attachments(attachments)
                .messages(messages)
                .systemBase(systemPrompt)
                .retrievalContextBlock("")
                .build();
    }

    private List<AiChatMessage> loadHistoryDesc(Long sessionId) {
        if (sessionId == null) {
            return Collections.emptyList();
        }
        return aiChatMessageMapper.selectList(
                new LambdaQueryWrapper<AiChatMessage>()
                        .eq(AiChatMessage::getSessionId, sessionId)
                        .orderByDesc(AiChatMessage::getMessageOrder)
                        .last("LIMIT 50"));
    }

    /** 取会话级历史摘要（用户手动压缩上下文后写入）；未压缩返回 null。 */
    private String loadHistorySummary(Long sessionId) {
        if (sessionId == null) {
            return null;
        }
        com.wanji.know.domain.AiChatSession session = aiChatSessionMapper.selectById(sessionId);
        return session == null ? null : session.getHistorySummary();
    }

    /** 取会话级附件摘要 JSON（用户手动压缩时与历史摘要同批写入）；未压缩返回 null。 */
    private String loadAttachmentSummaryCompact(Long sessionId) {
        if (sessionId == null) {
            return null;
        }
        com.wanji.know.domain.AiChatSession session = aiChatSessionMapper.selectById(sessionId);
        return session == null ? null : session.getAttachmentSummaryCompact();
    }

    /**
     * 附件文件名指纹：去扩展名 + 去时间戳后缀（如 _20260819152341A003），用于跨格式/跨轮次去重与匹配。
     * 同一文件的 .doc 与 .docx、或带不同上传时间戳的重复上传，指纹一致。生成端(压缩)与消费端(装载)共用，保证一致。
     */
    public static String attachmentFingerprint(String fileName) {
        if (StrUtil.isBlank(fileName)) {
            return "";
        }
        return fileName
                .replaceAll("\\.(doc|docx|pdf|txt|xlsx|xls|pptx|ppt)$", "")
                .replaceAll("\\d{14}A\\d{3,4}", "");
    }

    /**
     * 用压缩摘要替换附件正文：按指纹匹配，命中则把 contentText 换成摘要（前缀标注已压缩），
     * 未命中的保留原文。返回新列表（不改原对象）；无任何命中时原样返回输入。
     * 按指纹而非完整文件名匹配：同一文件重传文件名带不同时间戳，完整名对不上会导致摘要不生效。
     */
    private List<AiChatAttachment> applyCompactedAttachmentSummary(List<AiChatAttachment> attachments, String json) {
        Map<String, String> summaryByFp = new LinkedHashMap<>();
        try {
            cn.hutool.json.JSONArray files = cn.hutool.json.JSONUtil.parseArray(json);
            for (Object o : files) {
                cn.hutool.json.JSONObject f = (cn.hutool.json.JSONObject) o;
                // 优先用摘要里存的 fp；旧格式无 fp 则用 name 补算（向后兼容）
                String fp = f.getStr("fp");
                if (StrUtil.isBlank(fp)) {
                    fp = attachmentFingerprint(f.getStr("name"));
                }
                String summary = f.getStr("summary");
                if (StrUtil.isNotBlank(fp) && StrUtil.isNotBlank(summary) && !summaryByFp.containsKey(fp)) {
                    summaryByFp.put(fp, summary);
                }
            }
        } catch (Exception e) {
            log.warn("解析附件摘要 JSON 失败，附件不压缩 json={}", json, e);
            return attachments;
        }
        if (summaryByFp.isEmpty()) {
            return attachments;
        }
        boolean anyChanged = false;
        List<AiChatAttachment> out = new ArrayList<>(attachments.size());
        for (AiChatAttachment att : attachments) {
            String fp = attachmentFingerprint(att.getFileName());
            String summary = summaryByFp.get(fp);
            if (summary != null) {
                AiChatAttachment slim = copyAttachmentMeta(att);
                slim.setContentText("（已压缩摘要，非全文）\n" + summary);
                out.add(slim);
                anyChanged = true;
            } else {
                out.add(att);
            }
        }
        return anyChanged ? out : attachments;
    }

    /** 复制附件元数据（不含正文），供摘要替换时构造新对象，避免改原对象。 */
    private AiChatAttachment copyAttachmentMeta(AiChatAttachment att) {
        AiChatAttachment slim = new AiChatAttachment();
        slim.setId(att.getId());
        slim.setFileName(att.getFileName());
        slim.setParseStatus(att.getParseStatus());
        slim.setSessionId(att.getSessionId());
        slim.setMessageId(att.getMessageId());
        slim.setFileType(att.getFileType());
        return slim;
    }

    /**
     * 主超时后尽量收割仍在飞的 KB Future，避免 Hybrid 刚完成就被当成空结果。
     */
    private List<KbDocumentResponse> awaitKbFutureWithGrace(
            CompletableFuture<List<KbDocumentResponse>> kbFuture, long graceSeconds) {
        if (kbFuture == null) {
            return List.of();
        }
        if (kbFuture.isDone()) {
            return kbFuture.join();
        }
        try {
            List<KbDocumentResponse> late = kbFuture.get(graceSeconds, TimeUnit.SECONDS);
            log.info("[Pipeline] 宽限内收割到 KB 结果 docs={}", CollUtil.size(late));
            return late != null ? late : List.of();
        } catch (Exception e) {
            log.warn("[Pipeline] 宽限后 KB 仍未完成，返回空: {}", e.getMessage());
            return List.of();
        }
    }

    /**
     * 合并本轮新检索与缓存的上一轮文档：新结果优先（相关性更贴近本轮 query），缓存补位，按文档去重并限量。
     */
    private List<KbDocumentResponse> mergeCachedDocs(
            List<KbDocumentResponse> fresh, List<KbDocumentResponse> cached,
            AiAgent agent, String question, List<Long> selectedKnowledgeIds) {
        java.util.LinkedHashMap<Long, KbDocumentResponse> byId = new java.util.LinkedHashMap<>();
        for (KbDocumentResponse r : fresh) {
            if (r != null && r.getDocumentId() != null) {
                byId.putIfAbsent(r.getDocumentId(), r);
            }
        }
        for (KbDocumentResponse r : cached) {
            if (r != null && r.getDocumentId() != null) {
                byId.putIfAbsent(r.getDocumentId(), r);
            }
        }
        int limit = Math.max(1, turnConfig.getMaxKbDocuments());
        List<KbDocumentResponse> merged = byId.values().stream().limit(limit)
                .collect(java.util.stream.Collectors.toList());
        // 缓存里可能混有上一轮其他设备的文档，合并后必须再过滤一次
        DeviceIntent deviceIntent = resolveDeviceIntent(agent, question, selectedKnowledgeIds);
        if (deviceIntent.hasDevice()) {
            merged = deviceDocumentFilter.filter(merged, deviceIntent);
        }
        return merged;
    }

    /**
     * 计算本轮设备意图。开关关闭、未配置灰度、或识别不到设备时返回 {@link DeviceIntent#none()}。
     */
    private DeviceIntent resolveDeviceIntent(
            AiAgent agent, String question, List<Long> selectedKnowledgeIds) {
        if (turnConfig.getDeviceAwareRetrieval() == null
                || !turnConfig.getDeviceAwareRetrieval().isEnabled()) {
            return DeviceIntent.none();
        }
        List<Long> knowledgeIds = deviceVocabularyService
                .resolveKnowledgeIds(agent, selectedKnowledgeIds);
        if (!deviceAwareRetrievalPolicy.isEnabled(agent, knowledgeIds)) {
            return DeviceIntent.none();
        }
        return deviceIntentResolver.resolve(question, knowledgeIds);
    }

    private List<WebSearchResult> searchWebSafe(String query, Long userId, Long deptId) {
        try {
            return webSearchHelper.search(query, userId, deptId);
        } catch (Exception e) {
            log.warn("[Web] 检索失败 query=\"{}\"", RetrievalLog.brief(query), e);
            return List.of();
        }
    }

    /**
     * 合并本轮请求附件与多轮追问时历史用户消息上的附件（新话题不继承）。
     */
    private List<AiChatAttachment> resolveAttachments(
            Long sessionId,
            List<Long> requestAttachmentIds,
            List<AiChatMessage> historyChronological,
            ChatTurnPlan plan) {
        Set<Long> merged = new LinkedHashSet<>();
        if (CollUtil.isNotEmpty(requestAttachmentIds)) {
            requestAttachmentIds.stream().filter(id -> id != null && id > 0).forEach(merged::add);
        }
        merged.addAll(collectInheritedAttachmentIds(historyChronological, plan));
        if (merged.isEmpty()) {
            return List.of();
        }
        List<AiChatAttachment> list = getSuccessAttachments(sessionId, new ArrayList<>(merged));
        if (CollUtil.isNotEmpty(list) && merged.size() > list.size()) {
            log.info("[Pipeline] 会话 sessionId={} 附件继承: 请求+历史共 {} 个，可用正文 {} 个",
                    sessionId, merged.size(), list.size());
        }
        // 同一文件可能被多次上传（历史遗留重复记录，含解析 BUG 前的旧 contentText），
        // 多轮追问继承时会同名并出。按 fileName 去重，保留 id 最大（最新上传、解析最可靠）的一条，
        // 避免同一文件新旧两份正文同时进 prompt 与摘要（曾出现 5 条同名、字数 2.6万/120万并存的异常）。
        list = dedupByFileName(list);
        return list;
    }

    /** 按 fileName 去重：同名保留 id 最大的一条，保持首次出现顺序。fileName 为空则不去重。 */
    private List<AiChatAttachment> dedupByFileName(List<AiChatAttachment> list) {
        if (CollUtil.isEmpty(list) || list.size() <= 1) {
            return list;
        }
        LinkedHashMap<String, AiChatAttachment> byName = new LinkedHashMap<>();
        int deduped = 0;
        for (AiChatAttachment a : list) {
            String name = a == null ? null : a.getFileName();
            if (StrUtil.isBlank(name)) {
                // 无文件名不参与去重，用占位 key 避免互相覆盖
                byName.put("@@noname-" + System.nanoTime() + "-" + (a == null ? 0 : a.getId()), a);
                continue;
            }
            AiChatAttachment prev = byName.get(name);
            if (prev == null) {
                byName.put(name, a);
            } else {
                // 保留 id 较大者（更新上传）
                long prevId = prev.getId() == null ? -1 : prev.getId();
                long curId = a.getId() == null ? -1 : a.getId();
                if (curId > prevId) {
                    byName.put(name, a);
                }
                deduped++;
            }
        }
        if (deduped > 0) {
            log.info("[Pipeline] 附件按文件名去重: 合并前 {} 个，去重 {} 个，保留 {} 个",
                    list.size(), deduped, byName.size());
        }
        return new ArrayList<>(byName.values());
    }

    private List<Long> collectInheritedAttachmentIds(
            List<AiChatMessage> historyChronological, ChatTurnPlan plan) {
        if (plan == null || plan.getTurnType() == ChatTurnType.NEW_TOPIC
                || CollUtil.isEmpty(historyChronological)) {
            return List.of();
        }
        int maxUserTurns = Math.max(1, plan.getHistoryMaxTurns());
        List<Long> userMessageIds = new ArrayList<>();
        for (int i = historyChronological.size() - 1; i >= 0 && userMessageIds.size() < maxUserTurns; i--) {
            AiChatMessage msg = historyChronological.get(i);
            if (msg != null && "user".equals(msg.getRole()) && msg.getId() != null) {
                userMessageIds.add(msg.getId());
            }
        }
        LinkedHashSet<Long> ids = new LinkedHashSet<>();
        for (Long messageId : userMessageIds) {
            ids.addAll(aiChatAttachmentService.getSuccessAttachmentIdsByMessageId(messageId));
        }
        return new ArrayList<>(ids);
    }

    /**
     * 重新生成时，配对用户消息会再次作为 request.message 注入，需从历史中剔除避免重复。
     */
    private List<AiChatMessage> excludeRegeneratePairedUserMessage(
            List<AiChatMessage> historyChronological, Long assistantMessageId) {
        if (CollUtil.isEmpty(historyChronological) || assistantMessageId == null) {
            return historyChronological;
        }
        for (int i = 0; i < historyChronological.size(); i++) {
            AiChatMessage msg = historyChronological.get(i);
            if (msg == null || !assistantMessageId.equals(msg.getId())) {
                continue;
            }
            if (i > 0) {
                AiChatMessage prev = historyChronological.get(i - 1);
                if (prev != null && "user".equals(prev.getRole()) && prev.getId() != null) {
                    Long userId = prev.getId();
                    List<AiChatMessage> trimmed = new ArrayList<>();
                    for (AiChatMessage m : historyChronological) {
                        if (m != null && !userId.equals(m.getId())) {
                            trimmed.add(m);
                        }
                    }
                    return trimmed;
                }
            }
            break;
        }
        return historyChronological;
    }

    private List<AiChatAttachment> getSuccessAttachments(Long sessionId, List<Long> attachmentIds) {
        if (CollUtil.isEmpty(attachmentIds)) {
            return Collections.emptyList();
        }
        // 批量一次 IN 查询，替代逐条 getById：超大附件 content_text 可达百万字，
        // 逐条往返的传输与对象映射开销叠加是首字延迟的主要来源。
        long t0 = System.nanoTime();
        List<AiChatAttachment> all = aiChatAttachmentService.getAttachmentsByIds(attachmentIds);
        log.info("[Pipeline] 附件批量加载 ids={} 耗时={}ms 取回={}",
                attachmentIds.size(), (System.nanoTime() - t0) / 1_000_000, CollUtil.size(all));
        if (CollUtil.isEmpty(all)) {
            return Collections.emptyList();
        }
        // 保持入参 attachmentIds 顺序（批量查询返回顺序不保证）
        Map<Long, AiChatAttachment> byId = new LinkedHashMap<>();
        for (AiChatAttachment att : all) {
            if (att == null || att.getId() == null) {
                continue;
            }
            if (sessionId != null && att.getSessionId() != null && !sessionId.equals(att.getSessionId())) {
                log.warn("[Pipeline] 附件 session 不匹配，已忽略: attachmentId={}, attSession={}, reqSession={}",
                        att.getId(), att.getSessionId(), sessionId);
                continue;
            }
            if ("success".equals(att.getParseStatus()) && StrUtil.isNotBlank(att.getContentText())) {
                byId.put(att.getId(), att);
            }
        }
        List<AiChatAttachment> list = new ArrayList<>(attachmentIds.size());
        for (Long id : attachmentIds) {
            AiChatAttachment att = byId.get(id);
            if (att != null) {
                list.add(att);
            }
        }
        return list;
    }

    /**
     * 构建附件处理摘要：原始 vs 送入字数、是否切片截断、每文件明细、整个 prompt 字数。
     * 用于 SSE attachment_summary 回显前端，让「给大模型多少 / 为什么慢」可见。
     */
    private AttachmentProcessingSummary buildAttachmentSummary(
            List<AiChatAttachment> originals,
            List<AiChatAttachment> effective,
            String systemBase,
            String retrievalBlock,
            Map<Long, Integer> fedCharsByFile) {
        if (CollUtil.isEmpty(originals)) {
            return null;
        }
        boolean snipped = isAttachmentRetrievalFallbackNeeded(originals);
        // effective 按 id 索引，便于逐文件对比原始 vs 送入字数
        Map<Long, AiChatAttachment> effById = new LinkedHashMap<>();
        if (effective != null) {
            for (AiChatAttachment a : effective) {
                if (a != null && a.getId() != null) {
                    effById.putIfAbsent(a.getId(), a);
                }
            }
        }
        List<AttachmentProcessingSummary.FileStat> files = new ArrayList<>(originals.size());
        int originalTotal = 0;
        int effectiveTotal = 0;
        boolean truncated = false;
        for (AiChatAttachment o : originals) {
            int oChars = o.getContentText() == null ? 0 : o.getContentText().length();
            originalTotal += oChars;
            AiChatAttachment e = o.getId() == null ? null : effById.get(o.getId());
            int eChars = (e == null || e.getContentText() == null) ? 0 : e.getContentText().length();
            // 以组装层回传的真实喂入字数为准（含预算截断），无记录（整文件被丢/未参与拼接）则归零
            if (o.getId() != null && fedCharsByFile != null && fedCharsByFile.containsKey(o.getId())) {
                eChars = fedCharsByFile.get(o.getId());
            }
            effectiveTotal += eChars;
            boolean fileSnipped = snipped && e != null && o.getContentText() != null
                    && e.getContentText() != null
                    && e.getContentText().length() < o.getContentText().length();
            if (e == null || eChars < oChars) {
                truncated = true;
            }
            files.add(AttachmentProcessingSummary.FileStat.builder()
                    .name(o.getFileName())
                    .originalChars(oChars)
                    .effectiveChars(eChars)
                    .snipped(fileSnipped)
                    .build());
        }
        return AttachmentProcessingSummary.builder()
                .count(originals.size())
                .originalTotalChars(originalTotal)
                .effectiveTotalChars(effectiveTotal)
                .promptChars((systemBase == null ? 0 : systemBase.length())
                        + (retrievalBlock == null ? 0 : retrievalBlock.length()))
                .snipped(snipped)
                .truncated(truncated)
                .files(files)
                .build();
    }

    /** 超大附件判定：任一附件正文超阈值即触发检索式降级。 */
    private boolean isAttachmentRetrievalFallbackNeeded(List<AiChatAttachment> attachments) {
        int threshold = turnConfig.getAttachmentRetrievalFallbackThreshold();
        if (threshold <= 0) {
            return false;
        }
        for (AiChatAttachment att : attachments) {
            if (att.getContentText() != null && att.getContentText().length() > threshold) {
                return true;
            }
        }
        return false;
    }

    private List<AiChatAttachment> prependStatsHint(List<AiChatAttachment> attachments) {
        List<AiChatAttachment> out = new ArrayList<>();
        String hint = "【系统提示】用户问题涉及统计/频率。下列附件仅为解析后的文本片段，"
                + "可能未覆盖全表全部行；若无法精确计数请明确说明依据不足，不要编造精确次数。\n\n";
        for (AiChatAttachment att : attachments) {
            AiChatAttachment copy = new AiChatAttachment();
            copy.setId(att.getId());
            copy.setFileName(att.getFileName());
            copy.setParseStatus(att.getParseStatus());
            copy.setSessionId(att.getSessionId());
            copy.setMessageId(att.getMessageId());
            copy.setFileType(att.getFileType());
            String body = att.getContentText() != null ? att.getContentText() : "";
            copy.setContentText(hint + body);
            out.add(copy);
        }
        return out;
    }

    /**
     * 模板字段级 KB 检索：抽取模板字段 → 限流并发逐字段检索 → 产出字段命中结果。
     * 抽取失败返回空列表（上游据此降级回联合问答）。
     */
    private List<TemplateFieldHit> runTemplateFieldRetrieval(
            AiAgent agent, ChatRequest request, List<AiChatAttachment> attachments,
            Sinks.Many<StageEvent> progressSink) {
        AiChatAttachment template = attachments.get(0);
        List<TemplateField> fields = templateFieldExtractor.extract(template, request.getAiModelId());
        if (CollUtil.isEmpty(fields)) {
            return List.of();
        }
        int total = fields.size();
        java.util.function.Consumer<StageEvent> progressEmit = StageProgressEmitter.consumer(progressSink);
        java.util.concurrent.Semaphore limiter = templateFieldSearchLimiter.getSemaphore();
        java.util.List<TemplateFieldHit> hits = java.util.Collections
                .synchronizedList(new java.util.ArrayList<>());
        java.util.List<CompletableFuture<Void>> futures = new java.util.ArrayList<>();
        for (int i = 0; i < total; i++) {
            final TemplateField field = fields.get(i);
            final int index = i;
            futures.add(CompletableFuture.runAsync(() -> {
                try {
                    limiter.acquire();
                    try {
                        String q = StrUtil.isNotBlank(field.getContext())
                                ? field.getLabel() + " " + field.getContext() : field.getLabel();
                        boolean templateDeviceAware = turnConfig.getDeviceAwareRetrieval() != null
                                && turnConfig.getDeviceAwareRetrieval().isEnabled()
                                && turnConfig.getDeviceAwareRetrieval().isApplyToTemplateFields();
                        List<KbDocumentResponse> docs = templateDeviceAware
                                ? knowledgeSearchService.search(
                                        agent, q, request.getSelectedKnowledgeIds(),
                                        Boolean.TRUE.equals(request.getKnowledgeScopeValidated()))
                                : knowledgeSearchService.searchWithoutDeviceAwareness(
                                        agent, q, request.getSelectedKnowledgeIds(),
                                        Boolean.TRUE.equals(request.getKnowledgeScopeValidated()));
                        TemplateFieldHit hit;
                        if (CollUtil.isNotEmpty(docs)) {
                            // 取 Top2 片段拼接，降低单块漏召
                            StringBuilder sn = new StringBuilder();
                            KbDocumentResponse primary = docs.get(0);
                            int take = Math.min(2, docs.size());
                            for (int di = 0; di < take; di++) {
                                KbDocumentResponse doc = docs.get(di);
                                String part = doc.getContent() != null ? doc.getContent().trim() : "";
                                if (part.isEmpty()) {
                                    continue;
                                }
                                if (part.length() > 400) {
                                    part = part.substring(0, 400) + "…";
                                }
                                if (sn.length() > 0) {
                                    sn.append("\n---\n");
                                }
                                if (StrUtil.isNotBlank(doc.getTitle())) {
                                    sn.append("《").append(doc.getTitle()).append("》");
                                }
                                sn.append(part);
                            }
                            String snippet = sn.length() > 800 ? sn.substring(0, 800) + "…" : sn.toString();
                            hit = TemplateFieldHit.hit(field, primary, snippet);
                        } else {
                            hit = TemplateFieldHit.miss(field);
                        }
                        hits.add(hit);
                        progressEmit.accept(StageEvent.of("template_field",
                                "检索字段 " + (index + 1) + "/" + total + "：" + field.getLabel(),
                                java.util.Map.of("field", field.getLabel(), "index", index,
                                        "total", total, "hit", hit.isHit())));
                    } finally {
                        limiter.release();
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } catch (Exception e) {
                    log.warn("[TemplateField] 字段检索异常 field={} : {}", field.getLabel(), e.getMessage());
                    hits.add(TemplateFieldHit.miss(field));
                }
            }));
        }
        try {
            CompletableFuture.allOf(futures.toArray(new CompletableFuture[0]))
                    .get(turnConfig.getRetrievalTimeoutSeconds(), TimeUnit.SECONDS);
        } catch (Exception e) {
            log.warn("[TemplateField] 字段检索未全部完成(>{}s)，保留已完成: {}",
                    turnConfig.getRetrievalTimeoutSeconds(), e.getMessage());
        }
        // 按字段原顺序排回（并发完成顺序乱）
        java.util.Map<String, TemplateFieldHit> byLabel = new java.util.LinkedHashMap<>();
        for (TemplateFieldHit h : hits) {
            byLabel.putIfAbsent(h.getLabel(), h);
        }
        List<TemplateFieldHit> ordered = new java.util.ArrayList<>();
        int hitCount = 0;
        for (TemplateField f : fields) {
            TemplateFieldHit h = byLabel.get(f.getLabel());
            if (h != null) {
                ordered.add(h);
                if (h.isHit()) {
                    hitCount++;
                }
            }
        }
        progressEmit.accept(StageEvent.of("template_fields_done",
                "字段检索完成：命中 " + hitCount + "/" + total,
                java.util.Map.of("hit", hitCount, "total", total)));
        return ordered;
    }

}
