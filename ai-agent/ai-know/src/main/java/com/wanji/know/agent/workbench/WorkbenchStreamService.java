package com.wanji.know.agent.workbench;

import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONUtil;
import com.wanji.common.exception.ServiceException;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.wanji.know.chat.ChatPipelineResult;
import com.wanji.know.chat.ChatTurnPipelineService;
import com.wanji.know.chat.ContextUsage;
import com.wanji.know.chat.capability.ChatModelCapability;
import com.wanji.know.chat.capability.ChatModelCapabilityResolver;
import com.wanji.know.chat.context.ChatTokenEstimator;
import com.wanji.know.chat.image.ImageMediaSupport;
import com.wanji.know.domain.AiAgent;
import com.wanji.know.domain.AiChatMessage;
import com.wanji.know.domain.AiChatSession;
import com.wanji.know.dto.request.ChatRequest;
import com.wanji.know.dto.workbench.GeneralWorkContext;
import com.wanji.know.dto.response.KbDocumentResponse;
import com.wanji.know.dto.response.WebSearchResult;
import com.wanji.know.dto.workbench.WorkbenchArtifactView;
import com.wanji.know.dto.workbench.WorkbenchChatRequest;
import com.wanji.know.mapper.AiAgentMapper;
import com.wanji.know.schedule.ScheduleActor;
import com.wanji.know.schedule.ScheduleProperties;
import com.wanji.know.schedule.ScheduleProposalService;
import com.wanji.know.service.IGeneralAgentConfigService;
import com.wanji.know.model.ModelManager;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springaicommunity.agent.tools.FileSystemTools;
import org.springaicommunity.agent.tools.ShellTools;
import org.springaicommunity.agent.tools.SkillsTool;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.content.Media;
import org.springframework.ai.support.ToolCallbacks;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Sinks;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Function;
import java.util.regex.Pattern;

