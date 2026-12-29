package com.wanji.know.task;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.wanji.know.chat.AttachmentProcessingSummary;
import com.wanji.know.chat.ContextUsage;
import com.wanji.know.chat.ChatPipelineResult;
import com.wanji.know.chat.ChatTaskTerminalService;
import com.wanji.know.chat.ChatTurnPipelineService;
import com.wanji.know.chat.citation.CitationResult;
import com.wanji.know.chat.citation.SentenceCitationParser;
import com.wanji.know.chat.citation.SentenceRef;
import com.wanji.know.chat.context.ChatContextAssembler;
import com.wanji.know.chat.context.ChatSystemPromptEnhancer;
import com.wanji.know.chat.context.ChatTokenEstimator;
import com.wanji.know.chat.context.DocumentNumberRegistry;
import com.wanji.know.chat.image.ChatImageTurnPreparer;
import com.wanji.know.chat.image.PreparedTurn;
import com.wanji.know.domain.AiAgent;
import com.wanji.know.domain.AiChatMessage;
import com.wanji.know.domain.AiChatSession;
import com.wanji.know.domain.AiChatTask;
import com.wanji.know.dto.request.ChatRequest;
import com.wanji.know.dto.request.TaskChatRequest;
import com.wanji.know.dto.response.KbDocumentResponse;
import com.wanji.know.dto.response.WebSearchResult;
import com.wanji.know.mapper.AiChatMessageMapper;
import com.wanji.know.mapper.AiChatTaskMapper;
import com.wanji.know.model.ModelManager;
import com.wanji.know.service.impl.WebSearchHelper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.stereotype.Component;
import reactor.core.Disposable;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.publisher.SignalType;
import reactor.core.publisher.Sinks;
import reactor.core.scheduler.Schedulers;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 任务模式编排器：按计划逐步执行，最后汇总成一段带引用的文字回答。
 *
 * <p>执行步骤（L0）仅两类：{@code retrieve_kb}（复用 {@link ChatTurnPipelineService} 检索 +
 * {@code retrievalContextBlock}），{@code web_search}（复用 {@link WebSearchHelper}）；
 * 单步退化（{@code answer}）等价于普通问答，先做一次知识库 grounding 再汇总。
 * 每步产物写入 {@code ai_chat_task.step_results_json}，最终汇总落 assistant 消息。
 *
 * <p>整个任务在单个 SSE 请求内跑完：{@code start → stage(task_plan) → stage(task_step×N) →
 * think/chunk → references → complete}。客户端断开/异常时把已做步骤与部分正文落库、任务置
 * {@code aborted}，避免 K8s 多实例无粘性下留下脏状态。
 *
 * <p>事件 {@code messageId} 沿用 agent 聊天页约定：一律指向本次用户消息 id（前端据此把
 * 流式 assistant 回复挂在正确的会话槽位）；{@code ai_chat_task.message_id} 则存落库的
 * assistant 消息 id，供回溯。
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class TaskOrchestrator {

    /** 解析不到模型上下文预算时的兜底（恰为 ChatContextAssembler 的默认值）。 */
    private static final int DEFAULT_CONTEXT_BUDGET_CHARS = 12000;
    private static final Set<String> FINISH_REASONS = Set.of(
            "stop", "end_turn", "length", "content_filter", "stop_sequence");

    private final ChatTurnPipelineService chatTurnPipelineService;
    private final WebSearchHelper webSearchHelper;
    private final ModelManager modelManager;
    private final AiChatMessageMapper aiChatMessageMapper;
    private final AiChatTaskMapper aiChatTaskMapper;
    private final ChatTaskTerminalService chatTaskTerminalService;
    private final ChatContextAssembler contextAssembler;
    private final ChatSystemPromptEnhancer systemPromptEnhancer;
    private final ChatTokenEstimator tokenEstimator;
    private final SentenceCitationParser sentenceCitationParser;
    private final ChatImageTurnPreparer chatImageTurnPreparer;

    /**
     * 编排一次任务执行。
     *
     * @param eventMessageId 事件 messageId（= 本次用户消息 id）
     * @param task           已落库的 {@code ai_chat_task} 行（status=running）
     */
    public Flux<Map<String, String>> run(AiAgent agent, AiChatSession session, String userMessage,
                                         TaskChatRequest req, String userKey,
                                         List<TaskStep> plan, AiChatTask task, Long eventMessageId,
                                         PreparedTurn prepared) {
        List<TaskStep> effectivePlan = plan;
        // 知识库/附件兜底：携带文档附件或已选知识库，但计划里没有任何读取知识库/附件的检索步骤时，前置一步地面检索。
        // 纯当前轮图片不强制 retrieve_kb，图片在最终汇总消息中注入。
        boolean kbRequested = !Boolean.FALSE.equals(req.getEnableKnowledge())
                && CollUtil.isNotEmpty(req.getSelectedKnowledgeIds());
        boolean hasDocumentAttachments = prepared != null
                && CollUtil.isNotEmpty(prepared.documentAttachmentIds());
        boolean hasKbGroundingStep = effectivePlan.stream()
                .anyMatch(s -> "retrieve_kb".equals(s.getStepType()) || "answer".equals(s.getStepType()));
        if (!hasKbGroundingStep && (kbRequested || hasDocumentAttachments)) {
            String groundingLabel = hasDocumentAttachments ? "阅读理解附件内容" : "检索知识库";
            TaskStep grounding = new TaskStep("retrieve_kb",
                    StrUtil.blankToDefault(userMessage, "理解附件内容"), groundingLabel);
            List<TaskStep> prepended = new ArrayList<>();
            prepended.add(grounding);
            prepended.addAll(effectivePlan);
            effectivePlan = prepended;
            log.info("[TaskOrchestrator] 计划缺少知识库检索步骤，前置一步: taskId={} kbEnabled={} hasDocumentAttachments={} steps={}",
                    task.getId(), kbRequested, hasDocumentAttachments, effectivePlan.size());
        }
        final List<TaskStep> finalPlan = effectivePlan;

        return Flux.defer(() -> {
            long start = System.currentTimeMillis();

            Map<String, String> startEvent = event("start",
                    "{\"messageId\":" + eventMessageId + ",\"sessionId\":" + session.getId()
                            + ",\"taskId\":" + task.getId() + "}");
            Map<String, String> planStage = stageEvent("task_plan",
                    "已规划 " + finalPlan.size() + " 步执行计划", planToData(finalPlan));

            // 顺序执行每步，收集中间产物（同步阻塞，跑在 boundedElastic 线程）。
            List<StepOutcome> outcomes = new ArrayList<>();
            List<Map<String, String>> stepStageEvents = new ArrayList<>();
            List<KbDocumentResponse> allKbRefs = new ArrayList<>();
            List<WebSearchResult> allWebRefs = new ArrayList<>();
            // 句末溯源开启时创建全轮编号表：跨 retrieve_kb 步统一【文档N】编号，供后处理同源映射。
            // 关闭时为 null，材料块与提示词保持旧行为（零回归）。
            DocumentNumberRegistry documentRegistry = Boolean.TRUE.equals(agent.getSentenceCiteEnabled())
                    ? new DocumentNumberRegistry() : null;
            try {
                for (int i = 0; i < finalPlan.size(); i++) {
                    TaskStep step = finalPlan.get(i);
                    String label = step.getLabel();
                    String uiLabel = "第" + (i + 1) + "/" + finalPlan.size() + "步："
                            + (StrUtil.isNotBlank(label) ? label : step.getQuery());
                    stepStageEvents.add(stageEvent("task_step", uiLabel,
                            Map.of("stepIndex", String.valueOf(i), "total", String.valueOf(finalPlan.size()),
                                    "stepType", step.getStepType())));
                    StepOutcome outcome = executeStep(agent, session, req, step, documentRegistry, prepared);
                    outcomes.add(outcome);
                    allKbRefs.addAll(outcome.kbRefs);
                    allWebRefs.addAll(outcome.webRefs);
                    updateTaskProgress(task, i, outcomes);
                }
            } catch (Exception e) {
                log.warn("[TaskOrchestrator] 任务执行中止，标记 aborted: {}", e.getMessage());
                markAborted(task);
                return Flux.just(startEvent, planStage)
                        .concatWith(Flux.fromIterable(stepStageEvents))
                        .concatWith(Flux.defer(() -> Flux.fromIterable(
                                buildErrorAndComplete(eventMessageId, "任务执行中止：" + e.getMessage()))));
            }

            // 句末溯源的 [N] 映射表：使用实际写入 prompt 的去重文档（与【文档N】编号同源）。
            final List<KbDocumentResponse> allKbUniqueDocs = documentRegistry != null
                    ? documentRegistry.ordered() : List.of();
            // 知识库命中判定：只要确实把知识库文档送进了 prompt 就溯源，不受联网结果影响；
            // 纯联网轮次 allKbRefs 为空、编号表为空，自然不溯源。
            boolean sentenceCiteThisTurn = documentRegistry != null && documentRegistry.size() > 0;
            log.info("[TaskOrchestrator] 溯源判定 taskId={} enabled={} kbDocs={} webRefs={} sentenceCite={}",
                    task.getId(), Boolean.TRUE.equals(agent.getSentenceCiteEnabled()),
                    allKbUniqueDocs.size(), allWebRefs.size(), sentenceCiteThisTurn);

            // 附件处理摘要：任务中若有检索/附件地面步骤读到了附件，透传 attachment_summary 事件，
            // 让前端在用户提问的附件 chip 上回显「原始X → 送入Y」字数（与普通聊天一致）。
            AttachmentProcessingSummary summaryToEmit = null;
            for (StepOutcome o : outcomes) {
                if (o.attachmentSummary() != null) {
                    summaryToEmit = o.attachmentSummary();
                    break;
                }
            }

            Flux<Map<String, String>> stepFlux = Flux.fromIterable(stepStageEvents)
                    .delayElements(java.time.Duration.ofMillis(100));
            Flux<Map<String, String>> preAggFlux = stepFlux;
            if (summaryToEmit != null) {
                preAggFlux = stepFlux.concatWith(Flux.just(event("attachment_summary", JSONUtil.toJsonStr(summaryToEmit))));
            }
            return Flux.just(startEvent, planStage)
                    .concatWith(preAggFlux)
                    .concatWith(buildAggregationFlux(agent, session, req, outcomes, allKbRefs, allKbUniqueDocs,
                            allWebRefs, task, eventMessageId, start, summaryToEmit, sentenceCiteThisTurn,
                            prepared));
        }).subscribeOn(Schedulers.boundedElastic())
          .doFinally(s -> {
              // 客户端断连（外层 Disposable.dispose()）会沿链路冒泡成 CANCEL，此处兜底标记 aborted，
              // 覆盖「步执行完但汇总尚未订阅/进行中」这类同步循环边界上的取消。
              if (s == SignalType.CANCEL) {
                  markAborted(task);
              }
          });
    }

    /**
     * 定时轮次执行：调用方已提前发出 start 并创建 {@code ai_chat_task}。
     *
     * <p>与 {@link #run} 的区别：阶段事件实时推送、每步执行前检查取消、
     * 规划/步骤/汇总由调用方配置阶段超时，回答落库走终态闸门。</p>
     */
    public Flux<Map<String, String>> runScheduled(AiAgent agent, AiChatSession session,
                                                  TaskChatRequest req,
                                                  List<TaskStep> plan, AiChatTask task,
                                                  Long eventMessageId, PreparedTurn prepared) {
        List<TaskStep> effectivePlan = plan;
        boolean kbRequested = !Boolean.FALSE.equals(req.getEnableKnowledge())
                && CollUtil.isNotEmpty(req.getSelectedKnowledgeIds());
        boolean hasDocumentAttachments = prepared != null
                && CollUtil.isNotEmpty(prepared.documentAttachmentIds());
        boolean hasKbGroundingStep = effectivePlan.stream()
                .anyMatch(s -> "retrieve_kb".equals(s.getStepType()) || "answer".equals(s.getStepType()));
        if (!hasKbGroundingStep && (kbRequested || hasDocumentAttachments)) {
            String groundingLabel = hasDocumentAttachments ? "阅读理解附件内容" : "检索知识库";
            TaskStep grounding = new TaskStep("retrieve_kb",
                    StrUtil.blankToDefault(req.getMessage(), "理解附件内容"), groundingLabel);
            List<TaskStep> prepended = new ArrayList<>();
            prepended.add(grounding);
            prepended.addAll(effectivePlan);
            effectivePlan = prepended;
            log.info("[TaskOrchestrator] 定时任务计划缺少知识库检索步骤，前置一步: taskId={} steps={}",
                    task.getId(), effectivePlan.size());
        }
        final List<TaskStep> finalPlan = effectivePlan;

        return Flux.defer(() -> {
            Sinks.Many<Map<String, String>> sink = Sinks.many().unicast().onBackpressureBuffer();
            AtomicReference<Disposable> aggregationRef = new AtomicReference<>();
            AtomicBoolean cancelled = new AtomicBoolean(false);
            long start = System.currentTimeMillis();

            Schedulers.boundedElastic().schedule(() -> {
                try {
                    // 规划已完成，实时发出计划阶段
                    sink.tryEmitNext(stageEvent("task_plan",
                            "已规划 " + finalPlan.size() + " 步执行计划", planToData(finalPlan)));

                    List<StepOutcome> outcomes = new ArrayList<>();
                    List<KbDocumentResponse> allKbRefs = new ArrayList<>();
                    List<WebSearchResult> allWebRefs = new ArrayList<>();
                    DocumentNumberRegistry documentRegistry = Boolean.TRUE.equals(agent.getSentenceCiteEnabled())
                            ? new DocumentNumberRegistry() : null;

                    int stepTimeout = req.getStepTimeoutSeconds() != null
                            ? req.getStepTimeoutSeconds() : 30;
                    for (int i = 0; i < finalPlan.size(); i++) {
                        if (cancelled.get()) {
                            markAborted(task);
                            return;
                        }
                        TaskStep step = finalPlan.get(i);
                        String label = step.getLabel();
                        String uiLabel = "第" + (i + 1) + "/" + finalPlan.size() + "步："
                                + (StrUtil.isNotBlank(label) ? label : step.getQuery());
                        sink.tryEmitNext(stageEvent("task_step", uiLabel,
                                Map.of("stepIndex", String.valueOf(i),
                                        "total", String.valueOf(finalPlan.size()),
                                        "stepType", step.getStepType())));

                        StepOutcome outcome = Mono.fromCallable(
                                        () -> executeStep(agent, session, req, step, documentRegistry, prepared))
                                .subscribeOn(Schedulers.boundedElastic())
                                .timeout(Duration.ofSeconds(stepTimeout))
                                .block();
                        if (outcome == null) {
                            throw new IllegalStateException("步骤执行超时");
                        }
                        outcomes.add(outcome);
                        allKbRefs.addAll(outcome.kbRefs);
                        allWebRefs.addAll(outcome.webRefs);
                        updateTaskProgress(task, i, outcomes);
                    }

                    if (cancelled.get()) {
                        markAborted(task);
                        return;
                    }

                    final List<KbDocumentResponse> allKbUniqueDocs = documentRegistry != null
                            ? documentRegistry.ordered() : List.of();
                    boolean sentenceCiteThisTurn = documentRegistry != null && documentRegistry.size() > 0;
                    AttachmentProcessingSummary summaryToEmit = null;
                    for (StepOutcome o : outcomes) {
                        if (o.attachmentSummary() != null) {
                            summaryToEmit = o.attachmentSummary();
                            break;
                        }
                    }
                    if (summaryToEmit != null) {
                        sink.tryEmitNext(event("attachment_summary", JSONUtil.toJsonStr(summaryToEmit)));
                    }

                    int aggregationTimeout = req.getAggregationTimeoutSeconds() != null
                            ? req.getAggregationTimeoutSeconds() : 300;
                    Flux<Map<String, String>> aggregation = buildAggregationFlux(
                            agent, session, req, outcomes, allKbRefs, allKbUniqueDocs, allWebRefs,
                            task, eventMessageId, start, summaryToEmit, sentenceCiteThisTurn, prepared)
                            .timeout(Duration.ofSeconds(aggregationTimeout));

                    Disposable disposable = aggregation.subscribe(
                            event -> sink.tryEmitNext(event),
                            error -> {
                                log.warn("[TaskOrchestrator] 定时任务汇总失败 taskId={} err={}",
                                        task.getId(), error.getMessage());
                                markAborted(task);
                                sink.tryEmitError(error);
                            },
                            () -> sink.tryEmitComplete());
                    aggregationRef.set(disposable);
                } catch (Exception e) {
                    log.warn("[TaskOrchestrator] 定时任务执行中止 taskId={}", task.getId(), e);
                    markAborted(task);
                    sink.tryEmitError(e);
                }
            });

            return sink.asFlux().doOnCancel(() -> {
                cancelled.set(true);
                markAborted(task);
                Disposable disposable = aggregationRef.get();
                if (disposable != null) {
                    disposable.dispose();
                }
            });
        });
    }

    // ==================== 单步执行 ====================

    private StepOutcome executeStep(AiAgent agent, AiChatSession session, TaskChatRequest req, TaskStep step,
                                    DocumentNumberRegistry documentRegistry, PreparedTurn prepared) {
        String type = step.getStepType();
        if ("answer".equals(type) || "retrieve_kb".equals(type)) {
            return runKbGrounded(agent, session, req, step, documentRegistry, prepared);
        }
        if ("web_search".equals(type)) {
            return runWebSearch(step);
        }
        // 未知类型：不产出，仅占位。
        log.warn("[TaskOrchestrator] 忽略未知步骤类型 {} query={}", type, step.getQuery());
        return new StepOutcome(step.getLabel(), type, "", List.of(), List.of(), List.of(), null);
    }

    private StepOutcome runKbGrounded(AiAgent agent, AiChatSession session, TaskChatRequest req, TaskStep step,
                                      DocumentNumberRegistry documentRegistry, PreparedTurn prepared) {
        String query = StrUtil.isNotBlank(step.getQuery()) ? step.getQuery().trim() : req.getMessage();
        List<Long> documentAttachmentIds = prepared == null
                ? req.getAttachmentIds() : prepared.documentAttachmentIds();
        ChatPipelineResult pipeline = chatTurnPipelineService.execute(
                agent, session.getId(), buildKbChatRequest(req, session.getId(), query, documentAttachmentIds),
                null, null, null, null, documentRegistry, documentAttachmentIds);
        String block = StrUtil.nullToEmpty(pipeline.getRetrievalContextBlock());
        // 不回退/重截检索块：pipeline 已按「模型上下文预算 + 附件独立预算槽」组装该块，
        // 且 attachmentSummary.files[].effectiveChars 已精确反映该块里每份附件的真实送入字数。
        // 任务编排再按头部截断会把排在后段的附件正文掐掉，导致「回显送入X、模型实收<X」——必须沿用原块。
        List<KbDocumentResponse> kbRefs = CollUtil.emptyIfNull(pipeline.getSearchResults());
        // 步骤级去重文档：保留在 StepOutcome 里供步骤统计/兼容；句末溯源的 [N] 映射改用全轮编号表。
        List<KbDocumentResponse> uniqueDocs = CollUtil.emptyIfNull(pipeline.getUniqueDocuments());
        String text = block;
        if (StrUtil.isBlank(text) && CollUtil.isNotEmpty(kbRefs)) {
            // 检索块为空但仍有命中，退化为拼接标题列表，供汇总时至少能引用。
            StringBuilder sb = new StringBuilder();
            for (KbDocumentResponse d : kbRefs) {
                sb.append("- ").append(StrUtil.blankToDefault(d.getTitle(), "(未命名文档)")).append("\n");
            }
            text = sb.toString();
        }
        return new StepOutcome(step.getLabel(), step.getStepType(), text, kbRefs, uniqueDocs, List.of(),
                pipeline.getAttachmentSummary());
    }

    private ChatRequest buildKbChatRequest(TaskChatRequest req, Long sessionId, String query,
                                           List<Long> documentAttachmentIds) {
        ChatRequest chatReq = new ChatRequest();
        chatReq.setUniqueKey(req.getUniqueKey());
        chatReq.setSessionId(sessionId);
        chatReq.setMessage(query);
        chatReq.setSelectedKnowledgeIds(req.getSelectedKnowledgeIds());
        chatReq.setEnableKnowledge(true);
        chatReq.setAiModelId(req.getAiModelId());
        chatReq.setAttachmentIds(documentAttachmentIds);
        // 任务模式每步用「新话题」，避免继承 Working Set；汇总阶段才有整体语境。
        chatReq.setConversationMode("new_topic");
        return chatReq;
    }

    private StepOutcome runWebSearch(TaskStep step) {
        List<WebSearchResult> results = CollUtil.emptyIfNull(
                webSearchHelper.search(step.getQuery(), null, null));
        StringBuilder sb = new StringBuilder();
        for (WebSearchResult r : results) {
            // 网络原文常自带 [1]/【1】 之类的引用标记，拼入 prompt 前剥离，避免模型照抄成知识库编号。
            // 仅净化提示词文本，references 事件与落库仍保留网页原文。
            String title = ChatContextAssembler.sanitizeWebTextForPrompt(
                    StrUtil.blankToDefault(r.getTitle(), ""));
            String snippet = ChatContextAssembler.sanitizeWebTextForPrompt(
                    StrUtil.blankToDefault(r.getSnippet(), ""));
            sb.append("- ").append(title).append("\n")
                    .append(snippet);
            if (StrUtil.isNotBlank(r.getUrl())) {
                sb.append("\n").append(r.getUrl());
            }
            sb.append("\n");
        }
        return new StepOutcome(step.getLabel(), step.getStepType(), sb.toString(), List.of(), List.of(), results, null);
    }

    // ==================== 汇总 ====================

    private Flux<Map<String, String>> buildAggregationFlux(AiAgent agent, AiChatSession session, TaskChatRequest req,
                                                           List<StepOutcome> outcomes,
                                                           List<KbDocumentResponse> allKbRefs,
                                                           List<KbDocumentResponse> allKbUniqueDocs,
                                                           List<WebSearchResult> allWebRefs,
                                                           AiChatTask task, Long eventMessageId, long start,
                                                           AttachmentProcessingSummary attachmentSummary,
                                                           boolean sentenceCiteThisTurn,
                                                           PreparedTurn prepared) {
        ChatModel chatModel = resolveChatModel(req.getAiModelId());
        // 对齐普通聊天：系统提示复用 agent 人设 + GFM Markdown 规范（而非那句薄模板），并带会话历史，
        // 否则放弃普通模式后格式/引用/指代理解会明显退化。
        // 句末溯源开启时，基础提示词第 4 条改写为「逐句标注」，与下方追加的标注规则保持一致，
        // 避免同一个 system prompt 里「不要插入引用标注」与「必须逐句标注」互相打架。
        String systemBase = systemPromptEnhancer.enhance(req,
                contextAssembler.buildAgentSystemBase(agent, sentenceCiteThisTurn));
        // 句末溯源：本轮实际送入了知识库文档时追加标注规则（基础提示词第 4 条已改写为逐句标注）。
        // 注意规则不清洗或重写各材料块的正文，只约束输出格式。
        if (sentenceCiteThisTurn) {
            systemBase = systemBase + ChatContextAssembler.buildSentenceCiteRule(CollUtil.isNotEmpty(allWebRefs));
        }
        List<Message> historyMessages = Boolean.TRUE.equals(req.getScheduledRound())
                ? List.of()
                : loadHistoryMessages(session, eventMessageId);

        // 材料区预算 = 模型完整上下文 − 系统提示 − 历史 − 输出预留，与 pipeline 组装检索块的口径一致
        // （附件字数已计入该预算），从而保证「回显的附件送入字数」必定完整进入最终 prompt，不多截。
        int maxContext = resolveContextBudget(req.getAiModelId());
        int historyChars = historyMessages.stream()
                .mapToInt(m -> m.getText() == null ? 0 : m.getText().length()).sum();
        int materialBudget = Math.max(0, maxContext - systemBase.length() - historyChars - 2000);
        String prompt = buildAggregationPrompt(req.getMessage(), outcomes, materialBudget);
        List<Message> messages = new ArrayList<>();
        messages.add(new SystemMessage(systemBase));
        messages.addAll(historyMessages);
        messages.add(new UserMessage(prompt));
        if (prepared != null && prepared.hasImages()) {
            messages = chatImageTurnPreparer.attachImages(messages, prepared.images());
        }

        // 上下文用量：对齐普通聊天在 complete 前发 context_usage（前端字数/token 计数依赖）。
        // 同时落库 context_usage_json，供历史消息重载时恢复上下文占用指示。
        ContextUsage contextUsage = buildContextUsage(messages, req.getAiModelId());
        Map<String, String> contextUsageEvent = buildContextUsageEvent(contextUsage, eventMessageId);

        AtomicReference<StringBuilder> fullTextRef = new AtomicReference<>(new StringBuilder());
        AtomicReference<String> lastReasoningFull = new AtomicReference<>("");
        AtomicBoolean thinkOpened = new AtomicBoolean(false);
        AtomicBoolean thinkClosed = new AtomicBoolean(false);
        AtomicBoolean completeSent = new AtomicBoolean(false);
        AtomicInteger chunkIndex = new AtomicInteger(0);
        AtomicReference<String> lastProcessedChunk = new AtomicReference<>("");

        Flux<Map<String, String>> chunkFlux = chatModel.stream(new Prompt(messages))
                .publishOn(Schedulers.boundedElastic(), 1)
                .concatMap(cr -> mapChunk(cr, fullTextRef, lastReasoningFull, thinkOpened, thinkClosed,
                        completeSent, chunkIndex, lastProcessedChunk, task, allKbRefs, allKbUniqueDocs,
                        allWebRefs, eventMessageId, start, contextUsageEvent, contextUsage, attachmentSummary,
                        sentenceCiteThisTurn))
                .doFinally(s -> {
                    if (s == SignalType.CANCEL) {
                        markAborted(task);
                    }
                });

        return chunkFlux
                .concatWith(Flux.defer(() -> Flux.fromIterable(buildTerminalEvents(
                        fullTextRef, completeSent, task, allKbRefs, allKbUniqueDocs, allWebRefs, eventMessageId,
                        start, contextUsageEvent, contextUsage, attachmentSummary, sentenceCiteThisTurn))))
                .doOnComplete(() -> log.info("[TaskOrchestrator] 任务 taskId={} 完成", task.getId()));
    }

    /** 加载会话历史（按 message_order 时间正序、最近的 50 条；排除本次用户消息），供聚合回答理解指代与语境。 */
    private List<Message> loadHistoryMessages(AiChatSession session, Long excludeMessageId) {
        if (session == null || session.getId() == null) {
            return List.of();
        }
        List<AiChatMessage> desc = aiChatMessageMapper.selectList(
                new LambdaQueryWrapper<AiChatMessage>()
                        .eq(AiChatMessage::getSessionId, session.getId())
                        .orderByDesc(AiChatMessage::getMessageOrder)
                        .last("LIMIT 50"));
        List<Message> messages = new ArrayList<>();
        for (int i = desc.size() - 1; i >= 0; i--) {
            AiChatMessage m = desc.get(i);
            if (m == null || StrUtil.isBlank(m.getContent())) {
                continue;
            }
            if (excludeMessageId != null && excludeMessageId.equals(m.getId())) {
                continue;
            }
            if ("user".equals(m.getRole())) {
                messages.add(new UserMessage(m.getContent()));
            } else if ("assistant".equals(m.getRole())) {
                messages.add(new AssistantMessage(m.getContent()));
            }
        }
        return messages;
    }

    /** 计算本轮上下文用量：usedChars/maxChars/usedTokens/percent（与 AiChatServiceImpl 同口径）。 */
    private ContextUsage buildContextUsage(List<Message> messages, Long aiModelId) {
        if (messages == null || messages.isEmpty()) {
            return null;
        }
        int usedChars = 0;
        for (Message m : messages) {
            String t = m.getText();
            if (t != null) {
                usedChars += t.length();
            }
        }
        int maxChars = Math.max(1, resolveContextBudget(aiModelId));
        int usedTokens = tokenEstimator.estimateMessages(messages);
        int percent = (int) Math.min(100, (long) usedChars * 100 / maxChars);
        return ContextUsage.builder()
                .usedChars(usedChars)
                .maxChars(maxChars)
                .usedTokens(usedTokens)
                .percent(percent)
                .build();
    }

    /** 构建 context_usage SSE 事件：回显本轮 prompt 占模型上下文预算的百分比（与 AiChatServiceImpl 同口径）。 */
    private Map<String, String> buildContextUsageEvent(ContextUsage u, Long messageId) {
        if (u == null) {
            return null;
        }
        try {
            cn.hutool.json.JSONObject d = JSONUtil.createObj()
                    .set("messageId", messageId)
                    .set("usedChars", u.getUsedChars())
                    .set("maxChars", u.getMaxChars())
                    .set("usedTokens", u.getUsedTokens())
                    .set("percent", u.getPercent());
            return event("context_usage", d.toString());
        } catch (Exception e) {
            log.warn("[TaskOrchestrator] 构建 context_usage 事件失败", e);
            return null;
        }
    }

    private Flux<Map<String, String>> mapChunk(ChatResponse cr, AtomicReference<StringBuilder> fullTextRef,
                                               AtomicReference<String> lastReasoningFull,
                                               AtomicBoolean thinkOpened, AtomicBoolean thinkClosed,
                                               AtomicBoolean completeSent, AtomicInteger chunkIndex,
                                               AtomicReference<String> lastProcessedChunk,
                                               AiChatTask task, List<KbDocumentResponse> allKbRefs,
                                               List<KbDocumentResponse> allKbUniqueDocs,
                                               List<WebSearchResult> allWebRefs, Long eventMessageId, long start,
                                               Map<String, String> contextUsageEvent, ContextUsage contextUsage,
                                               AttachmentProcessingSummary attachmentSummary,
                                               boolean sentenceCiteThisTurn) {
        if (cr == null || cr.getResult() == null || cr.getResult().getOutput() == null) {
            return Flux.empty();
        }
        if (!(cr.getResult().getOutput() instanceof AssistantMessage)) {
            return Flux.empty();
        }
        AssistantMessage assistantMessage = (AssistantMessage) cr.getResult().getOutput();
        String text = assistantMessage.getText();
        String rcStr = extractReasoningDelta(assistantMessage, lastReasoningFull);
        Map<String, String> thinkEvent = null;
        if (rcStr != null) {
            String thinkDelta = rcStr;
            if (thinkOpened.compareAndSet(false, true)) {
                thinkDelta = "<thinking>" + thinkDelta;
            }
            chunkIndex.incrementAndGet();
            appendToFullText(fullTextRef, thinkDelta);
            thinkEvent = event("think", "{\"content\":\"" + escapeJson(thinkDelta) + "\"}");
        }
        if ((text == null || text.isEmpty()) && hasFinishReason(cr)) {
            return withThink(thinkEvent, Flux.fromIterable(buildTerminalEvents(
                    fullTextRef, completeSent, task, allKbRefs, allKbUniqueDocs, allWebRefs, eventMessageId, start,
                    contextUsageEvent, contextUsage, attachmentSummary, sentenceCiteThisTurn)));
        }
        if (text == null || text.isEmpty()) {
            return thinkEvent != null ? Flux.just(thinkEvent) : Flux.empty();
        }

        // 去掉 toString 拼接的 metadata 尾巴。
        int metaIndex = text.indexOf(", metadata=");
        if (metaIndex < 0) {
            metaIndex = text.indexOf(",metadata=");
        }
        if (metaIndex > 0) {
            text = text.substring(0, metaIndex).trim();
        }

        // 首个正文 delta 到达：若此前发过思考开标签，须先把闭合标签写入 fullTextRef 并上抛，
        // 否则完整正文会变成「思考...正文</think>」（闭标签在正文之后），complete 回传后前端
        // parseThinkBlocks 的非贪婪匹配会把正文开头吞进思考块、正文首字丢失。与 AiChatServiceImpl 同序。
        boolean isFirstAnswerChunk = thinkOpened.get() && thinkClosed.compareAndSet(false, true);
        if (isFirstAnswerChunk) {
            appendToFullText(fullTextRef, "</thinking>");
        }

        String existingText = fullTextRef.get().toString();
        boolean isDuplicate = false;
        if (!hasFinishReason(cr)) {
            if (text.equals(lastProcessedChunk.get())) {
                isDuplicate = true;
            } else if (existingText.endsWith(text) && text.length() > 20) {
                isDuplicate = true;
            } else if (existingText.length() > 50 && text.length() > existingText.length()
                    && text.startsWith(existingText)) {
                text = text.substring(existingText.length());
            }
        }
        if (isDuplicate) {
            return thinkEvent != null ? Flux.just(thinkEvent) : Flux.empty();
        }

        chunkIndex.incrementAndGet();
        appendToFullText(fullTextRef, text);
        lastProcessedChunk.set(text);

        String chunkData = "{\"content\":\"" + escapeJson(text) + "\",\"messageId\":\"" + eventMessageId + "\"}";
        Flux<Map<String, String>> chunkFluxItem = Flux.just(event("chunk", chunkData));
        if (isFirstAnswerChunk) {
            // 闭合思考块：先发闭合标签 chunk，再发正文，与 fullTextRef 写入顺序一致。
            chunkFluxItem = Flux.just(event("chunk", "{\"content\":\"" + escapeJson("</thinking>") + "\"}"))
                    .concatWith(chunkFluxItem);
        }
        Flux<Map<String, String>> chunkWithThink = thinkEvent != null
                ? Flux.just(thinkEvent).concatWith(chunkFluxItem)
                : chunkFluxItem;
        if (hasFinishReason(cr)) {
            return chunkWithThink.concatWith(Flux.fromIterable(buildTerminalEvents(
                    fullTextRef, completeSent, task, allKbRefs, allKbUniqueDocs, allWebRefs, eventMessageId, start,
                    contextUsageEvent, contextUsage, attachmentSummary, sentenceCiteThisTurn)));
        }
        return chunkWithThink;
    }

    private Flux<Map<String, String>> withThink(Map<String, String> thinkEvent, Flux<Map<String, String>> rest) {
        return thinkEvent != null ? Flux.just(thinkEvent).concatWith(rest) : rest;
    }

    /** 构建 references + context_usage + complete（一次性，completeSent 防双发），并把摘要/引用等富字段落库。 */
    private List<Map<String, String>> buildTerminalEvents(AtomicReference<StringBuilder> fullTextRef,
                                                          AtomicBoolean completeSent, AiChatTask task,
                                                          List<KbDocumentResponse> allKbRefs,
                                                          List<KbDocumentResponse> allKbUniqueDocs,
                                                          List<WebSearchResult> allWebRefs,
                                                          Long eventMessageId, long start,
                                                          Map<String, String> contextUsageEvent,
                                                          ContextUsage contextUsage,
                                                          AttachmentProcessingSummary attachmentSummary,
                                                          boolean sentenceCiteThisTurn) {
        List<Map<String, String>> events = new ArrayList<>();
        if (!completeSent.compareAndSet(false, true)) {
            return events;
        }
        // references：与流式 references 事件、落库 references_json 同源，保证重载（切会话/刷新）后引用不丢。
        List<Map<String, Object>> refs = buildReferencesList(allKbRefs, allWebRefs);
        String referencesJson = refs.isEmpty() ? null : JSONUtil.toJsonStr(refs);
        String documentIds = buildDocumentIds(allKbRefs);
        String attachmentSummaryJson = attachmentSummary != null ? JSONUtil.toJsonStr(attachmentSummary) : null;
        String contextUsageJson = contextUsage != null ? JSONUtil.toJsonStr(contextUsage) : null;
        int usedWebSearchVal = CollUtil.isNotEmpty(allWebRefs) ? 1 : 0;
        try {
            // context_usage：对齐普通聊天，在收尾前把本轮 prompt 占模型上下文预算的百分比上报前端。
            if (contextUsageEvent != null) {
                events.add(contextUsageEvent);
            }
            ReplyResult reply = finalizeReply(fullTextRef, allKbUniqueDocs, sentenceCiteThisTurn);
            if (!refs.isEmpty()) {
                Map<String, Object> refData = new LinkedHashMap<>();
                refData.put("messageId", eventMessageId);
                refData.put("references", refs);
                if (CollUtil.isNotEmpty(reply.sentenceRefs)) {
                    refData.put("sentenceRefs", reply.sentenceRefs);
                }
                events.add(event("references", JSONUtil.toJsonStr(refData)));
            }

            // 终态闸门：仅当 ai_chat_task 仍为 running 时才插入 assistant 消息并置 done；
            // 若已被超时清理置 aborted，则不得晚写回答。
            boolean persisted = persistAndFinish(task, reply.content, referencesJson, documentIds,
                    attachmentSummaryJson, contextUsageJson, usedWebSearchVal, reply.sentenceRefsJson);
            if (!persisted) {
                events.addAll(buildErrorAndComplete(eventMessageId, "任务已中止，回答未落库"));
                return events;
            }
            events.add(event("complete", JSONUtil.toJsonStr(Map.of(
                    "messageId", eventMessageId,
                    "status", "completed",
                    "metadata", Map.of("model", "chat", "tokens", Math.max(0, reply.content.length()),
                            "duration", Math.max(0, System.currentTimeMillis() - start)),
                    "content", reply.content))));
        } catch (Exception e) {
            log.error("[TaskOrchestrator] 构建收尾事件失败", e);
            events.addAll(buildErrorAndComplete(eventMessageId,
                    "任务收尾失败：" + StrUtil.blankToDefault(e.getMessage(), "未知错误")));
        }
        return events;
    }

    /** 答案定稿：解析句末溯源标注，产出清洗后正文 + 句级引用（无标注时降级为原正文）。 */
    private ReplyResult finalizeReply(AtomicReference<StringBuilder> fullTextRef,
                                      List<KbDocumentResponse> uniqueDocs, boolean sentenceCiteThisTurn) {
        ensureThinkClosed(fullTextRef);
        String content = fullTextRef.get().toString().trim();
        content = content.replaceAll(",\\s*metadata=\\{[^}]*\\}", "");
        List<SentenceRef> sentenceRefs = List.of();
        if (sentenceCiteThisTurn && StrUtil.isNotBlank(content)) {
            try {
                CitationResult citation = sentenceCitationParser.parse(content, uniqueDocs);
                content = citation.getCleanContent();
                sentenceRefs = citation.getSentenceRefs();
            } catch (Exception e) {
                log.warn("[TaskOrchestrator] 句末溯源解析失败，降级为原正文: {}", e.getMessage());
            }
        }
        String sentenceRefsJson = CollUtil.isNotEmpty(sentenceRefs) ? JSONUtil.toJsonStr(sentenceRefs) : null;
        return new ReplyResult(content, sentenceRefs, sentenceRefsJson);
    }

    /** 终态闸门落库：委托独立事务服务，返回是否真正写入。 */
    private boolean persistAndFinish(AiChatTask task, String content, String referencesJson, String documentIds,
                                     String attachmentSummaryJson, String contextUsageJson, Integer usedWebSearch,
                                     String sentenceRefsJson) {
        return chatTaskTerminalService.finishIfRunning(task.getId(), content, referencesJson, documentIds,
                attachmentSummaryJson, contextUsageJson, usedWebSearch, sentenceRefsJson);
    }

    // ==================== 工具方法 ====================

    private ChatModel resolveChatModel(Long aiModelId) {
        Object model = modelManager.getChatModel(aiModelId);
        if (!(model instanceof ChatModel cm)) {
            throw new IllegalStateException("当前模型不是 ChatModel 类型");
        }
        return cm;
    }

    /**
     * 解析该对话模型的上下文预算（字符数）。aiModelId 为空时由 {@link ModelManager}
     * 对默认 Chat 模型解析（如 glm-5.2 为 300000），从而让携带附件/多文件的检索块不被
     * 一个过小的固定上限掐断——这正是「上传两个文件、模型只拿到一个」的根因。
     */
    private int resolveContextBudget(Long aiModelId) {
        try {
            int v = modelManager.getChatModelMaxContextChars(aiModelId);
            if (v > 0) {
                return v;
            }
        } catch (Exception e) {
            log.warn("[TaskOrchestrator] 解析模型上下文预算失败，回落默认值: {}", e.getMessage());
        }
        return DEFAULT_CONTEXT_BUDGET_CHARS;
    }

    /**
     * 拼接汇总 prompt。materialBudgetChars 为材料区总预算（= 模型上下文 − 系统 − 历史 − 输出预留），
     * 对全部材料总量做硬上限。为与前端「原始→送入」回显一致，不把单个材料块按头部截断
     * （附件排在后段，头部截断会掐掉附件正文）；而是整块保留、整块省略。
     * 由于携带附件时首个步骤必为检索附件/知识库的 retrieve_kb（TaskPlanner/编排器保证），首块已含
     * 全部附件正文，省略后续块不影响回显的附件送入量。
     */
    private String buildAggregationPrompt(String userMessage, List<StepOutcome> outcomes, int materialBudgetChars) {
        StringBuilder sb = new StringBuilder();
        sb.append("用户问题：\n").append(StrUtil.nullToEmpty(userMessage).trim()).append("\n\n");
        sb.append("下面是为解决该问题多步检索到的材料：\n");
        int remaining = Math.max(materialBudgetChars, 0);
        int idx = 1;
        boolean truncated = false;
        boolean[] attachmentSeen = {false};
        for (StepOutcome o : outcomes) {
            if (StrUtil.isBlank(o.textBlock)) {
                continue;
            }
            String label = "【材料" + idx + " · " + StrUtil.blankToDefault(o.label, o.stepType) + "】\n";
            String material = dedupeMaterial(o.textBlock, attachmentSeen).trim();
            int perMaterialCap = remaining - label.length() - 2;
            if (material.length() > perMaterialCap) {
                if (idx == 1) {
                    // 首块（通常含全部附件正文）即便超预算也保留头部，避免整段丢失附件内容。
                    material = material.substring(0, Math.max(0, perMaterialCap))
                            + "\n…（材料过长已按上下文预算截断）";
                    sb.append(label).append(material).append("\n\n");
                    idx++;
                    truncated = true;
                    break;
                }
                // 后续块超预算：整块省略，而不是切成残片丢失语义（附件已在首块保留）。
                truncated = true;
                break;
            }
            sb.append(label).append(material).append("\n\n");
            remaining -= label.length() + material.length() + 2;
            idx++;
        }
        if (idx == 1) {
            sb.append("（未检索到可用材料，请基于你的知识回答，并注明这一点。）\n");
        } else if (truncated) {
            sb.append("（后续检索材料因上下文预算过长已省略。）\n");
        }
        return sb.toString();
    }

    /**
     * 单步检索块去重：同一批用户附件会在每个 retrieve_kb 步的检索块里以「【附件】filename」重复注入。
     * 这里把附件段（【本轮参考资料 — 用户上传附件】到参考尾部）仅在首次出现时保留，后续步骤只留各自的
     * KB/联网命中段，避免同一附件正文多次进入聚合 prompt 撑长上下文、浪费 token。
     */
    private String dedupeMaterial(String block, boolean[] attachmentSeen) {
        if (StrUtil.isBlank(block)) {
            return block;
        }
        String marker = "【本轮参考资料 — 用户上传附件】";
        int attIdx = block.indexOf(marker);
        if (attIdx < 0) {
            return block;
        }
        String nonAttPart = block.substring(0, attIdx);
        if (attachmentSeen[0]) {
            return nonAttPart;
        }
        // 定位附件段结束：参考索引尾部「请结合上述参考资料…」或「【硬性要求】…」（att-only 情形），
        // 找不到再回退到「---」分隔符，保证把重复的附件正文剔除干净。
        int cut = block.indexOf("请结合上述参考资料", attIdx);
        int hardReqIdx = block.indexOf("【硬性要求】", attIdx);
        if (hardReqIdx >= 0 && (cut < 0 || hardReqIdx < cut)) {
            cut = hardReqIdx;
        }
        if (cut < 0) {
            cut = block.indexOf("---", attIdx);
        }
        String attPart = cut >= 0 ? block.substring(attIdx, cut) : block.substring(attIdx);
        attachmentSeen[0] = true;
        return nonAttPart + attPart;
    }

    private void updateTaskProgress(AiChatTask task, int stepIndex, List<StepOutcome> outcomes) {
        AiChatTask update = new AiChatTask();
        update.setId(task.getId());
        update.setStepIndex(stepIndex);
        List<Map<String, Object>> rows = new ArrayList<>();
        for (StepOutcome o : outcomes) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("stepType", o.stepType);
            row.put("label", o.label);
            row.put("text", o.textBlock);
            row.put("kbRefs", o.kbRefs.size());
            row.put("webRefs", o.webRefs.size());
            rows.add(row);
        }
        update.setStepResultsJson(JSONUtil.toJsonStr(rows));
        aiChatTaskMapper.updateById(update);
    }

    private void markAborted(AiChatTask task) {
        try {
            // 仅 running → aborted，避免竞态下把已 done 的任务覆盖成 aborted。
            LambdaUpdateWrapper<AiChatTask> wrapper = new LambdaUpdateWrapper<AiChatTask>()
                    .eq(AiChatTask::getId, task.getId())
                    .eq(AiChatTask::getStatus, "running");
            AiChatTask update = new AiChatTask();
            update.setStatus("aborted");
            aiChatTaskMapper.update(update, wrapper);
        } catch (Exception e) {
            log.warn("[TaskOrchestrator] 标记任务 aborted 失败 taskId={}", task.getId(), e);
        }
    }

    private static void appendToFullText(AtomicReference<StringBuilder> ref, String delta) {
        StringBuilder cur = ref.get();
        StringBuilder next = new StringBuilder(cur).append(delta);
        while (!ref.compareAndSet(cur, next)) {
            cur = ref.get();
            next = new StringBuilder(cur).append(delta);
        }
    }

    private static void ensureThinkClosed(AtomicReference<StringBuilder> ref) {
        String content = ref.get().toString();
        if (content.contains("<thinking>") && !content.contains("</thinking>")) {
            appendToFullText(ref, "</thinking>");
        }
    }

    private static Map<String, String> event(String eventType, String data) {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("eventType", eventType);
        m.put("data", data);
        return m;
    }

    private static Map<String, String> stageEvent(String step, String label, Map<String, String> data) {
        Map<String, Object> d = new LinkedHashMap<>();
        d.put("step", step);
        d.put("label", label);
        if (data != null) {
            d.putAll(data);
        }
        return event("stage", JSONUtil.toJsonStr(d));
    }

    private static Map<String, String> planToData(List<TaskStep> plan) {
        List<Map<String, Object>> arr = new ArrayList<>();
        for (TaskStep s : plan) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("stepType", s.getStepType());
            m.put("query", s.getQuery());
            m.put("label", s.getLabel());
            arr.add(m);
        }
        return Map.of("steps", JSONUtil.toJsonStr(arr));
    }

    private static List<Map<String, String>> buildErrorAndComplete(Long messageId, String message) {
        List<Map<String, String>> events = new ArrayList<>();
        events.add(event("error", JSONUtil.toJsonStr(Map.of("code", "STREAM_ERROR", "message", message))));
        Map<String, Object> completeData = new LinkedHashMap<>();
        if (messageId != null) {
            completeData.put("messageId", messageId);
        }
        completeData.put("status", "failed");
        completeData.put("metadata", Map.of("model", "chat", "tokens", 0, "duration", 0));
        completeData.put("content", "");
        completeData.put("errorMessage", message);
        events.add(event("complete", JSONUtil.toJsonStr(completeData)));
        return events;
    }

    /** 构建参考文献列表（知识库 + 联网），与普通聊天 references_json 落库格式一致（带 quote/pageNumber 供前端高亮定位）。 */
    private List<Map<String, Object>> buildReferencesList(List<KbDocumentResponse> kbRefs, List<WebSearchResult> webRefs) {
        List<Map<String, Object>> refs = new ArrayList<>();
        for (KbDocumentResponse d : CollUtil.emptyIfNull(kbRefs)) {
            refs.add(kbReferenceToMap(d));
        }
        for (WebSearchResult w : CollUtil.emptyIfNull(webRefs)) {
            Map<String, Object> m = new HashMap<>();
            m.put("documentId", "");
            m.put("documentName", StrUtil.blankToDefault(w.getTitle(), ""));
            m.put("snippet", StrUtil.blankToDefault(w.getSnippet(), ""));
            m.put("url", StrUtil.blankToDefault(w.getUrl(), ""));
            m.put("sourceType", "web");
            refs.add(m);
        }
        return refs;
    }

    /** 由知识库引用抽取去重后的 documentIds（逗号分隔），供 ai_chat_message.document_ids 落库（同文档多片段只留一次）。 */
    private String buildDocumentIds(List<KbDocumentResponse> kbRefs) {
        if (CollUtil.isEmpty(kbRefs)) {
            return null;
        }
        Set<String> ids = new LinkedHashSet<>();
        for (KbDocumentResponse d : kbRefs) {
            if (d.getDocumentId() != null) {
                ids.add(String.valueOf(d.getDocumentId()));
            }
        }
        return ids.isEmpty() ? null : String.join(",", ids);
    }

    private static Map<String, Object> kbReferenceToMap(KbDocumentResponse doc) {
        Map<String, Object> m = new HashMap<>();
        m.put("documentId", doc.getDocumentId() != null ? String.valueOf(doc.getDocumentId()) : "");
        m.put("documentName", StrUtil.blankToDefault(doc.getTitle(), ""));
        String content = stripTitlePrefix(doc.getContent(), doc.getTitle());
        m.put("snippet", content != null ? content.substring(0, Math.min(200, content.length())) : "");
        m.put("quote", content != null ? content.substring(0, Math.min(500, content.length())) : "");
        m.put("pageNumber", doc.getPageNumber() != null ? doc.getPageNumber() : 0);
        m.put("sourceType", "kb");
        m.put("score", 0.95);
        return m;
    }

    private static String stripTitlePrefix(String content, String title) {
        if (content == null || StrUtil.isBlank(title)) {
            return content;
        }
        String prefix = "标题：" + title + "\n";
        return content.startsWith(prefix) ? content.substring(prefix.length()) : content;
    }

    private static String escapeJson(String text) {
        if (text == null) {
            return "";
        }
        return text.replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\n", "\\n")
                .replace("\r", "\\r")
                .replace("\t", "\\t");
    }

    private static boolean hasFinishReason(ChatResponse cr) {
        if (cr == null) {
            return false;
        }
        try {
            return cr.hasFinishReasons(FINISH_REASONS);
        } catch (Exception e) {
            return false;
        }
    }

    private static String extractReasoningDelta(AssistantMessage assistantMessage,
                                                AtomicReference<String> lastReasoningFull) {
        String raw = extractReasoningRaw(assistantMessage.getMetadata());
        if (raw == null) {
            raw = extractReasoningFromToString(assistantMessage.toString(), lastReasoningFull);
        }
        if (raw == null) {
            return null;
        }
        return diffReasoning(raw, lastReasoningFull);
    }

    private static String diffReasoning(String raw, AtomicReference<String> lastReasoningFull) {
        String prev = lastReasoningFull.get();
        if (!prev.isEmpty() && raw.length() >= prev.length() && raw.startsWith(prev)) {
            String delta = raw.substring(prev.length());
            lastReasoningFull.set(raw);
            return delta.isEmpty() ? null : delta;
        }
        if (!prev.isEmpty() && raw.equals(prev)) {
            return null;
        }
        if (!prev.isEmpty() && prev.endsWith(raw)) {
            return null;
        }
        lastReasoningFull.updateAndGet(p -> p + raw);
        return raw;
    }

    private static String extractReasoningRaw(Map<String, Object> md) {
        if (md == null || md.isEmpty()) {
            return null;
        }
        Object rc = md.get("reasoningContent");
        if (rc == null) {
            rc = md.get("reasoning_content");
        }
        if (rc == null) {
            rc = md.get("reasoning");
        }
        if (rc == null) {
            rc = md.get("reasoning_text");
        }
        if (rc == null) {
            return null;
        }
        String s = String.valueOf(rc);
        return s.isEmpty() || "null".equals(s) ? null : s;
    }

    private static String extractReasoningFromToString(String toString, AtomicReference<String> lastReasoningFull) {
        if (toString == null || !toString.contains("reasoningContent")) {
            return null;
        }
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("reasoningContent=([^,\\}\\]]*)")
                .matcher(toString);
        if (!m.find()) {
            return null;
        }
        String raw = m.group(1).trim();
        if (raw.isEmpty() || "null".equals(raw)) {
            return null;
        }
        return diffReasoning(raw, lastReasoningFull);
    }

    /** 单步执行产物。 */
    private record StepOutcome(String label, String stepType, String textBlock,
                               List<KbDocumentResponse> kbRefs, List<KbDocumentResponse> uniqueDocs,
                               List<WebSearchResult> webRefs,
                               AttachmentProcessingSummary attachmentSummary) {}

    /** 答案定稿产物：清洗后正文 + 句级引用（列表与 JSON 双形态，供事件/落库复用）。 */
    private record ReplyResult(String content, List<SentenceRef> sentenceRefs, String sentenceRefsJson) {}
}