/**
 * 工作台流式执行：复用智能体 RAG/联网/附件，装配技能与工具，处理产物。
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class WorkbenchStreamService {

    private final WorkbenchProperties properties;

    private final WorkbenchSessionService sessionService;

    private final WorkbenchSkillService skillService;

    private final WorkbenchArtifactService artifactService;

    private final WorkbenchMcpService mcpService;

    private final WorkbenchRunRegistry runRegistry;

    private final WorkbenchRunAuditService auditService;

    private final WorkbenchPaths paths;

    private final ModelManager modelManager;

    private final ChatTurnPipelineService chatTurnPipelineService;

    private final ChatTokenEstimator tokenEstimator;

    private final ChatModelCapabilityResolver capabilityResolver;

    private final AiAgentMapper aiAgentMapper;

    private final WorkbenchAttachmentStagingService attachmentStagingService;

    private final ImageMediaSupport imageSupport;

    private final IGeneralAgentConfigService generalAgentConfigService;

    private final WorkbenchModelConfigResolver modelConfigResolver;

    private final ScheduleProposalService scheduleProposalService;

    private final ScheduleProperties scheduleProperties;

    private final Map<String, Semaphore> userSemaphores = new ConcurrentHashMap<>();

    private final Map<String, ResizableSemaphore> generalUserSemaphores = new ConcurrentHashMap<>();

    private Semaphore globalSemaphore;

    private volatile ResizableSemaphore generalGlobalSemaphore;

    @PostConstruct
    void initConcurrencyLimit() {
        globalSemaphore = new Semaphore(Math.max(1, properties.getMaxConcurrentRuns()));
    }

    /** 服务端驱动入口（定时任务等无交互客户端）：不参与客户端断开租约巡检。 */
    public Flux<Map<String, String>> stream(WorkbenchChatRequest req, String userKey,
            Long webSearchUserId, Long webSearchDeptId) {
        return stream(req, userKey, webSearchUserId, webSearchDeptId, null, false, false);
    }

    /**
     * 工作台流式执行入口。
     *
     * @param scheduleActor          交互式入口传入的登录身份快照；定时 Runner 与旧调用传 null
     * @param allowScheduleCreation  仅控制器手动工作流传 true；默认 false，防止 Runner 递归创建
     */
    public Flux<Map<String, String>> stream(WorkbenchChatRequest req, String userKey,
            Long webSearchUserId, Long webSearchDeptId,
            ScheduleActor scheduleActor, boolean allowScheduleCreation) {
        return stream(req, userKey, webSearchUserId, webSearchDeptId,
                scheduleActor, allowScheduleCreation, true);
    }

    private Flux<Map<String, String>> stream(WorkbenchChatRequest req, String userKey,
            Long webSearchUserId, Long webSearchDeptId,
            ScheduleActor scheduleActor, boolean allowScheduleCreation, boolean clientBound) {
        if (!properties.isEnabled()) {
            return Flux.just(errorEvent("WORKBENCH_DISABLED", "工作台未启用"));
        }
        if (!tryAcquire(userKey)) {
            return Flux.just(errorEvent("WORKBENCH_BUSY", "当前任务较多，请稍后再试"));
        }
        AtomicBoolean released = new AtomicBoolean(false);
        return Flux.defer(() -> doStream(req, userKey, webSearchUserId, webSearchDeptId, null,
                scheduleActor, allowScheduleCreation, clientBound))
            .onErrorResume(e -> {
                log.error("工作台流式执行失败 sessionId={}", req == null ? null : req.getSessionId(), e);
                return Flux.just(errorEvent("WORKBENCH_ERROR", safe(e.getMessage())));
            })
            .doFinally(signal -> {
                if (released.compareAndSet(false, true)) {
                    release(userKey);
                }
            });
    }

    /**
     * GENERAL 工作模式入口：并发许可由控制器预占，stream 不再二次 tryAcquire。
     */
    public Flux<Map<String, String>> streamGeneral(WorkbenchChatRequest req, GeneralWorkContext context,
            Long webSearchUserId, Long webSearchDeptId) {
        return streamGeneral(req, context, webSearchUserId, webSearchDeptId, null, false, false);
    }

    /**
     * GENERAL 工作模式入口（显式身份与定时任务提议开关）。
     */
    public Flux<Map<String, String>> streamGeneral(WorkbenchChatRequest req, GeneralWorkContext context,
            Long webSearchUserId, Long webSearchDeptId,
            ScheduleActor scheduleActor, boolean allowScheduleCreation) {
        return streamGeneral(req, context, webSearchUserId, webSearchDeptId,
                scheduleActor, allowScheduleCreation, true);
    }

    private Flux<Map<String, String>> streamGeneral(WorkbenchChatRequest req, GeneralWorkContext context,
            Long webSearchUserId, Long webSearchDeptId,
            ScheduleActor scheduleActor, boolean allowScheduleCreation, boolean clientBound) {
        if (context == null) {
            return Flux.just(errorEvent("WORKBENCH_BAD_REQUEST", "工作模式上下文不能为空"));
        }
        String userKey = context.principal().getUsername();
        return Flux.defer(() -> doStream(req, userKey, webSearchUserId, webSearchDeptId, context,
                scheduleActor, allowScheduleCreation, clientBound))
            .onErrorResume(e -> {
                log.error("工作模式流式执行失败 sessionId={}", req == null ? null : req.getSessionId(), e);
                return Flux.just(errorEvent("WORKBENCH_ERROR", safe(e.getMessage())));
            })
            .doFinally(signal -> releaseGeneral(userKey));
    }

    /** 控制器在创建 SseEmitter 前调用；失败返回 HTTP 429。 */
    public boolean tryAcquireGeneral(String userKey) {
        Semaphore global = generalGlobal();
        if (!global.tryAcquire()) {
            return false;
        }
        int capacity = Math.max(1, generalAgentConfigService.getConfig().getWorkModeMaxConcurrentRuns() == null
                ? 1 : generalAgentConfigService.getConfig().getWorkModeMaxConcurrentRuns());
        ResizableSemaphore user = generalUserSemaphores.computeIfAbsent(
                userKey == null ? "anonymous" : userKey, key -> new ResizableSemaphore(capacity));
        user.setCapacity(capacity);
        if (!user.tryAcquire()) {
            global.release();
            return false;
        }
        return true;
    }

    public void releaseGeneral(String userKey) {
        Semaphore global = generalGlobal();
        global.release();
        ResizableSemaphore user = generalUserSemaphores.get(userKey == null ? "anonymous" : userKey);
        if (user != null) {
            user.release();
        }
    }

    private ResizableSemaphore generalGlobal() {
        Integer configured = generalAgentConfigService.getConfig().getWorkModeGlobalMaxConcurrentRuns();
        int capacity = Math.max(1, configured == null ? 10 : configured);
        ResizableSemaphore current = generalGlobalSemaphore;
        if (current != null) {
            current.setCapacity(capacity);
            return current;
        }
        synchronized (this) {
            if (generalGlobalSemaphore == null) {
                generalGlobalSemaphore = new ResizableSemaphore(capacity);
            } else {
                generalGlobalSemaphore.setCapacity(capacity);
            }
            return generalGlobalSemaphore;
        }
    }

    /** 支持按配置热更新容量的信号量；缩容时通过 reducePermits 生效。 */
    private static final class ResizableSemaphore extends Semaphore {
        private int capacity;

        ResizableSemaphore(int permits) {
            super(permits);
            this.capacity = permits;
        }

        synchronized void setCapacity(int permits) {
            if (permits == capacity) {
                return;
            }
            if (permits > capacity) {
                release(permits - capacity);
            } else {
                reducePermits(capacity - permits);
            }
            capacity = permits;
        }
    }

    private boolean tryAcquire(String userKey) {
        if (!globalSemaphore.tryAcquire()) {
            return false;
        }
        Semaphore userSemaphore = userSemaphores.computeIfAbsent(
            userKey == null ? "anonymous" : userKey,
            key -> new Semaphore(Math.max(1, properties.getMaxConcurrentRunsPerUser())));
        if (!userSemaphore.tryAcquire()) {
            globalSemaphore.release();
            return false;
        }
        return true;
    }

    private void release(String userKey) {
        globalSemaphore.release();
        Semaphore userSemaphore = userSemaphores.get(userKey == null ? "anonymous" : userKey);
        if (userSemaphore != null) {
            userSemaphore.release();
        }
    }

    private Flux<Map<String, String>> doStream(WorkbenchChatRequest req, String userKey,
            Long webSearchUserId, Long webSearchDeptId, GeneralWorkContext generalContext,
            ScheduleActor scheduleActor, boolean allowScheduleCreation, boolean clientBound) {
        if (req == null || req.getSessionId() == null) {
            return Flux.just(errorEvent("WORKBENCH_BAD_REQUEST", "sessionId 不能为空"));
        }
        if (req.getMessage() == null || req.getMessage().isBlank()) {
            return Flux.just(errorEvent("WORKBENCH_BAD_REQUEST", "message 不能为空"));
        }
        AiChatSession session = generalContext != null
            ? generalContext.session()
            : sessionService.requireOwned(req.getSessionId(), userKey);
        String ownerKey = session.getUserKey();
        if (generalContext == null) {
            String quotaError = artifactService.checkQuota(ownerKey, session.getId());
            if (quotaError != null) {
                return Flux.just(errorEvent("WORKBENCH_QUOTA_EXCEEDED", quotaError));
            }
        }
        AiAgent agent = generalContext != null
            ? generalContext.agent()
            : resolveAgent(req.getUniqueKey(), session.getAgentId());

        // GENERAL 使用预检固化的实际模型；普通工作台按请求模型解析（null=平台默认）。
        // 在写用户消息与暂存附件之前完成，模型配置错误不留下脏消息。
        ChatModelCapability capability;
        try {
            capability = capabilityResolver.resolve(
                    generalContext != null ? generalContext.modelId() : req.getModelId());
        } catch (Exception e) {
            return Flux.just(errorEvent("WORKBENCH_MODEL_ERROR", safe(e.getMessage())));
        }
        Long effectiveModelId = capability.modelId();

        // 阶段 A：写库前准备（校验附件、复制文件、构造 Media）；失败不产生用户消息
        Path sessionDir;
        WorkbenchAttachmentStagingService.PreparedStage stage;
        try {
            sessionDir = paths.ensureSessionDirs(ownerKey, session.getId());
            stage = attachmentStagingService.prepare(
                sessionDir, session, req.getAttachmentIds(), capability);
        } catch (Exception e) {
            return Flux.just(errorEvent("WORKBENCH_WORKSPACE_ERROR", "准备工作区失败：" + safe(e.getMessage())));
        }

        // 阶段 B：短事务写用户消息 + 原子认领附件；失败清理阶段 A 新建副本
        AiChatMessage userMessage;
        try {
            userMessage = sessionService.appendUserMessageAndClaim(
                session.getId(), req.getMessage(), userKey, stage.turn().originalAttachmentIds());
        } catch (Exception e) {
            attachmentStagingService.cleanup(stage.stagedFiles());
            return Flux.just(errorEvent("WORKBENCH_WORKSPACE_ERROR", "准备工作区失败：" + safe(e.getMessage())));
        }
        Map<String, Long> before = artifactService.snapshot(sessionDir);

        WorkbenchRunHandle run = runRegistry.create(session.getId(), userKey, clientBound);
        run.phase("QUEUED");
        auditService.start(run.runId(), session.getId(), userKey, agent.getId(),
            String.valueOf(effectiveModelId));

        boolean generalAgent = com.wanji.know.constant.AgentType.GENERAL.equals(agent.getAgentType());
        List<WorkbenchSkillService.EnabledSkill> skills = generalContext != null
            ? generalContext.skills()
            : (generalAgent ? skillService.resolveGeneralWorkSkills(userKey, req.getSkillIds())
                : skillService.resolveEnabledSkills(userKey, req.getSkillIds()));
        String modelName = String.valueOf(effectiveModelId);

        // 先落 assistant 占位，流式期间增量更新，刷新/断线后能看到部分正文
        AiChatMessage assistantDraft = sessionService.appendAssistantDraft(session.getId(), userKey, modelName);
        run.assistantMessageId(assistantDraft.getId());
        run.markDraftPersisted(System.currentTimeMillis());

        Map<String, String> startEvent = event("start", JSONUtil.toJsonStr(Map.of(
            "runId", run.runId(),
            "sessionId", session.getId(),
            "userMessageId", userMessage.getId(),
            "assistantMessageId", assistantDraft.getId())));
        String prepLabel = Boolean.TRUE.equals(req.getEnableKnowledge()) ? "知识库检索中" : "正在准备任务";
        Map<String, String> prepEvent = event("stage", JSONUtil.toJsonStr(Map.of(
            "step", "knowledge_retrieval",
            "label", prepLabel)));

        return Flux.just(startEvent, prepEvent).concatWith(Flux.defer(() -> {
            ChatPipelineResult pipeline;
            try {
                run.phase("RETRIEVAL");
                auditService.phase(run.runId(), "RETRIEVAL");
                pipeline = chatTurnPipelineService.execute(
                    agent, session.getId(),
                    buildChatRequest(req, session, generalContext, effectiveModelId,
                        stage.turn().documentAttachmentIds()), null,
                    webSearchUserId, webSearchDeptId);
            } catch (Exception e) {
                log.warn("工作台检索/上下文组装失败 runId={}: {}", run.runId(), e.getMessage());
                run.status("FAILED");
                return Flux.just(errorEvent("WORKBENCH_RETRIEVAL_ERROR", safe(e.getMessage())))
                    .concatWith(finalizeRun(run, session.getId(), ownerKey, sessionDir, before, modelName));
            }

            List<Map<String, String>> prefix = new ArrayList<>();
            List<Map<String, Object>> references = buildReferences(pipeline);
            if (!references.isEmpty()) {
                run.referencesJson(JSONUtil.toJsonStr(references));
                prefix.add(event("references", JSONUtil.toJsonStr(Map.of("references", references))));
            }
            prefix.add(event("stage", JSONUtil.toJsonStr(Map.of(
                "step", "generating",
                "label", "正在执行任务"))));

            Object modelObject = modelManager.getChatModel(effectiveModelId);
            if (!(modelObject instanceof ChatModel chatModel)) {
                run.status("FAILED");
                return Flux.fromIterable(prefix)
                    .concatWith(Flux.just(errorEvent("WORKBENCH_MODEL_ERROR", "当前模型不是 ChatModel 类型")))
                    .concatWith(finalizeRun(run, session.getId(), ownerKey, sessionDir, before, modelName));
            }

            Sinks.Many<Map<String, String>> toolEvents = Sinks.many().unicast().onBackpressureBuffer();
            ScheduleToolContext scheduleToolContext = resolveScheduleToolContext(
                allowScheduleCreation, scheduleActor, session, agent, run, toolEvents);
            List<ToolCallback> tools;
            WorkbenchRemoteContext remoteContext = null;
            try {
                remoteContext = properties.isRemoteExecutorConfigured()
                    ? WorkbenchRemoteContext.create(properties, ownerKey, sessionDir, skills, !generalAgent)
                    : null;
                tools = buildTools(ownerKey, sessionDir, skills, run, remoteContext,
                    generalAgent, capability.multimodal(), chatModel, effectiveModelId,
                    scheduleToolContext);
            } catch (Exception e) {
                run.status("FAILED");
                return Flux.fromIterable(prefix)
                    .concatWith(Flux.just(errorEvent("WORKBENCH_TOOL_ERROR", "装配工具失败：" + safe(e.getMessage()))))
                    .concatWith(finalizeRun(run, session.getId(), ownerKey, sessionDir, before, modelName));
            }
            int maxContextTokens = modelManager.getChatModelMaxContextTokens(effectiveModelId);
            int maxContextChars = modelManager.getChatModelMaxContextChars(effectiveModelId);
            WorkbenchModelConfig modelConfig = modelConfigResolver.resolve(effectiveModelId);
            run.maxContextTokens(maxContextTokens);
            CompactionRunState compactionState = new CompactionRunState(run.runId());
            compactionState.modelConfig(modelConfig);
            compactionState.cumulativeTokensSupplier(run::cumulativePromptTokens);
            compactionState.usageListener(usage -> {
                run.contextUsage(usage);
                Map<String, String> usageEvent = contextUsageEvent(usage);
                if (usageEvent != null) {
                    toolEvents.tryEmitNext(usageEvent);
                }
            });
            compactionState.compactionListener(event ->
                toolEvents.tryEmitNext(contextCompactedEvent(event)));
            long runDeadlineAt = run.startedAt()
                + Math.max(1, properties.getRunTimeoutMinutes()) * 60_000L
                - Math.max(0, properties.getRunDeadlineSafetySeconds()) * 1000L;
            WorkbenchToolCallGuard toolGuard = new WorkbenchToolCallGuard(
                properties.getMaxCallsPerTool(), properties.getMaxTotalToolCalls(),
                properties.getMaxIdenticalToolCalls(),
                run.runId(), session.getId(), auditService, toolEvents::tryEmitNext,
                properties, sessionDir, runDeadlineAt, tokenEstimator, maxContextTokens,
                modelConfig.toolOutput());
            run.toolGuard(toolGuard);
            tools = toolGuard.wrap(tools);
            final List<ToolCallback> guardedTools = tools;

            List<Message> messages = buildMessages(pipeline, sessionDir, skills, remoteContext,
                stage.turn().images(), capability.multimodal(), scheduleToolContext != null);
            if (run.isCancelled()) {
                return Flux.fromIterable(prefix)
                    .concatWith(finalizeRun(run, session.getId(), ownerKey, sessionDir, before, modelName));
            }
            ContextUsage contextUsage = computeContextUsage(messages, tools, effectiveModelId);
            run.contextUsage(contextUsage);
            Map<String, String> contextUsageEvent = contextUsageEvent(contextUsage);
            if (contextUsageEvent != null) {
                prefix.add(contextUsageEvent);
            }
            if (contextUsage != null && contextUsage.getPercent() >= 95) {
                run.status("FAILED");
                return Flux.fromIterable(prefix)
                    .concatWith(Flux.just(errorEvent("WORKBENCH_CONTEXT_OVERFLOW",
                        "上下文已超过模型可压缩上限，请拆分任务或新建会话")))
                    .concatWith(finalizeRun(run, session.getId(), ownerKey, sessionDir, before, modelName));
            }
            ChatClient client = ChatClient.builder(chatModel)
                .defaultToolContext(Map.of(
                    "workbench.context.compaction.enabled", true,
                    "workbench.context.runId", run.runId(),
                    "workbench.context.maxTokens", run.maxContextTokens(),
                    "workbench.context.maxChars", Math.max(0, maxContextChars),
                    "workbench.context.state", compactionState))
                .build();
            run.phase("GENERATING");
            auditService.phase(run.runId(), "GENERATING");

            Flux<Map<String, String>> content = streamModel(client, messages, guardedTools, run)
                .concatWith(Flux.defer(() -> maybeRetryArtifact(
                    req, client, messages, guardedTools, skills, run, sessionDir, before,
                    compactionState)))
                .concatWith(Flux.defer(() -> {
                    ContextUsage realUsage = contextUsageFromPromptTokens(run, effectiveModelId);
                    if (realUsage == null) {
                        return Flux.empty();
                    }
                    run.contextUsage(realUsage);
                    Map<String, String> realEvent = contextUsageEvent(realUsage);
                    return realEvent == null ? Flux.empty() : Flux.just(realEvent);
                }))
                // 整轮硬超时：到点后取消运行（杀工具进程），再走统一收尾落库
                .timeout(Duration.ofMinutes(Math.max(1, properties.getRunTimeoutMinutes())))
                .onErrorResume(TimeoutException.class, e -> {
                    log.warn("工作台运行超时，强制取消 runId={}", run.runId());
                    run.cancel();
                    auditService.phase(run.runId(), "TIMEOUT");
                    return Flux.just(errorEvent("WORKBENCH_TIMEOUT",
                        "任务执行超过 " + properties.getRunTimeoutMinutes() + " 分钟，已自动终止"));
                })
                .concatWith(Flux.defer(() -> finalizeRun(run, session.getId(), ownerKey, sessionDir, before, modelName)));
            Flux<Map<String, String>> body = Flux.merge(
                toolEvents.asFlux(),
                content.doFinally(signal -> toolEvents.tryEmitComplete()));

            return Flux.fromIterable(prefix).concatWith(body);
        }));
    }

    private Flux<Map<String, String>> streamModel(ChatClient client, List<Message> messages,
            List<ToolCallback> tools, WorkbenchRunHandle run) {
        return client.prompt()
            .messages(messages)
            .toolCallbacks(tools)
            .stream()
            .chatResponse()
            .timeout(Duration.ofMinutes(Math.max(1, properties.getModelTimeoutMinutes())))
            .takeWhile(response -> !run.isCancelled())
            .<Map<String, String>>handle((response, sink) -> {
                if (response.getMetadata() != null && response.getMetadata().getUsage() != null) {
                    Integer promptTokens = response.getMetadata().getUsage().getPromptTokens();
                    if (promptTokens != null && promptTokens > 0) {
                        run.recordPromptTokens(promptTokens, run.maxContextTokens());
                    }
                }
                String text = textOf(response);
                if (!text.isEmpty()) {
                    run.content().append(text);
                    persistDraft(run);
                    sink.next(chunkEvent(text));
                }
            })
            .onErrorResume(WorkbenchContextOverflowException.class, e -> {
                run.status("FAILED");
                log.warn("工作模式上下文压缩后仍超限 runId={}: {}", run.runId(), e.getMessage());
                return Flux.just(errorEvent("WORKBENCH_CONTEXT_OVERFLOW", safe(e.getMessage())));
            })
            .onErrorResume(e -> {
                run.status("FAILED");
                log.warn("工作台模型调用失败 runId={}: {}", run.runId(), e.getMessage());
                return Flux.just(errorEvent("WORKBENCH_MODEL_ERROR", safe(e.getMessage())));
            });
    }

    private void persistDraft(WorkbenchRunHandle run) {
        long now = System.currentTimeMillis();
        if (!run.shouldPersistDraft(now, 1000L, 200)) {
            return;
        }
        try {
            sessionService.updateAssistantDraft(run.assistantMessageId(), run.content().toString());
            run.markDraftPersisted(now);
        } catch (Exception e) {
            log.warn("工作台正文增量落库失败 runId={}: {}", run.runId(), e.getMessage());
        }
    }

    /**
     * 本轮没有产物时补跑一次：仅在选择了产文件技能，且用户有生成意图或模型声称已生成文件时触发。
     * 补跑仍失败也不会再次重试，避免无限循环。
     */
    private Flux<Map<String, String>> maybeRetryArtifact(WorkbenchChatRequest req, ChatClient client,
            List<Message> messages, List<ToolCallback> tools, List<WorkbenchSkillService.EnabledSkill> skills,
            WorkbenchRunHandle run, Path sessionDir, Map<String, Long> before,
            CompactionRunState compactionState) {
        if (run.isCancelled() || "FAILED".equals(run.status())) {
            return Flux.empty();
        }
        boolean fileSkill = skills.stream().anyMatch(WorkbenchSkillService.EnabledSkill::producesFiles);
        if (!fileSkill || artifactService.hasNewArtifacts(sessionDir, before)) {
            return Flux.empty();
        }
        String content = run.content().toString();
        if (!looksLikeFileRequest(req.getMessage(), content)) {
            return Flux.empty();
        }
        run.phase("RETRYING");
        auditService.phase(run.runId(), "RETRYING");
        // 续接工具循环压缩后的历史，避免补跑时把已压缩的旧工具组重新塞回上下文
        List<Message> baseMessages = compactionState != null && compactionState.lastHistory() != null
            ? compactionState.lastHistory() : messages;
        List<Message> retryMessages = new ArrayList<>(baseMessages);
        if (!content.isBlank()) {
            retryMessages.add(new AssistantMessage(content));
        }
        retryMessages.add(new UserMessage(ARTIFACT_RETRY_PROMPT));
        run.content().append("\n\n");
        log.info("工作台未检测到产物，补跑一次 runId={}", run.runId());
        Map<String, String> retryEvent = event("stage", JSONUtil.toJsonStr(Map.of(
            "step", "artifact_retry",
            "label", "未检测到产物，正在重试")));
        return Flux.just(retryEvent).concatWith(streamModel(client, retryMessages, tools, run));
    }

    private static final String ARTIFACT_RETRY_PROMPT =
        "系统检查：上一轮回复没有在工作区生成任何可下载文件。"
            + "如果用户要求生成文件，请现在实际调用技能或 shell 工具创建文件，不要只描述步骤、粘贴代码或声称已生成。"
            + "完成后确认文件已写入当前工作目录。";

    private static final Pattern FILE_NAME_PATTERN =
        Pattern.compile("[\\w\\-]+\\.(docx|xlsx|pptx)", Pattern.CASE_INSENSITIVE);

    private static final Pattern FILE_INTENT_PATTERN =
        Pattern.compile("(生成|创建|制作|导出|输出|写一份|做一个|整理成|转成|保存为).{0,30}(文档|表格|报告|演示|幻灯|ppt|word|excel|docx|xlsx|pptx)",
            Pattern.CASE_INSENSITIVE);

    private static boolean looksLikeFileRequest(String userMessage, String assistantContent) {
        String user = userMessage == null ? "" : userMessage;
        if (user.contains("不要生成") || user.contains("无需生成") || user.contains("只说明")) {
            return false;
        }
        if (FILE_INTENT_PATTERN.matcher(user).find()) {
            return true;
        }
        String content = assistantContent == null ? "" : assistantContent;
        return FILE_NAME_PATTERN.matcher(content).find();
    }

    private ChatRequest buildChatRequest(WorkbenchChatRequest req, AiChatSession session,
            GeneralWorkContext generalContext, Long effectiveModelId, List<Long> documentAttachmentIds) {
        ChatRequest chatRequest = new ChatRequest();
        chatRequest.setUniqueKey(req.getUniqueKey());
        chatRequest.setSessionId(session.getId());
        chatRequest.setMessage(req.getMessage());
        chatRequest.setEnableKnowledge(req.getEnableKnowledge());
        chatRequest.setSelectedKnowledgeIds(req.getSelectedKnowledgeIds());
        chatRequest.setEnableWebSearch(req.getEnableWebSearch());
        chatRequest.setAttachmentIds(documentAttachmentIds);
        chatRequest.setAiModelId(effectiveModelId);
        if (generalContext != null) {
            chatRequest.setKnowledgeScopeValidated(true);
            chatRequest.setGeneralSystemPrompt(
                generalAgentConfigService.getSnapshot(session.getId()).getSystemPrompt());
        }
        return chatRequest;
    }

    private AiAgent resolveAgent(String uniqueKey, Long sessionAgentId) {
        AiAgent agent;
        if (StrUtil.isNotBlank(uniqueKey)) {
            agent = aiAgentMapper.selectOne(new LambdaQueryWrapper<AiAgent>()
                .eq(AiAgent::getUniqueKey, uniqueKey.trim())
                .last("LIMIT 1"));
        } else if (sessionAgentId != null) {
            agent = aiAgentMapper.selectById(sessionAgentId);
        } else {
            agent = null;
        }
        if (agent == null) {
            throw new IllegalArgumentException("智能体不存在");
        }
        // GENERAL 工作模式：必须已开放；范围/技能/执行器等由 GeneralWorkPrecheck 在写库前完成
        if (com.wanji.know.constant.AgentType.GENERAL.equals(agent.getAgentType())
                && !generalAgentConfigService.isWorkModeEnabled()) {
            throw new ServiceException("通用智能体工作模式未开放",
                    com.wanji.common.constant.HttpStatus.FORBIDDEN);
        }
        if (sessionAgentId != null && sessionAgentId != 0L && !sessionAgentId.equals(agent.getId())) {
            throw new IllegalArgumentException("会话不属于该智能体");
        }
        return agent;
    }

    private Flux<Map<String, String>> finalizeRun(WorkbenchRunHandle run, Long sessionId, String userKey,
            Path sessionDir, Map<String, Long> before, String modelName) {
        try {
            String content = run.content().toString();
            long elapsed = System.currentTimeMillis() - run.startedAt();
            int toolCalls = run.toolGuard() == null ? 0 : run.toolGuard().totalCalls();
            if ("FAILED".equals(run.status())) {
                AiChatMessage failedAssistant = run.assistantMessageId() == null ? null
                    : sessionService.finishAssistantDraft(run.assistantMessageId(), content, userKey, modelName,
                        run.contextUsage(), run.referencesJson());
                auditService.finish(run.runId(), "FAILED",
                    failedAssistant == null ? null : failedAssistant.getId(), elapsed,
                    run.contextUsage(), null, null, toolCalls);
                runRegistry.finish(run.runId(), "FAILED");
                return Flux.empty();
            }
            boolean cancelled = run.isCancelled();
            AiChatMessage assistant = run.assistantMessageId() == null
                ? sessionService.appendAssistantMessage(sessionId,
                    content.isBlank() ? "（无内容）" : content, userKey, modelName, run.contextUsage(),
                    run.referencesJson())
                : sessionService.finishAssistantDraft(run.assistantMessageId(), content, userKey, modelName,
                    run.contextUsage(), run.referencesJson());
            if (assistant == null) {
                assistant = sessionService.appendAssistantMessage(sessionId,
                    content.isBlank() ? "（无内容）" : content, userKey, modelName, run.contextUsage(),
                    run.referencesJson());
            }
            run.assistantMessageId(assistant.getId());
            List<WorkbenchArtifactView> artifacts = artifactService.scan(run.runId(), sessionId,
                assistant.getId(), userKey, before);

            List<Map<String, String>> events = new ArrayList<>();
            for (WorkbenchArtifactView artifact : artifacts) {
                events.add(event("artifact", JSONUtil.toJsonStr(artifact)));
            }
            if (cancelled) {
                auditService.finish(run.runId(), "CANCELLED", assistant.getId(), elapsed,
                    run.contextUsage(), null, null, toolCalls);
                events.add(event("cancelled", JSONUtil.toJsonStr(Map.of(
                    "runId", run.runId(),
                    "messageId", assistant.getId(),
                    "contentLength", content.length()))));
                runRegistry.finish(run.runId(), "CANCELLED");
            } else {
                auditService.finish(run.runId(), "DONE", assistant.getId(), elapsed,
                    run.contextUsage(), null, null, toolCalls);
                events.add(event("complete", JSONUtil.toJsonStr(Map.of(
                    "messageId", assistant.getId(),
                    "elapsedMs", elapsed))));
                runRegistry.finish(run.runId(), "DONE");
            }
            return Flux.fromIterable(events);
        } catch (Exception e) {
            log.error("工作台收尾失败 runId={}", run.runId(), e);
            auditService.finish(run.runId(), "FAILED", null,
                System.currentTimeMillis() - run.startedAt(), run.contextUsage(), null,
                safe(e.getMessage()), run.toolGuard() == null ? 0 : run.toolGuard().totalCalls());
            runRegistry.finish(run.runId(), "FAILED");
            return Flux.just(errorEvent("WORKBENCH_FINALIZE_ERROR", safe(e.getMessage())));
        }
    }

    private List<ToolCallback> buildTools(String userKey, Path sessionDir,
            List<WorkbenchSkillService.EnabledSkill> skills, WorkbenchRunHandle run,
            WorkbenchRemoteContext remoteContext, boolean generalAgent, boolean multimodal,
            ChatModel chatModel, Long aiModelId, ScheduleToolContext scheduleToolContext) {
        if (generalAgent && remoteContext == null) {
            throw new IllegalStateException("工作模式执行环境不可用");
        }
        List<ToolCallback> callbacks = new ArrayList<>();
        List<String> dirs = skills.stream().map(skill -> skill.dir().toString()).toList();
        long runDeadlineAt = run.startedAt()
            + Math.max(1, properties.getRunTimeoutMinutes()) * 60_000L
            - Math.max(0, properties.getRunDeadlineSafetySeconds()) * 1000L;
        callbacks.addAll(Arrays.asList(ToolCallbacks.from(
            FileSystemTools.builder().allowedDirectory(sessionDir).build())));
        if (multimodal) {
            ChatModel visionChatModel = modelManager.getVisionChatModel(aiModelId);
            callbacks.addAll(Arrays.asList(ToolCallbacks.from(
                new WorkbenchImageTools(sessionDir, visionChatModel, imageSupport,
                    properties.getAnalyzeImageTimeoutSeconds(), runDeadlineAt))));
        }

        if (remoteContext != null) {
            WorkbenchRemoteExecBackend execBackend = new WorkbenchRemoteExecBackend(properties, remoteContext, runDeadlineAt);
            run.onCancel(execBackend::cancelAll);
            if (run.isCancelled()) {
                execBackend.cancelAll();
            }
            if (!skills.isEmpty()) {
                callbacks.add(SkillsTool.builder()
                    .addSkillsDirectories(dirs)
                    .workspace(remoteContext.workspace())
                    .build());
            }
            callbacks.addAll(Arrays.asList(ToolCallbacks.from(
                ShellTools.builder().execBackend(execBackend).build())));
        } else {
            if (!skills.isEmpty()) {
                callbacks.add(SkillsTool.builder().addSkillsDirectories(dirs).build());
            }
            long remainingSeconds = runDeadlineAt == Long.MAX_VALUE ? properties.getToolTimeoutSeconds()
                : Math.max(1, (runDeadlineAt - System.currentTimeMillis()) / 1000L);
            CancellableLocalExecBackend execBackend = CancellableLocalExecBackend.create(
                sessionDir, minimalEnv(sessionDir),
                Math.min(properties.getToolTimeoutSeconds(), remainingSeconds));
            run.onCancel(execBackend::killAll);
            if (run.isCancelled()) {
                execBackend.killAll();
            }
            callbacks.addAll(Arrays.asList(ToolCallbacks.from(
                ShellTools.builder().execBackend(execBackend).build())));
        }
        // 通用智能体：不注入技能生成、MCP 等高危工具（联网检索在 Controller 层已关闭）
        if (!generalAgent && skillService.canGenerate(userKey)) {
            callbacks.addAll(Arrays.asList(ToolCallbacks.from(
                new WorkbenchSkillCrafterTools(userKey, sessionDir, skillService))));
        }
        if (!generalAgent) {
            callbacks.addAll(mcpService.assemble(userKey).callbacks());
        }
        if (scheduleToolContext != null) {
            callbacks.addAll(Arrays.asList(ToolCallbacks.from(new WorkbenchScheduleTools(
                scheduleToolContext.actor(), scheduleToolContext.sessionId(),
                scheduleToolContext.agentId(), scheduleToolContext.messageId(),
                scheduleToolContext.runId(), scheduleProposalService, scheduleToolContext.emitter()))));
        }
        return callbacks;
    }

    /** 组装定时任务草案工具所需上下文；不满足注入条件返回 null。 */
    private ScheduleToolContext resolveScheduleToolContext(boolean allowScheduleCreation,
            ScheduleActor actor, AiChatSession session, AiAgent agent,
            WorkbenchRunHandle run, Sinks.Many<Map<String, String>> toolEvents) {
        if (!shouldInjectScheduleTool(scheduleProposalService, allowScheduleCreation,
                actor, session, agent)) {
            return null;
        }
        return new ScheduleToolContext(actor, session.getId(), agent.getId(),
                run.assistantMessageId(), run.runId(),
                event -> toolEvents.tryEmitNext(event) == Sinks.EmitResult.OK);
    }

    /** 工具注入闸门：默认关闭；仅允许交互来源且服务层资格判定通过时注入。 */
    static boolean shouldInjectScheduleTool(ScheduleProposalService proposalService,
            boolean allowScheduleCreation, ScheduleActor actor,
            AiChatSession session, AiAgent agent) {
        if (!allowScheduleCreation || actor == null || session == null || agent == null) {
            return false;
        }
        return proposalService.canPropose(actor, session, agent);
    }

    private record ScheduleToolContext(ScheduleActor actor, Long sessionId, Long agentId,
                                       Long messageId, String runId,
                                       Function<Map<String, String>, Boolean> emitter) {
    }

    private List<Message> buildMessages(ChatPipelineResult pipeline, Path sessionDir,
            List<WorkbenchSkillService.EnabledSkill> skills, WorkbenchRemoteContext remoteContext,
            List<Media> currentTurnImages, boolean multimodal, boolean scheduleToolEnabled) {
        List<Message> messages = new ArrayList<>(pipeline.getMessages());
        String workPrompt = workSystemPrompt(sessionDir, skills, remoteContext, multimodal, scheduleToolEnabled);
        boolean replaced = false;
        for (int i = 0; i < messages.size(); i++) {
            if (messages.get(i) instanceof SystemMessage systemMessage) {
                messages.set(i, new SystemMessage(systemMessage.getText() + "\n\n" + workPrompt));
                replaced = true;
                break;
            }
        }
        if (!replaced) {
            messages.add(0, new SystemMessage(workPrompt));
        }
        return imageSupport.attachToCurrentUserMessage(messages, currentTurnImages);
    }

    private List<Map<String, Object>> buildReferences(ChatPipelineResult pipeline) {
        List<Map<String, Object>> refs = new ArrayList<>();
        if (pipeline.getSearchResults() != null) {
            for (KbDocumentResponse doc : pipeline.getSearchResults()) {
                Map<String, Object> m = new HashMap<>();
                m.put("documentId", doc.getDocumentId() != null ? String.valueOf(doc.getDocumentId()) : "");
                m.put("documentName", doc.getTitle() != null ? doc.getTitle() : "");
                String content = doc.getContent();
                m.put("snippet", content != null ? content.substring(0, Math.min(200, content.length())) : "");
                m.put("quote", content != null ? content.substring(0, Math.min(500, content.length())) : "");
                m.put("pageNumber", doc.getPageNumber() != null ? doc.getPageNumber() : 0);
                m.put("sourceType", "kb");
                refs.add(m);
            }
        }
        if (pipeline.getWebResults() != null) {
            for (WebSearchResult web : pipeline.getWebResults()) {
                Map<String, Object> m = new HashMap<>();
                m.put("documentId", "");
                m.put("documentName", web.getTitle() != null ? web.getTitle() : "");
                m.put("snippet", web.getSnippet() != null ? web.getSnippet() : "");
                m.put("url", web.getUrl() != null ? web.getUrl() : "");
                m.put("sourceType", "web");
                refs.add(m);
            }
        }
        return refs;
    }

    private String workSystemPrompt(Path sessionDir, List<WorkbenchSkillService.EnabledSkill> skills,
            WorkbenchRemoteContext remoteContext, boolean multimodal, boolean scheduleToolEnabled) {
        StringBuilder sb = new StringBuilder();
        sb.append("你是工作台智能体，负责使用技能与工具完成用户任务。\n");
        if (remoteContext != null) {
            sb.append("当前工作目录（Bash 的 cwd，位于远程沙箱）：")
                .append(remoteContext.workspaceAbsolutePath()).append("\n");
            sb.append("宿主机文件工具路径（Read/Write/Edit）：")
                .append(sessionDir.toAbsolutePath()).append("\n\n");
        } else {
            sb.append("当前工作目录（Bash 的 cwd）：").append(sessionDir.toAbsolutePath()).append("\n\n");
        }
        String osName = System.getProperty("os.name", "");
        boolean windows = osName.toLowerCase().contains("win");
        if (remoteContext != null) {
            sb.append("运行环境：Linux 远程沙箱，Shell：/bin/sh，Python 命令：python3。\n\n");
        } else {
            sb.append("运行环境：").append(osName).append(' ').append(System.getProperty("os.arch", ""))
                .append("，Shell：").append(windows ? "cmd.exe" : "/bin/bash")
                .append("，Python 命令：").append(windows ? "python" : "python3").append("。\n\n");
        }
        sb.append("规则：\n");
        if (remoteContext != null) {
            sb.append("1. Read/Write/Edit 的 file_path 使用宿主机绝对路径；Bash 使用远程沙箱工作区内的相对路径。\n");
        } else {
            sb.append("1. Read/Write/Edit 的 file_path 必须使用绝对路径；Bash 使用相对路径。\n");
        }
        sb.append("2. 产出文件保存在当前工作目录（可在根目录或 outputs/ 子目录），文件名用英文小写加下划线。\n");
        sb.append("3. 不要执行 pip install；脚本优先使用 Python。\n");
        sb.append("4. 不要编造数据；缺少信息时先向用户追问。\n");
        sb.append("5. 最终回复要说明生成了哪些文件。\n");
        if (multimodal) {
            sb.append("6. 用户上传图片如随问题提供，可直接分析；需要识别工作区其他已有图片时，使用 analyze_image 工具并传入工作区相对路径。不要仅因生成图片就自动识别。\n");
        } else {
            sb.append("6. 图片附件已通过 OCR 转为文字，见附件资料；当前模型不支持直接看图，不要调用 analyze_image。\n");
        }
        sb.append("7. 需要直接展示视频或网页时：视频用 ```video 代码块（首行写 mp4/webm/ogg 直链），"
            + "网页用 ```webpage 代码块（首行写 URL）；只能使用真实地址，禁止编造。\n");
        if (!skills.isEmpty()) {
            sb.append("\n本轮启用了以下技能，必须先调用 Skill 工具加载对应 SKILL.md，再严格按说明执行：\n");
            for (WorkbenchSkillService.EnabledSkill skill : skills) {
                sb.append("- ").append(skill.name()).append("：").append(skill.displayName());
                if (skill.description() != null && !skill.description().isBlank()) {
                    String desc = skill.description().replaceAll("\\s+", " ").trim();
                    if (desc.length() > 200) {
                        desc = desc.substring(0, 200) + "…";
                    }
                    sb.append(" — ").append(desc);
                }
                sb.append('\n');
            }
            sb.append("不要跳过技能加载直接凭经验生成。\n");
        }
        if (scheduleToolEnabled) {
            sb.append('\n').append(schedulePrompt());
        }
        return sb.toString();
    }

    /** 定时任务工具注入时的当前时间与规则提示，时区统一取调度配置。 */
    private String schedulePrompt() {
        var zone = scheduleProperties.zoneId();
        return com.wanji.know.schedule.SchedulePromptSupport.build(zone,
                java.time.LocalDateTime.now(zone));
    }

    static Map<String, String> minimalEnv(Path sessionDir) {
        Map<String, String> env = new HashMap<>();
        copyIfPresent(env, "PATH");
        copyIfPresent(env, "SystemRoot");
        copyIfPresent(env, "SystemDrive");
        copyIfPresent(env, "COMSPEC");
        copyIfPresent(env, "PATHEXT");
        copyIfPresent(env, "PYTHONHOME");
        copyIfPresent(env, "PYTHONPATH");
        copyIfPresent(env, "NODE_PATH");
        copyIfPresent(env, "LD_LIBRARY_PATH");
        copyIfPresent(env, "PLAYWRIGHT_BROWSERS_PATH");
        copyIfPresent(env, "CHROMIUM_PATH");
        copyIfPresent(env, "BROWSER_PATH");
        copyIfPresent(env, "DAIMON_CJK_FONT_REGULAR");
        copyIfPresent(env, "DAIMON_CJK_FONT_BOLD");
        copyIfPresent(env, "FONTCONFIG_PATH");
        copyIfPresent(env, "FONTCONFIG_FILE");
        copyIfPresent(env, "LANG");
        copyIfPresent(env, "LC_ALL");
        copyIfPresent(env, "LC_CTYPE");
        copyIfPresent(env, "SSL_CERT_FILE");
        copyIfPresent(env, "SSL_CERT_DIR");
        copyIfPresent(env, "HTTP_PROXY");
        copyIfPresent(env, "HTTPS_PROXY");
        copyIfPresent(env, "NO_PROXY");
        copyIfPresent(env, "http_proxy");
        copyIfPresent(env, "https_proxy");
        copyIfPresent(env, "no_proxy");
        Path tmpDir = sessionDir.resolve("tmp");
        try {
            Files.createDirectories(tmpDir);
        } catch (IOException e) {
            tmpDir = sessionDir;
        }
        env.put("HOME", sessionDir.toString());
        env.put("TMPDIR", tmpDir.toString());
        env.put("TMP", tmpDir.toString());
        env.put("TEMP", tmpDir.toString());
        env.put("PYTHONIOENCODING", "utf-8");
        env.put("PYTHONDONTWRITEBYTECODE", "1");
        return env;
    }

    private static void copyIfPresent(Map<String, String> env, String key) {
        String value = System.getenv(key);
        if (value != null) {
            env.put(key, value);
        }
    }

    private static String textOf(ChatResponse response) {
        if (response == null || response.getResult() == null || response.getResult().getOutput() == null) {
            return "";
        }
        String text = response.getResult().getOutput().getText();
        return text == null ? "" : text;
    }

    private ContextUsage computeContextUsage(List<Message> messages, List<ToolCallback> tools, Long aiModelId) {
        if (messages == null || messages.isEmpty()) {
            return null;
        }
        String schemaText = toolSchemaText(tools);
        int usedChars = tokenEstimator.estimateChars(messages) + schemaText.length();
        int maxChars = modelManager.getChatModelMaxContextChars(aiModelId);
        if (maxChars <= 0) {
            maxChars = 1;
        }
        int maxTokens = modelManager.getChatModelMaxContextTokens(aiModelId);
        int usedTokens = Math.max(0, tokenEstimator.estimateMessages(messages))
            + Math.max(0, tokenEstimator.estimateToolSchema(schemaText));
        int percent = (int) Math.min(100, (long) usedTokens * 100 / Math.max(1, maxTokens));
        return ContextUsage.builder()
            .usedChars(usedChars)
            .maxChars(maxChars)
            .usedTokens(usedTokens)
            .maxTokens(maxTokens)
            .percent(percent)
            .source("estimated")
            .capacitySource("config")
            .build();
    }

    private ContextUsage contextUsageFromPromptTokens(WorkbenchRunHandle run, Long aiModelId) {
        Integer promptTokens = run.lastPromptTokens();
        if (promptTokens == null || promptTokens <= 0) {
            return null;
        }
        int maxTokens = run.maxContextTokens() > 0
                ? run.maxContextTokens() : modelManager.getChatModelMaxContextTokens(aiModelId);
        int maxChars = modelManager.getChatModelMaxContextChars(aiModelId);
        int percent = (int) Math.min(100, (long) promptTokens * 100 / Math.max(1, maxTokens));
        ContextUsage base = run.contextUsage();
        return ContextUsage.builder()
            .usedChars(base == null ? 0 : base.getUsedChars())
            .maxChars(maxChars)
            .usedTokens(promptTokens)
            .maxTokens(maxTokens)
            .percent(percent)
            .cumulativeTokens(run.cumulativePromptTokens())
            .source("provider")
            .capacitySource("config")
            .build();
    }

    private static String toolSchemaText(List<ToolCallback> tools) {
        if (tools == null || tools.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (ToolCallback tool : tools) {
            if (tool == null || tool.getToolDefinition() == null) {
                continue;
            }
            sb.append(tool.getToolDefinition().name()).append('\n')
                .append(tool.getToolDefinition().description()).append('\n')
                .append(tool.getToolDefinition().inputSchema()).append('\n');
        }
        return sb.toString();
    }

    private static Map<String, String> contextUsageEvent(ContextUsage usage) {
        if (usage == null) {
            return null;
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("usedChars", usage.getUsedChars());
        data.put("maxChars", usage.getMaxChars());
        data.put("usedTokens", usage.getUsedTokens());
        data.put("maxTokens", usage.getMaxTokens());
        data.put("percent", usage.getPercent());
        data.put("cumulativeTokens", usage.getCumulativeTokens());
        data.put("source", usage.getSource());
        data.put("capacitySource", usage.getCapacitySource());
        return event("context_usage", JSONUtil.toJsonStr(data));
    }

    /** 上下文已自动压缩：仅提示，不按错误处理，圆环仍由后续 context_usage 驱动。 */
    private static Map<String, String> contextCompactedEvent(CompactionRunState.CompactionEvent compaction) {
        if (compaction == null) {
            return null;
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("beforeTokens", compaction.beforeTokens());
        data.put("afterTokens", compaction.afterTokens());
        data.put("maxTokens", compaction.maxTokens());
        data.put("usedTokens", compaction.usedTokens());
        data.put("percent", compaction.percent());
        data.put("usedChars", compaction.usedChars());
        data.put("maxChars", compaction.maxChars());
        data.put("removedToolPairs", compaction.removedToolPairs());
        data.put("compactionIndex", compaction.compactionIndex());
        data.put("reason", compaction.reason());
        data.put("targetMissed", compaction.targetMissed());
        data.put("hardCeilingMissed", compaction.hardCeilingMissed());
        return event("context_compacted", JSONUtil.toJsonStr(data));
    }

    private static Map<String, String> chunkEvent(String text) {
        return event("chunk", JSONUtil.toJsonStr(Map.of("content", text)));
    }

    private static Map<String, String> errorEvent(String code, String message) {
        return event("error", JSONUtil.toJsonStr(Map.of("code", code, "message", safe(message))));
    }

    private static Map<String, String> event(String type, String data) {
        Map<String, String> event = new LinkedHashMap<>();
        event.put("eventType", type);
        event.put("data", data);
        return event;
    }

    private static String safe(String value) {
        return value == null ? "" : value;
    }
}
