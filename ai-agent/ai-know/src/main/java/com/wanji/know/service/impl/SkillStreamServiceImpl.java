package com.wanji.know.service.impl;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.wanji.know.chat.ChatPipelineResult;
import com.wanji.know.chat.ChatTurnPipelineService;
import com.wanji.know.chat.retrieval.StageEvent;
import com.wanji.know.chat.retrieval.StageProgressEmitter;
import com.wanji.know.domain.AiAgent;
import com.wanji.know.domain.AiChatAttachment;
import com.wanji.know.domain.AiChatMessage;
import com.wanji.know.domain.AiChatSession;
import com.wanji.know.domain.AiModel;
import com.wanji.know.domain.AiSkillChatMessage;
import com.wanji.know.dto.SkillDetailResponse;
import com.wanji.know.dto.request.AgentSkillRagBridgeRequest;
import com.wanji.know.dto.request.ChatRequest;
import com.wanji.know.dto.request.PartnerStreamRequest;
import com.wanji.know.dto.request.SkillStreamRequest;
import com.wanji.know.mapper.AiAgentMapper;
import com.wanji.know.mapper.AiChatMessageMapper;
import com.wanji.know.mapper.AiChatSessionMapper;
import com.wanji.know.mapper.AiModelMapper;
import com.wanji.common.exception.ServiceException;
import com.wanji.know.constant.SkillStreamTimeouts;
import com.wanji.know.service.IAiChatAttachmentService;
import com.wanji.know.service.IAiSkillChatService;
import com.wanji.know.service.IAiSkillInstanceService;
import com.wanji.know.service.IAiSkillService;
import com.wanji.know.service.IPartnerSettingsService;
import com.wanji.know.service.ISkillStreamService;
import com.wanji.know.service.ISkillWorkspaceService;
import com.wanji.know.service.SkillChatAttachmentStagingService;
import com.wanji.know.util.OpenAiCompatSupport;
import com.wanji.know.util.SimpleClawResponseParser;
import com.wanji.know.util.SimpleClawSessionIds;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;
import jakarta.servlet.AsyncContext;
import jakarta.servlet.AsyncEvent;
import jakarta.servlet.AsyncListener;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.publisher.Sinks;
import reactor.core.scheduler.Schedulers;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 技能立即使用：从「模型管理」中取已开启的 {@code model_type=skill} 记录，按 <strong>OpenAI 流式对话</strong> 请求
 * （{@code POST .../v1/chat/completions}，{@code stream:true} + {@code messages}），将上游返回的
 * {@code text/event-stream} <strong>原样透传</strong>给前端（含 {@code event:} ack/status/tool 与正文 chunk）。
 * SimpleClaw 约定请求头：{@code X-SimpleClaw-User}、{@code X-SimpleClaw-Session}、{@code X-SimpleClaw-Session-Mode}、
 * {@code X-SimpleClaw-Session-Reset}、{@code X-SimpleClaw-Skill}、{@code X-SimpleClaw-Attachments}、
 * {@code X-SimpleClaw-Output-Dir}（用户级 {@code outputs/} 绝对路径，与 {@code .sessions} 同级，与按 session 分的 {@code attachments/} 不同）。
 * 非 ASCII 的 User / Output-Dir / Attachments 值使用 Base64 并附带对应 {@code *-Encoding: base64} 头。
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class SkillStreamServiceImpl implements ISkillStreamService {

    private static final String MODEL_TYPE_SKILL = "skill";

    private static final String HDR_SIMPLECLAW_ATTACHMENTS = "X-SimpleClaw-Attachments";
    private static final String HDR_SIMPLECLAW_ATTACHMENTS_ENCODING = "X-SimpleClaw-Attachments-Encoding";
    private static final String HDR_SIMPLECLAW_USER = "X-SimpleClaw-User";
    private static final String HDR_SIMPLECLAW_USER_ENCODING = "X-SimpleClaw-User-Encoding";
    /** 用户级模型产出目录：{@code users/{user}/outputs/} */
    private static final String HDR_SIMPLECLAW_OUTPUT_DIR = "X-SimpleClaw-Output-Dir";
    private static final String HDR_SIMPLECLAW_OUTPUT_DIR_ENCODING = "X-SimpleClaw-Output-Dir-Encoding";
    private static final String HDR_SIMPLECLAW_SESSION = "X-SimpleClaw-Session";
    private static final String HDR_SIMPLECLAW_SESSION_MODE = "X-SimpleClaw-Session-Mode";
    private static final String HDR_SIMPLECLAW_SESSION_RESET = "X-SimpleClaw-Session-Reset";
    private static final String SIMPLECLAW_SESSION_MODE_SERVER = "server";
    private static final int SIMPLECLAW_SESSION_BUSY_MAX_RETRIES = 3;
    private static final long[] SIMPLECLAW_SESSION_BUSY_BACKOFF_MS = {400L, 800L, 1600L};
    private static final String ATTACHMENTS_ENCODING_BASE64 = "base64";

    private final IAiSkillService aiSkillService;
    private final IAiSkillChatService aiSkillChatService;
    private final IAiSkillInstanceService aiSkillInstanceService;
    private final IPartnerSettingsService partnerSettingsService;
    private final AiModelMapper aiModelMapper;
    private final SkillChatAttachmentStagingService attachmentStagingService;
    private final ISkillWorkspaceService skillWorkspaceService;
    private final ChatTurnPipelineService chatTurnPipelineService;
    private final AiAgentMapper aiAgentMapper;
    private final AiChatSessionMapper aiChatSessionMapper;
    private final AiChatMessageMapper aiChatMessageMapper;
    private final IAiChatAttachmentService aiChatAttachmentService;

    @Override
    public void streamSkill(Long skillId, SkillStreamRequest req, SseEmitter emitter, String username,
            HttpServletRequest httpRequest) {
        SkillDetailResponse detail = aiSkillService.getDetailForSkillStream(skillId, username);
        StreamWorkspaceContext wsCtx = resolveWorkspaceContext(skillId, req, username);
        ensureSessionWorkspaceDirs(wsCtx);
        String userMsg = userMsgFromReq(req);
        List<String> urls = stageAttachmentUrls(username, wsCtx, req);

        AiModel skillModelRow = resolveSkillModelForUser(username);
        if (skillModelRow == null) {
            log.warn("技能模型未配置或未开启，回退为占位流式");
            streamFallbackMock(emitter, detail, userMsg, urls, wsCtx, httpRequest);
            return;
        }

        String postUrl = OpenAiCompatSupport.resolveOpenAiChatCompletionsUrl(skillModelRow);
        if (StrUtil.isBlank(postUrl)) {
            log.warn("技能模型 model_url 为空，回退为占位流式");
            streamFallbackMock(emitter, detail, userMsg, urls, wsCtx, httpRequest);
            return;
        }

        JSONObject modelCfg = StrUtil.isNotBlank(skillModelRow.getConfig())
                ? JSONUtil.parseObj(skillModelRow.getConfig()) : new JSONObject();
        boolean sessionReset = resolveSkillSessionReset(req, skillId, username);
        String sessionHeader = resolveSkillSimpleClawSessionId(req);
        streamSkillPassthroughUpstream(skillModelRow, modelCfg, skillId, detail, req, userMsg, urls, username,
                wsCtx, emitter, httpRequest, sessionHeader, sessionReset);
    }

    private String userMsgFromReq(SkillStreamRequest req) {
        return req == null ? "" : StrUtil.nullToEmpty(req.getMessage());
    }

    private StreamWorkspaceContext resolveWorkspaceContext(Long catalogSkillId, SkillStreamRequest req,
            String username) {
        Long instanceId = req != null ? req.getInstanceId() : null;
        if (instanceId == null) {
            instanceId = aiSkillInstanceService.resolveInstanceIdForChat(catalogSkillId, username);
        } else {
            aiSkillInstanceService.requireOwnedInstance(instanceId, username);
        }
        String absPath = aiSkillInstanceService.resolveWorkspaceAbsolutePath(instanceId, username);
        Long sessionId = req != null ? req.getSessionId() : null;
        return buildWorkspaceContext(instanceId, absPath, username, sessionId);
    }

    private StreamWorkspaceContext buildWorkspaceContext(Long instanceId, String workspaceAbsPath, String username,
            Long sessionId) {
        String attDir = attachmentStagingService.resolveSessionAttachmentsDirAbs(username, instanceId, sessionId);
        String outDir = attachmentStagingService.resolveSessionOutputsDirAbs(username, instanceId, sessionId);
        return new StreamWorkspaceContext(instanceId, workspaceAbsPath, username, sessionId, attDir, outDir);
    }

    private List<String> stageAttachmentUrls(String username, StreamWorkspaceContext wsCtx, SkillStreamRequest req) {
        Long instanceId = wsCtx != null ? wsCtx.instanceId() : null;
        Long sessionId = req != null ? req.getSessionId() : (wsCtx != null ? wsCtx.sessionId() : null);
        List<String> raw = req != null ? req.getAttachmentUrls() : List.of();
        return attachmentStagingService.stageAttachmentUrls(username, instanceId, sessionId, raw);
    }

    private void ensureSessionWorkspaceDirs(StreamWorkspaceContext wsCtx) {
        if (wsCtx == null) {
            return;
        }
        attachmentStagingService.ensureSessionOutputsDir(wsCtx.username(), wsCtx.instanceId(), wsCtx.sessionId());
    }

    private record StreamWorkspaceContext(
            Long instanceId,
            String workspaceAbsPath,
            String username,
            Long sessionId,
            String sessionAttachmentsDir,
            String sessionOutputsDir) {}

    @Override
    public String completeSkillChatForPublished(Long skillId, SkillStreamRequest req, String username) {
        SkillDetailResponse detail = aiSkillService.getDetailForPublishedPage(skillId);
        return completeSkillChatInternal(skillId, req, username, detail, null);
    }

    @Override
    public String completeSkillChat(Long skillId, SkillStreamRequest req, String username) {
        SkillDetailResponse detail = aiSkillService.getDetailForSkillStream(skillId, username);
        StreamWorkspaceContext wsCtx = resolveWorkspaceContext(skillId, req, username);
        return completeSkillChatInternal(skillId, req, username, detail, wsCtx);
    }

    @Override
    public String completePartnerChat(PartnerStreamRequest req, String username) {
        if (req == null || req.getSessionId() == null) {
            throw new com.wanji.common.exception.ServiceException("sessionId 不能为空");
        }
        String userMsg = StrUtil.nullToEmpty(req.getMessage()).trim();
        boolean sessionReset = Boolean.TRUE.equals(req.getSessionReset());
        String currentUserText = buildPlainUserMessageText(userMsg);
        List<Message> promptMessages = List.of(new UserMessage(currentUserText));

        Long instanceId = req.getInstanceId();
        if (instanceId != null) {
            Long skillId = aiSkillInstanceService.requireOwnedInstance(instanceId, username).getCatalogSkillId();
            SkillStreamRequest skillReq = new SkillStreamRequest();
            skillReq.setSessionId(req.getSessionId());
            skillReq.setMessage(userMsg);
            skillReq.setInstanceId(instanceId);
            skillReq.setAttachmentUrls(req.getAttachmentUrls());
            StreamWorkspaceContext wsCtx = resolveWorkspaceContext(skillId, skillReq, username);
            ensureSessionWorkspaceDirs(wsCtx);
            List<String> urls = stageAttachmentUrls(username, wsCtx, skillReq);
            return completeSimpleClawServerSession(
                    "partner-chat", promptMessages, username, userMsg, urls, wsCtx,
                    SimpleClawSessionIds.partner(req.getSessionId()), sessionReset, null);
        }
        String userRoot = skillWorkspaceService.resolveUserWorkspaceRootAbsolutePath(username);
        StreamWorkspaceContext wsCtx = buildWorkspaceContext(null, userRoot, username, req.getSessionId());
        attachmentStagingService.ensureSessionOutputsDir(username, null, req.getSessionId());
        List<String> urls = attachmentStagingService.stageAttachmentUrls(
                username, null, req.getSessionId(), req.getAttachmentUrls());
        return completeSimpleClawServerSession(
                "partner-chat", promptMessages, username, userMsg, urls, wsCtx,
                SimpleClawSessionIds.partner(req.getSessionId()), sessionReset, null);
    }

    // ==================== 智能体聊天页：技能 + 知识库 RAG 串联 ====================

    private static final int RAG_CONTEXT_BLOCK_MAX_CHARS = 4000;
    private static final Duration STAGE_SSE_GAP = Duration.ofMillis(100);

    @Override
    public Flux<Map<String, String>> streamAgentSkillRag(
            AgentSkillRagBridgeRequest req, String username, Long webSearchUserId, Long webSearchDeptId) {
        if (req == null || StrUtil.isBlank(req.getMessage())) {
            return Flux.error(new ServiceException("message 不能为空"));
        }
        String userMessage = req.getMessage().trim();
        String userKey = StrUtil.isNotBlank(req.getExternalUserKey()) ? req.getExternalUserKey()
                : (StrUtil.isNotBlank(username) ? username : "default");
        boolean isAdminSide = StrUtil.isNotBlank(username);

        return Flux.defer(() -> {
            // 1. 会话归属：uniqueKey → agent → session（无则创建）
            AiChatSession session = resolveOrCreateAgentSkillSession(req, userKey);
            AiAgent agent = resolveAgent(req.getUniqueKey());
            // 工作区/附件 staging 用：管理端=登录用户名，公开端=externalUserKey
            String effectiveUser = isAdminSide ? username : userKey;

            // 落库用户消息（独立路径，与 FlowModelServiceImpl 一致）
            AiChatMessage userMsg = persistAgentSkillUserMessage(session, userMessage,
                    req.getSelectedKnowledgeIds(), req.getEnableKnowledge());

            long start = System.currentTimeMillis();
            StringBuilder acc = new StringBuilder();

            Map<String, String> startEvent = event("start",
                    "{\"messageId\":" + userMsg.getId() + ",\"sessionId\":" + session.getId() + "}");

            boolean kbEnabled = !Boolean.FALSE.equals(req.getEnableKnowledge())
                    && CollUtil.isNotEmpty(req.getSelectedKnowledgeIds());
            boolean webEnabled = Boolean.TRUE.equals(req.getEnableWebSearch());

            // 只要开知识库或开联网任一即可走检索管线；否则纯技能模型（无补充上下文）
            if (!kbEnabled && !webEnabled) {
                RetrievalWithContext emptyRetrieval = new RetrievalWithContext("", null, Flux.empty());
                return Flux.just(startEvent)
                        .concatWith(Flux.defer(() -> buildAgentSkillPostRetrievalFlux(
                                session, req, userMessage, effectiveUser, emptyRetrieval, acc, start, userMsg)));
            }

            // 边跑边推：unicast sink + publishOn(1) 逐条推到 SSE。
            Sinks.Many<StageEvent> progressSink = Sinks.many().unicast().onBackpressureBuffer();
            Flux<Map<String, String>> stageKnowledgeFlux = Flux.just(
                    event("stage", "{\"step\":\"knowledge_retrieval\",\"label\":\"知识库搜索中\"}"));
            Flux<Map<String, String>> liveProgressFlux = progressSink.asFlux()
                    .map(this::mapStageEvent)
                    .delayElements(STAGE_SSE_GAP)
                    .publishOn(Schedulers.boundedElastic());
            Mono<RetrievalWithContext> retrievalMono = runRagPipelineMono(
                    agent, session, req, userMessage, webSearchUserId, webSearchDeptId, progressSink).cache();
            Flux<Map<String, String>> postRetrievalFlux = retrievalMono.flatMapMany(retrieval ->
                    buildAgentSkillPostRetrievalFlux(
                            session, req, userMessage, effectiveUser, retrieval, acc, start, userMsg));

            return Flux.just(startEvent)
                    .concatWith(stageKnowledgeFlux)
                    .concatWith(liveProgressFlux.doOnSubscribe(s -> Schedulers.boundedElastic().schedule(retrievalMono::subscribe)))
                    .concatWith(postRetrievalFlux);
        }).subscribeOn(Schedulers.boundedElastic());
    }

    private Mono<RetrievalWithContext> runRagPipelineMono(AiAgent agent, AiChatSession session,
            AgentSkillRagBridgeRequest req, String userMessage, Long webSearchUserId, Long webSearchDeptId,
            Sinks.Many<StageEvent> progressSink) {
        return Mono.fromCallable(() -> {
            try {
                ChatRequest chatReq = new ChatRequest();
                chatReq.setUniqueKey(req.getUniqueKey());
                chatReq.setSessionId(session.getId());
                chatReq.setMessage(userMessage);
                chatReq.setSelectedKnowledgeIds(req.getSelectedKnowledgeIds());
                chatReq.setEnableKnowledge(!Boolean.FALSE.equals(req.getEnableKnowledge()));
                chatReq.setEnableWebSearch(req.getEnableWebSearch());
                chatReq.setAttachmentIds(req.getAttachmentIds());

                ChatPipelineResult pipeline = chatTurnPipelineService.execute(
                        agent, session.getId(), chatReq, null, webSearchUserId, webSearchDeptId, progressSink);
                String block = StrUtil.nullToEmpty(pipeline.getRetrievalContextBlock());
                if (block.length() > RAG_CONTEXT_BLOCK_MAX_CHARS) {
                    block = block.substring(0, RAG_CONTEXT_BLOCK_MAX_CHARS) + "\n…（检索内容过长已截断）";
                }
                emitSkillRetrievalDoneProgress(progressSink, block, pipeline.getRetrievalStats());
                return new RetrievalWithContext(block, pipeline.getRetrievalStats(), Flux.empty());
            } finally {
                StageProgressEmitter.complete(progressSink);
            }
        }).subscribeOn(Schedulers.boundedElastic());
    }

    private Flux<Map<String, String>> buildAgentSkillPostRetrievalFlux(AiChatSession session,
            AgentSkillRagBridgeRequest req, String userMessage, String effectiveUser,
            RetrievalWithContext retrieval, StringBuilder acc, long start, AiChatMessage userMsg) {
        String ragBlock = retrieval.retrievalContextBlock;
        String skillUserText = buildSkillUserTextWithRag(userMessage, ragBlock);

        Flux<Map<String, String>> callingFlux = Flux.just(
                event("stage", "{\"step\":\"skill_calling\",\"label\":\"正在请求技能模型…\"}"),
                event("stage", "{\"step\":\"skill_waiting\",\"label\":\"等待技能模型返回…\"}"))
                .delayElements(STAGE_SSE_GAP);

        StreamWorkspaceContext wsCtx = resolveAgentSkillWorkspaceContext(req, effectiveUser, session.getId());
        ensureSessionWorkspaceDirs(wsCtx);
        List<String> attachmentAbsPaths = resolveAttachmentAbsPaths(req.getAttachmentIds(), session.getId());
        List<String> stagedUrls = stageAttachmentUrls(effectiveUser, wsCtx,
                buildSkillStreamRequestForStaging(session.getId(), userMessage,
                        req.getSkillInstanceId(), attachmentAbsPaths));

        boolean sessionReset = Boolean.TRUE.equals(req.getSessionReset());
        String simpleClawSessionId = SimpleClawSessionIds.agentSkill(session.getId());
        List<Message> promptMessages = List.of(new UserMessage(skillUserText));

        Flux<Map<String, String>> skillFlux = Mono.fromCallable(() ->
                        completeSimpleClawServerSession(
                                "agent-skill-rag sessionId=" + session.getId(),
                                promptMessages, effectiveUser, userMessage, stagedUrls, wsCtx,
                                simpleClawSessionId, sessionReset, null))
                .subscribeOn(Schedulers.boundedElastic())
                .flatMapMany(fullReply -> {
                    acc.append(fullReply);
                    persistAgentSkillAssistantMessage(session, fullReply, null);
                    return Flux.just(event("chunk",
                            "{\"content\":" + JSONUtil.quote(fullReply) + "}"));
                })
                .concatWith(Flux.defer(() -> {
                    long elapsed = System.currentTimeMillis() - start;
                    return Flux.just(event("complete",
                            "{\"elapsedMs\":" + elapsed + ",\"messageId\":" + userMsg.getId() + "}"));
                }))
                .onErrorResume(e -> {
                    log.error("技能串联调用失败 sessionId={}", session.getId(), e);
                    persistAgentSkillAssistantMessage(session, acc.toString(), null);
                    String errData = "{\"code\":\"SKILL_RAG_ERROR\",\"message\":"
                            + JSONUtil.quote(StrUtil.nullToEmpty(e.getMessage())) + "}";
                    return Flux.just(event("error", errData));
                });

        return Flux.concat(callingFlux, skillFlux);
    }

    private void emitSkillRetrievalDoneProgress(Sinks.Many<StageEvent> progressSink, String block,
            com.wanji.know.chat.retrieval.RetrievalStageStats stats) {
        java.util.Map<String, Object> data = new java.util.LinkedHashMap<>();
        if (stats != null) {
            if (stats.isShortCircuited()) {
                data.put("shortCircuited", true);
            } else {
                data.put("esHits", stats.getEsHits());
                if (stats.isRerankUsed()) {
                    data.put("rerankKept", stats.getRerankKept());
                    data.put("rerankIn", stats.getRerankIn());
                }
            }
        }
        int kbHit = stats != null ? stats.getRerankKept() : 0;
        boolean hasBlock = StrUtil.isNotBlank(block);
        data.put("kbCount", hasBlock ? Math.max(kbHit, 1) : 0);
        String label = hasBlock ? "已检索知识库相关文档" : "知识库未命中";
        StageProgressEmitter.emitNext(progressSink, StageEvent.of("retrieval_done", label, data));
    }

    private Map<String, String> mapStageEvent(StageEvent se) {
        JSONObject d = JSONUtil.createObj().set("step", se.getStep());
        if (se.getLabel() != null) {
            d.set("label", se.getLabel());
        }
        if (se.getData() != null && !se.getData().isEmpty()) {
            d.putAll(se.getData());
        }
        return event("stage", d.toString());
    }

    private Map<String, String> buildRetrievalDoneEvent(RetrievalWithContext retrieval) {
        JSONObject json = JSONUtil.createObj().set("step", "retrieval_done");
        if (retrieval.stats != null) {
            if (retrieval.stats.isShortCircuited()) {
                json.set("shortCircuited", true);
            } else {
                json.set("esHits", retrieval.stats.getEsHits());
                if (retrieval.stats.isRerankUsed()) {
                    json.set("rerankKept", retrieval.stats.getRerankKept());
                    json.set("rerankIn", retrieval.stats.getRerankIn());
                }
            }
        }
        int kbHit = retrieval.stats != null ? retrieval.stats.getRerankKept() : 0;
        boolean hasBlock = StrUtil.isNotBlank(retrieval.retrievalContextBlock);
        json.set("kbCount", hasBlock ? Math.max(kbHit, 1) : 0);
        json.set("label", hasBlock ? "已检索知识库相关文档" : "知识库未命中");
        return event("stage", json.toString());
    }

    /** 有检索块时拼「原问题 + 知识库补充资料」，否则纯原问题（对齐 completePartnerChat 行为）。 */
    private String buildSkillUserTextWithRag(String userMessage, String ragBlock) {
        String q = StrUtil.nullToEmpty(userMessage).trim();
        if (StrUtil.isBlank(q)) {
            q = "（用户未输入文字说明）";
        }
        if (StrUtil.isBlank(ragBlock)) {
            return q;
        }
        return q + "\n\n【知识库补充资料】\n" + ragBlock.trim();
    }

    private AiAgent resolveAgent(String uniqueKey) {
        if (StrUtil.isBlank(uniqueKey)) {
            throw new ServiceException("uniqueKey 不能为空");
        }
        List<AiAgent> agents = aiAgentMapper.selectList(
                new LambdaQueryWrapper<AiAgent>().eq(AiAgent::getUniqueKey, uniqueKey));
        if (CollUtil.isEmpty(agents)) {
            throw new ServiceException("智能体不存在");
        }
        return agents.get(0);
    }

    private AiChatSession resolveOrCreateAgentSkillSession(AgentSkillRagBridgeRequest req, String userKey) {
        if (req.getSessionId() != null) {
            AiChatSession session = aiChatSessionMapper.selectById(req.getSessionId());
            if (session == null || (session.getDeleted() != null && session.getDeleted() > 0)) {
                throw new ServiceException("会话不存在或已删除");
            }
            return session;
        }
        AiAgent agent = resolveAgent(req.getUniqueKey());
        String title = StrUtil.isNotBlank(req.getTitle())
                ? req.getTitle()
                : (StrUtil.isNotBlank(req.getMessage())
                        ? req.getMessage().substring(0, Math.min(50, req.getMessage().length()))
                        : "技能对话");
        AiChatSession session = new AiChatSession();
        session.setAgentId(agent.getId());
        session.setTitle(title);
        session.setUserKey(userKey);
        aiChatSessionMapper.insert(session);
        return session;
    }

    /** 技能工作区上下文：管理端按 instanceId 解析个人工作区；公开端用 userRoot。 */
    private StreamWorkspaceContext resolveAgentSkillWorkspaceContext(AgentSkillRagBridgeRequest req,
            String username, Long sessionId) {
        Long instanceId = req.getSkillInstanceId();
        if (instanceId != null) {
            // 落到 resolveWorkspaceContext 复用所有权校验与路径解析
            SkillStreamRequest skillReq = new SkillStreamRequest();
            skillReq.setSessionId(sessionId);
            skillReq.setInstanceId(instanceId);
            // catalogSkillId 由 requireOwnedInstance 解析，此处传 0 占位后内部覆盖
            Long catalogSkillId = aiSkillInstanceService.requireOwnedInstance(instanceId, username).getCatalogSkillId();
            return resolveWorkspaceContext(catalogSkillId, skillReq, username);
        }
        // 公开端 / 未带 instanceId：用用户级根工作区
        String userRoot = skillWorkspaceService.resolveUserWorkspaceRootAbsolutePath(
                StrUtil.isNotBlank(username) ? username : "default");
        return buildWorkspaceContext(null, userRoot,
                StrUtil.isNotBlank(username) ? username : "default", sessionId);
    }

    private SkillStreamRequest buildSkillStreamRequestForStaging(Long sessionId, String message,
            Long instanceId, List<String> attachmentAbsPaths) {
        SkillStreamRequest skillReq = new SkillStreamRequest();
        skillReq.setSessionId(sessionId);
        skillReq.setMessage(message);
        skillReq.setInstanceId(instanceId);
        skillReq.setAttachmentUrls(attachmentAbsPaths);
        return skillReq;
    }

    /** agentChat 附件 ID → filePath 列表（交给 staging 归一为 profile 绝对路径）。 */
    private List<String> resolveAttachmentAbsPaths(List<Long> attachmentIds, Long sessionId) {
        if (CollUtil.isEmpty(attachmentIds)) {
            return List.of();
        }
        List<String> paths = new ArrayList<>();
        for (Long id : attachmentIds) {
            if (id == null || id <= 0) {
                continue;
            }
            AiChatAttachment att = aiChatAttachmentService.getAttachment(id);
            if (att == null) {
                continue;
            }
            if (sessionId != null && att.getSessionId() != null && !sessionId.equals(att.getSessionId())) {
                log.warn("[AgentSkillRag] 附件 session 不匹配，已忽略: attachmentId={} attSession={} reqSession={}",
                        id, att.getSessionId(), sessionId);
                continue;
            }
            if (StrUtil.isNotBlank(att.getFilePath())) {
                paths.add(att.getFilePath());
            }
        }
        return paths;
    }

    private AiChatMessage persistAgentSkillUserMessage(AiChatSession session, String message,
            List<Long> selectedKnowledgeIds, Boolean enableKnowledge) {
        AiChatMessage msg = new AiChatMessage();
        msg.setSessionId(session.getId());
        msg.setRole("user");
        msg.setContent(message);
        msg.setMessageOrder(getNextAgentSkillMessageOrder(session.getId()));
        if (CollUtil.isNotEmpty(selectedKnowledgeIds)) {
            msg.setSelectedKnowledgeIds(String.join(",",
                    selectedKnowledgeIds.stream().map(String::valueOf).toList()));
        }
        msg.setCreateTime(new java.util.Date());
        aiChatMessageMapper.insert(msg);
        return msg;
    }

    private AiChatMessage persistAgentSkillAssistantMessage(AiChatSession session, String reply, String modelName) {
        AiChatMessage msg = new AiChatMessage();
        msg.setSessionId(session.getId());
        msg.setRole("assistant");
        msg.setContent(StrUtil.nullToEmpty(reply));
        msg.setMessageOrder(getNextAgentSkillMessageOrder(session.getId()));
        if (StrUtil.isNotBlank(modelName)) {
            msg.setChatModelName(modelName);
        }
        msg.setCreateTime(new java.util.Date());
        aiChatMessageMapper.insert(msg);
        return msg;
    }

    private Integer getNextAgentSkillMessageOrder(Long sessionId) {
        AiChatMessage last = aiChatMessageMapper.selectOne(
                new LambdaQueryWrapper<AiChatMessage>()
                        .eq(AiChatMessage::getSessionId, sessionId)
                        .orderByDesc(AiChatMessage::getMessageOrder)
                        .last("LIMIT 1"));
        return last != null && last.getMessageOrder() != null ? last.getMessageOrder() + 1 : 1;
    }

    private static Map<String, String> event(String eventType, String data) {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("eventType", eventType);
        m.put("data", data);
        return m;
    }

    /** 检索结果 + 进度通道承载。 */
    private record RetrievalWithContext(
            String retrievalContextBlock,
            com.wanji.know.chat.retrieval.RetrievalStageStats stats,
            Flux<Map<String, String>> progressFlux) {}

    /**
     * SimpleClaw server 会话模式：body 仅当前 user 一条，历史由 SimpleClaw 持久化。
     */
    private String completeSimpleClawServerSession(String scene, List<Message> promptMessages, String username,
            String userMsg, List<String> urls, StreamWorkspaceContext wsCtx, String simpleClawSessionId,
            boolean sessionReset, SkillDetailResponse detailForFallback) {
        ensureSessionWorkspaceDirs(wsCtx);
        AiModel skillModelRow = resolveSkillModelForUser(username);
        if (skillModelRow == null) {
            log.warn("技能模型未配置，使用占位非流式回复");
            if (detailForFallback != null) {
                return buildFallbackReplyText(detailForFallback, userMsg, urls, wsCtx);
            }
            if (wsCtx != null && wsCtx.instanceId() != null) {
                return buildFallbackReplyText(
                        aiSkillService.getDetailForSkillStream(
                                aiSkillInstanceService.requireOwnedInstance(wsCtx.instanceId(), username)
                                        .getCatalogSkillId(), username),
                        userMsg, urls, wsCtx);
            }
            return "（智能伙伴模拟回复：请在模型管理中添加并开启「技能模型」后使用真实大模型。）\n\n" + userMsg;
        }
        String postUrl = OpenAiCompatSupport.resolveOpenAiChatCompletionsUrl(skillModelRow);
        if (StrUtil.isBlank(postUrl)) {
            throw new com.wanji.common.exception.ServiceException("技能模型地址未配置");
        }
        JSONObject modelCfg = StrUtil.isNotBlank(skillModelRow.getConfig())
                ? JSONUtil.parseObj(skillModelRow.getConfig()) : new JSONObject();
        String bodyJson = OpenAiCompatSupport.buildOpenAiRequestJsonFromMessages(skillModelRow, modelCfg, promptMessages, false);
        if (StrUtil.isBlank(bodyJson)) {
            throw new com.wanji.common.exception.ServiceException("技能模型请求体为空");
        }
        HttpClient http = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(Duration.ofSeconds(30))
                .build();
        Long skillInstanceId = wsCtx != null ? wsCtx.instanceId() : null;
        String outputDir = wsCtx != null ? wsCtx.sessionOutputsDir() : null;

        logSkillModelUpstreamRequest(scene, skillModelRow, postUrl, false, username, skillInstanceId, urls,
                outputDir, simpleClawSessionId, sessionReset, bodyJson);

        com.wanji.common.exception.ServiceException lastBusy = null;
        for (int attempt = 0; attempt <= SIMPLECLAW_SESSION_BUSY_MAX_RETRIES; attempt++) {
            HttpRequest.Builder rb = HttpRequest.newBuilder()
                    .uri(URI.create(postUrl))
                    .timeout(SkillStreamTimeouts.UPSTREAM_HTTP_TIMEOUT)
                    .header("Content-Type", "application/json; charset=UTF-8")
                    .header("Accept", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(bodyJson, StandardCharsets.UTF_8));
            if (StrUtil.isNotBlank(skillModelRow.getApiKey())) {
                rb.header("Authorization", "Bearer " + skillModelRow.getApiKey());
            }
            applySimpleClawUpstreamHeaders(rb, username, skillInstanceId, urls, outputDir);
            applySimpleClawSessionHeaders(rb, simpleClawSessionId, sessionReset);

            try {
                HttpResponse<String> resp = http.send(rb.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
                int code = resp.statusCode();
                String errBody = resp.body();
                if (code == 409 && isSimpleClawSessionBusy(errBody)) {
                    lastBusy = new com.wanji.common.exception.ServiceException("技能模型会话处理中，请稍后重试");
                    if (attempt < SIMPLECLAW_SESSION_BUSY_MAX_RETRIES) {
                        long backoff = SIMPLECLAW_SESSION_BUSY_BACKOFF_MS[
                                Math.min(attempt, SIMPLECLAW_SESSION_BUSY_BACKOFF_MS.length - 1)];
                        log.info("SimpleClaw SESSION_BUSY session={} attempt={} backoffMs={}", simpleClawSessionId,
                                attempt + 1, backoff);
                        Thread.sleep(backoff);
                        continue;
                    }
                    throw lastBusy;
                }
                if (code < 200 || code >= 300) {
                    log.warn("SimpleClaw 非流式上游 HTTP {} scene={} url={} body={}", code, scene, postUrl, errBody);
                    throw new com.wanji.common.exception.ServiceException(
                            "技能模型返回 HTTP " + code + "：" + StrUtil.nullToEmpty(errBody));
                }
                logSimpleClawSessionMeta(errBody);
                SimpleClawResponseParser.throwIfErrorPayload(errBody);
                return OpenAiCompatSupport.extractAssistantContentFromOpenAiResponse(errBody);
            } catch (com.wanji.common.exception.ServiceException e) {
                throw e;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new com.wanji.common.exception.ServiceException("技能模型调用被中断");
            } catch (Exception e) {
                log.error("SimpleClaw 非流式调用失败 scene={} url={}", scene, postUrl, e);
                throw new com.wanji.common.exception.ServiceException(
                        "技能模型调用失败：" + (e.getMessage() != null ? e.getMessage() : "上游异常"));
            }
        }
        throw lastBusy != null ? lastBusy
                : new com.wanji.common.exception.ServiceException("技能模型会话繁忙，请稍后重试");
    }

    private static void applySimpleClawSessionHeaders(HttpRequest.Builder rb, String sessionId,
            boolean sessionReset) {
        rb.header(HDR_SIMPLECLAW_SESSION, sessionId);
        rb.header(HDR_SIMPLECLAW_SESSION_MODE, SIMPLECLAW_SESSION_MODE_SERVER);
        if (sessionReset) {
            rb.header(HDR_SIMPLECLAW_SESSION_RESET, "true");
        }
    }

    private static boolean isSimpleClawSessionBusy(String errBody) {
        if (StrUtil.isBlank(errBody)) {
            return false;
        }
        return errBody.contains("SESSION_BUSY");
    }

    private static void logSimpleClawSessionMeta(String body) {
        if (StrUtil.isBlank(body)) {
            return;
        }
        try {
            JSONObject root = JSONUtil.parseObj(body);
            JSONObject session = root.getJSONObject("simpleclaw_session");
            if (session != null && !session.isEmpty()) {
                log.info("SimpleClaw session meta session_id={} turn_count={} compaction_count={} estimated_chars={}",
                        session.getStr("session_id"),
                        session.get("turn_count"),
                        session.get("compaction_count"),
                        session.get("estimated_chars"));
            }
        } catch (Exception e) {
            log.debug("解析 simpleclaw_session 失败: {}", e.toString());
        }
    }

    /** SimpleClaw 上游通过请求头识别用户/技能实例/附件/产出目录；partner server 模式 messages 仅当前 user 一条。 */
    private static String buildPlainUserMessageText(String userMsg) {
        String q = StrUtil.nullToEmpty(userMsg).trim();
        return StrUtil.isBlank(q) ? "（用户未输入文字说明）" : q;
    }

    private static void applySimpleClawUpstreamHeaders(HttpRequest.Builder rb, String username, Long skillInstanceId,
            List<String> attachmentAbsPaths, String sessionOutputsDirAbs) {
        applySimpleClawUserHeader(rb, username);
        if (skillInstanceId != null) {
            rb.header("X-SimpleClaw-Skill", String.valueOf(skillInstanceId));
        }
        if (CollUtil.isNotEmpty(attachmentAbsPaths)) {
            applySimpleClawAttachmentsHeader(rb, attachmentAbsPaths);
        }
        applySimpleClawOutputDirHeader(rb, sessionOutputsDirAbs);
    }

    /** JDK HttpClient 请求头仅允许 ASCII；中文用户名等需 Base64 + {@link #HDR_SIMPLECLAW_USER_ENCODING}。 */
    private static void applySimpleClawUserHeader(HttpRequest.Builder rb, String username) {
        if (StrUtil.isBlank(username)) {
            return;
        }
        applyAsciiSafeSimpleClawHeader(rb, HDR_SIMPLECLAW_USER, HDR_SIMPLECLAW_USER_ENCODING, username.trim());
    }

    private static void applyAsciiSafeSimpleClawHeader(HttpRequest.Builder rb, String headerName,
            String encodingHeaderName, String value) {
        if (StrUtil.isBlank(value)) {
            return;
        }
        String trimmed = value.trim();
        if (!isHttpHeaderValueAscii(trimmed)) {
            String b64 = Base64.getEncoder().encodeToString(trimmed.getBytes(StandardCharsets.UTF_8));
            rb.header(headerName, b64);
            rb.header(encodingHeaderName, ATTACHMENTS_ENCODING_BASE64);
        } else {
            rb.header(headerName, trimmed);
        }
    }

    /**
     * 约定模型生成交付文件写入 {@code users/{user}/outputs/}（与 {@code .sessions} 同级，不按 sessionId 分目录）。
     * Header 值为 wanji.profile 下绝对路径；非 ASCII 时 Base64 编码并附带 Encoding 头。
     */
    private static void applySimpleClawOutputDirHeader(HttpRequest.Builder rb, String sessionOutputsDirAbs) {
        applyAsciiSafeSimpleClawHeader(rb, HDR_SIMPLECLAW_OUTPUT_DIR, HDR_SIMPLECLAW_OUTPUT_DIR_ENCODING,
                sessionOutputsDirAbs);
    }

    /**
     * JDK HttpClient 请求头仅允许 ASCII；附件路径含中文等非 ASCII 时需 Base64 编码 JSON 数组，
     * 并附带 {@link #HDR_SIMPLECLAW_ATTACHMENTS_ENCODING}={@value #ATTACHMENTS_ENCODING_BASE64}。
     */
    private static void applySimpleClawAttachmentsHeader(HttpRequest.Builder rb, List<String> attachmentAbsPaths) {
        String json = JSONUtil.toJsonStr(attachmentAbsPaths);
        if (!isHttpHeaderValueAscii(json)) {
            String b64 = Base64.getEncoder().encodeToString(json.getBytes(StandardCharsets.UTF_8));
            rb.header(HDR_SIMPLECLAW_ATTACHMENTS, b64);
            rb.header(HDR_SIMPLECLAW_ATTACHMENTS_ENCODING, ATTACHMENTS_ENCODING_BASE64);
        } else {
            rb.header(HDR_SIMPLECLAW_ATTACHMENTS, json);
        }
    }

    private static boolean isHttpHeaderValueAscii(String value) {
        if (value == null) {
            return true;
        }
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c > 127 || c == '\r' || c == '\n') {
                return false;
            }
        }
        return true;
    }

    private static String formatAttachmentsForLog(List<String> attachmentAbsPaths) {
        if (CollUtil.isEmpty(attachmentAbsPaths)) {
            return "未传";
        }
        String json = JSONUtil.toJsonStr(attachmentAbsPaths);
        if (isHttpHeaderValueAscii(json)) {
            return json;
        }
        String b64 = Base64.getEncoder().encodeToString(json.getBytes(StandardCharsets.UTF_8));
        return ATTACHMENTS_ENCODING_BASE64 + ":" + b64;
    }

    private void logSkillModelUpstreamRequest(String scene, AiModel skillModel, String postUrl, boolean stream,
            String username, Long skillInstanceId, List<String> attachmentAbsPaths, String sessionOutputsDirAbs,
            String bodyJson) {
        logSkillModelUpstreamRequest(scene, skillModel, postUrl, stream, username, skillInstanceId,
                attachmentAbsPaths, sessionOutputsDirAbs, null, null, bodyJson);
    }

    private void logSkillModelUpstreamRequest(String scene, AiModel skillModel, String postUrl, boolean stream,
            String username, Long skillInstanceId, List<String> attachmentAbsPaths, String sessionOutputsDirAbs,
            String simpleClawSessionId, Boolean sessionReset, String bodyJson) {
        log.info(
                "技能模型上游请求 scene={} url={} stream={} modelName={} modelId={} hasApiKey={} "
                        + "X-SimpleClaw-User={} X-SimpleClaw-Session={} X-SimpleClaw-Session-Mode={} "
                        + "X-SimpleClaw-Session-Reset={} X-SimpleClaw-Skill={} X-SimpleClaw-Attachments={} "
                        + "X-SimpleClaw-Output-Dir={} bodyBytes={} body={}",
                scene,
                postUrl,
                stream,
                skillModel != null ? StrUtil.nullToEmpty(skillModel.getModelName()) : "",
                skillModel != null ? skillModel.getId() : null,
                skillModel != null && StrUtil.isNotBlank(skillModel.getApiKey()),
                StrUtil.nullToEmpty(username),
                StrUtil.blankToDefault(simpleClawSessionId, "未传"),
                simpleClawSessionId != null ? SIMPLECLAW_SESSION_MODE_SERVER : "未传",
                sessionReset != null ? sessionReset : "未传",
                skillInstanceId != null ? skillInstanceId : "未传",
                formatAttachmentsForLog(attachmentAbsPaths),
                formatOutputDirForLog(sessionOutputsDirAbs),
                bodyJson != null ? bodyJson.getBytes(StandardCharsets.UTF_8).length : 0,
                bodyJson);
    }

    private static String formatOutputDirForLog(String sessionOutputsDirAbs) {
        if (StrUtil.isBlank(sessionOutputsDirAbs)) {
            return "未传";
        }
        String value = sessionOutputsDirAbs.trim();
        if (isHttpHeaderValueAscii(value)) {
            return value;
        }
        String b64 = Base64.getEncoder().encodeToString(value.getBytes(StandardCharsets.UTF_8));
        return ATTACHMENTS_ENCODING_BASE64 + ":" + b64;
    }

    private String completeSkillChatInternal(Long skillId, SkillStreamRequest req, String username,
            SkillDetailResponse detail, StreamWorkspaceContext wsCtx) {
        String userMsg = userMsgFromReq(req);
        if (wsCtx == null) {
            Long instanceId = req != null ? req.getInstanceId() : null;
            String workspacePath;
            if (instanceId != null) {
                aiSkillInstanceService.requireOwnedInstance(instanceId, username);
                workspacePath = aiSkillInstanceService.resolveWorkspaceAbsolutePath(instanceId, username);
            } else {
                workspacePath = skillWorkspaceService.resolveUserWorkspaceRootAbsolutePath(username);
            }
            wsCtx = buildWorkspaceContext(instanceId, workspacePath, username, req != null ? req.getSessionId() : null);
        }
        ensureSessionWorkspaceDirs(wsCtx);
        List<String> urls = stageAttachmentUrls(username, wsCtx, req);

        String currentUserText = buildPlainUserMessageText(userMsg);
        List<Message> promptMessages = List.of(new UserMessage(currentUserText));
        boolean sessionReset = resolveSkillSessionReset(req, skillId, username);
        String sessionHeader = resolveSkillSimpleClawSessionId(req);
        return completeSimpleClawServerSession(
                "skill-chat skillId=" + skillId, promptMessages, username, userMsg, urls, wsCtx,
                sessionHeader, sessionReset, detail);
    }

    private static String resolveSkillSimpleClawSessionId(SkillStreamRequest req) {
        if (req != null && req.getSessionId() != null) {
            return SimpleClawSessionIds.skill(req.getSessionId());
        }
        return "skill-adhoc";
    }

    private boolean resolveSkillSessionReset(SkillStreamRequest req, Long skillId, String username) {
        if (req != null && req.getSessionReset() != null) {
            return Boolean.TRUE.equals(req.getSessionReset());
        }
        if (req == null || req.getSessionId() == null) {
            return true;
        }
        List<AiSkillChatMessage> msgs = aiSkillChatService.listMessagesForSkillStream(
                skillId, req.getSessionId(), username);
        long userCount = msgs.stream()
                .filter(m -> m != null && "user".equalsIgnoreCase(m.getRole()))
                .count();
        return userCount <= 1;
    }

    private static String buildFallbackReplyText(SkillDetailResponse detail, String userMsg, List<String> urls,
            StreamWorkspaceContext wsCtx) {
        String meta = buildUserPayload(detail, userMsg, urls, wsCtx);
        return "（技能模拟回复：请在模型管理中添加并开启「技能模型」后使用真实大模型；"
                + "真实环境下由技能模型按【个人工作区路径】读取 SKILL.md。）\n\n" + meta;
    }

    private AiModel resolveSkillModelForUser(String username) {
        Long prefId = partnerSettingsService.getSkillModelId(username);
        if (prefId != null) {
            AiModel pref = aiModelMapper.selectById(prefId);
            if (pref != null && "1".equals(pref.getStatus()) && MODEL_TYPE_SKILL.equals(pref.getModelType())) {
                return pref;
            }
        }
        return resolveFirstEnabledSkillModel();
    }

    private AiModel resolveFirstEnabledSkillModel() {
        List<AiModel> list = aiModelMapper.selectEnabledListByModelType(MODEL_TYPE_SKILL);
        if (CollUtil.isEmpty(list)) {
            return null;
        }
        return list.get(0);
    }

    /**
     * 直连上游技能 SSE：不注入本机 ack/status/DONE，仅透传 event + data。
     */
    private void streamSkillPassthroughUpstream(AiModel skillModel, JSONObject modelCfg, Long skillId,
            SkillDetailResponse detail, SkillStreamRequest req, String userMsg, List<String> urls, String username,
            StreamWorkspaceContext wsCtx, SseEmitter emitter, HttpServletRequest httpRequest,
            String simpleClawSessionId, boolean sessionReset) {
        String postUrl = OpenAiCompatSupport.resolveOpenAiChatCompletionsUrl(skillModel);
        String currentUserText = buildPlainUserMessageText(userMsg);
        List<Message> promptMessages = List.of(new UserMessage(currentUserText));
        String bodyJson = OpenAiCompatSupport.buildOpenAiRequestJsonFromMessages(skillModel, modelCfg, promptMessages, true);
        if (StrUtil.isBlank(bodyJson)) {
            log.warn("技能 SSE 上游请求体为空，拒绝发送 url={}", postUrl);
            try {
                emitter.send(SseEmitter.event().data(skillSseChatChunkJson(
                        "\n\n【错误】技能模型请求体为空，请检查模型名称与消息组装逻辑。")).build());
                emitter.complete();
            } catch (Exception ex) {
                emitter.completeWithError(ex);
            }
            return;
        }
        final byte[] bodyBytes = bodyJson.getBytes(StandardCharsets.UTF_8);
        if (bodyBytes.length == 0) {
            log.warn("技能 SSE 上游请求体编码后长度为 0，拒绝发送 url={}", postUrl);
            try {
                emitter.send(SseEmitter.event().data(skillSseChatChunkJson(
                        "\n\n【错误】技能模型请求体编码异常。")).build());
                emitter.complete();
            } catch (Exception ex) {
                emitter.completeWithError(ex);
            }
            return;
        }

        AtomicBoolean clientGone = new AtomicBoolean(false);
        Runnable onClientGone = () -> clientGone.set(true);
        emitter.onCompletion(onClientGone);
        emitter.onTimeout(onClientGone);
        emitter.onError(e -> onClientGone.run());
        scheduleAsyncDisconnectSignals(httpRequest, onClientGone);

        Long skillInstanceIdForLog = wsCtx != null ? wsCtx.instanceId() : null;
        String outputDirForLog = wsCtx != null ? wsCtx.sessionOutputsDir() : null;
        logSkillModelUpstreamRequest("skill-stream skillId=" + skillId, skillModel, postUrl, true, username,
                skillInstanceIdForLog, urls, outputDirForLog, simpleClawSessionId, sessionReset, bodyJson);

        Schedulers.boundedElastic().schedule(() -> {
            HttpClient http = HttpClient.newBuilder()
                    .version(HttpClient.Version.HTTP_1_1)
                    .connectTimeout(Duration.ofSeconds(30))
                    .build();
            String apiKey = StrUtil.nullToEmpty(skillModel.getApiKey());
            Long skillInstanceId = wsCtx != null ? wsCtx.instanceId() : null;
            String outputDir = wsCtx != null ? wsCtx.sessionOutputsDir() : null;

            for (int attempt = 0; attempt <= SIMPLECLAW_SESSION_BUSY_MAX_RETRIES; attempt++) {
                if (clientGone.get()) {
                    return;
                }
                HttpRequest.Builder rb = HttpRequest.newBuilder()
                        .uri(URI.create(postUrl))
                        .timeout(SkillStreamTimeouts.UPSTREAM_HTTP_TIMEOUT)
                        .header("Content-Type", "application/json; charset=UTF-8")
                        .header("Accept", "text/event-stream, application/json")
                        .POST(HttpRequest.BodyPublishers.ofByteArray(bodyBytes));
                if (StrUtil.isNotBlank(apiKey)) {
                    rb.header("Authorization", "Bearer " + apiKey);
                }
                applySimpleClawUpstreamHeaders(rb, username, skillInstanceId, urls, outputDir);
                applySimpleClawSessionHeaders(rb, simpleClawSessionId, sessionReset);
                try {
                    HttpResponse<InputStream> resp = http.send(rb.build(), HttpResponse.BodyHandlers.ofInputStream());
                    int code = resp.statusCode();
                    if (code == 409) {
                        String errBody = readAllString(resp.body());
                        if (isSimpleClawSessionBusy(errBody)) {
                            if (attempt < SIMPLECLAW_SESSION_BUSY_MAX_RETRIES) {
                                long backoff = SIMPLECLAW_SESSION_BUSY_BACKOFF_MS[
                                        Math.min(attempt, SIMPLECLAW_SESSION_BUSY_BACKOFF_MS.length - 1)];
                                log.info("SimpleClaw SSE SESSION_BUSY session={} attempt={} backoffMs={}",
                                        simpleClawSessionId, attempt + 1, backoff);
                                Thread.sleep(backoff);
                                continue;
                            }
                            errBody = "技能模型会话处理中，请稍后重试";
                        }
                        log.warn("技能 SSE 透传上游 HTTP {} url={} body={}", code, postUrl, errBody);
                        try {
                            emitter.send(SseEmitter.event().data(skillSseChatChunkJson(
                                    "\n\n【错误】技能模型返回 HTTP " + code + "：" + StrUtil.nullToEmpty(errBody))).build());
                            emitter.complete();
                        } catch (Exception ex) {
                            emitter.completeWithError(ex);
                        }
                        return;
                    }
                    if (code < 200 || code >= 300) {
                        String errBody = readAllString(resp.body());
                        log.warn("技能 SSE 透传上游 HTTP {} url={} body={}", code, postUrl, errBody);
                        try {
                            emitter.send(SseEmitter.event().data(skillSseChatChunkJson(
                                    "\n\n【错误】技能模型返回 HTTP " + code + "：" + StrUtil.nullToEmpty(errBody))).build());
                            emitter.complete();
                        } catch (Exception ex) {
                            emitter.completeWithError(ex);
                        }
                        return;
                    }
                    forwardSseStreamToEmitter(resp.body(), emitter, clientGone);
                    try {
                        emitter.complete();
                    } catch (Exception ignore) {
                        // ignore
                    }
                    return;
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    try {
                        emitter.send(SseEmitter.event().data(skillSseChatChunkJson("\n\n【错误】技能模型调用被中断")).build());
                        emitter.complete();
                    } catch (Exception ex) {
                        emitter.completeWithError(e);
                    }
                    return;
                } catch (Exception e) {
                    log.error("技能 SSE 透传失败 url={}", postUrl, e);
                    try {
                        String em = e.getMessage() != null ? e.getMessage() : "上游连接失败";
                        emitter.send(SseEmitter.event().data(skillSseChatChunkJson("\n\n【错误】" + em)).build());
                        emitter.complete();
                    } catch (Exception ex) {
                        emitter.completeWithError(e);
                    }
                    return;
                }
            }
            try {
                emitter.send(SseEmitter.event().data(skillSseChatChunkJson(
                        "\n\n【错误】技能模型会话处理中，请稍后重试")).build());
                emitter.complete();
            } catch (Exception ex) {
                emitter.completeWithError(ex);
            }
        });
    }

    private static String readAllString(InputStream in) throws IOException {
        if (in == null) {
            return "";
        }
        try (BufferedReader br = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = br.readLine()) != null) {
                sb.append(line).append('\n');
            }
            return sb.toString();
        }
    }

    private void forwardSseStreamToEmitter(InputStream in, SseEmitter emitter, AtomicBoolean aborted)
            throws IOException {
        try (BufferedReader br = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String currentEvent = null;
            StringBuilder dataAcc = new StringBuilder();
            String line;
            while ((line = br.readLine()) != null) {
                if (aborted.get()) {
                    break;
                }
                if (line.isEmpty()) {
                    if (dataAcc.length() > 0) {
                        emitParsedSse(emitter, currentEvent, dataAcc.toString());
                    }
                    currentEvent = null;
                    dataAcc.setLength(0);
                    continue;
                }
                String t = line;
                if (t.startsWith("\uFEFF")) {
                    t = t.substring(1);
                }
                if (t.startsWith(":")) {
                    continue;
                }
                if (t.regionMatches(true, 0, "event:", 0, 6)) {
                    currentEvent = t.substring(6).trim();
                    continue;
                }
                if (t.regionMatches(true, 0, "data:", 0, 5)) {
                    String d = t.length() > 5 ? t.substring(5).stripLeading() : "";
                    if (dataAcc.length() > 0) {
                        dataAcc.append('\n');
                    }
                    dataAcc.append(d);
                    continue;
                }
                // id: / retry: 等忽略
            }
            if (dataAcc.length() > 0 && !aborted.get()) {
                emitParsedSse(emitter, currentEvent, dataAcc.toString());
            }
        }
    }

    private void emitParsedSse(SseEmitter emitter, String eventName, String dataPayload) throws IOException {
        if (StrUtil.isBlank(dataPayload)) {
            return;
        }
        SseEmitter.SseEventBuilder b = SseEmitter.event().data(dataPayload);
        if (StrUtil.isNotBlank(eventName)) {
            b.name(eventName);
        }
        emitter.send(b.build());
    }

    /**
     * 与网关侧带对齐：event:ack；event:status 且 object=simpleclaw.sideband（前端规则）。
     */

    /**
     * 与网关侧带对齐：event:ack；event:status 且 object=simpleclaw.sideband（前端规则）。
     */
    private static void emitSidebandAckAndModelStatus(SseEmitter emitter) throws IOException {
        Map<String, Object> ack = new LinkedHashMap<>();
        ack.put("text", "已收到，正在处理。");
        emitter.send(SseEmitter.event().name("ack").data(JSONUtil.toJsonStr(ack)).build());

        Map<String, Object> st = simpleclawSidebandBase("status");
        st.put("phase", "model");
        st.put("text", "正在请求模型（分析是否需要调用工具）…");
        st.put("iteration", 1);
        emitter.send(SseEmitter.event().name("status").data(JSONUtil.toJsonStr(st)).build());
    }

    private static Map<String, Object> simpleclawSidebandBase(String kind) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("object", "simpleclaw.sideband");
        if (StrUtil.isNotBlank(kind)) {
            m.put("kind", kind);
        }
        return m;
    }

    /** 前端只拼接 object=chat.completion.chunk 的 choices[0].delta.content */
    private static String skillSseChatChunkJson(String deltaContent) {
        if (deltaContent == null) {
            return null;
        }
        Map<String, Object> delta = new LinkedHashMap<>();
        delta.put("content", deltaContent);
        Map<String, Object> choice = new LinkedHashMap<>();
        choice.put("index", 0);
        choice.put("delta", delta);
        choice.put("finish_reason", null);
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("object", "chat.completion.chunk");
        root.put("choices", List.of(choice));
        return JSONUtil.toJsonStr(root);
    }

    /**
     * MVC 异步开始前后各挂一次 Listener，尽量在浏览器/代理断开时标记客户端已离开（上游 HTTP 读可尽早结束）。
     */
    private void scheduleAsyncDisconnectSignals(HttpServletRequest request, Runnable onDisconnect) {
        if (request == null || onDisconnect == null) {
            return;
        }
        Schedulers.boundedElastic().schedule(() -> tryRegisterAsyncDisconnectListener(request, onDisconnect));
        Schedulers.boundedElastic().schedule(() -> tryRegisterAsyncDisconnectListener(request, onDisconnect), 50,
                TimeUnit.MILLISECONDS);
    }

    private void tryRegisterAsyncDisconnectListener(HttpServletRequest request, Runnable onDisconnect) {
        try {
            AsyncContext ac = request.getAsyncContext();
            if (ac == null) {
                return;
            }
            ac.addListener(new AsyncListener() {
                @Override
                public void onComplete(AsyncEvent event) {
                    onDisconnect.run();
                }

                @Override
                public void onTimeout(AsyncEvent event) {
                    onDisconnect.run();
                }

                @Override
                public void onError(AsyncEvent event) {
                    onDisconnect.run();
                }

                @Override
                public void onStartAsync(AsyncEvent event) {
                    // noop
                }
            });
        } catch (IllegalStateException ignored) {
            // async context 尚未就绪
        }
    }

    private static String buildUserPayload(SkillDetailResponse detail, String userMsg,
            List<String> attachmentUrls, StreamWorkspaceContext wsCtx) {
        StringBuilder u = new StringBuilder();
        String display = StrUtil.nullToEmpty(detail.getDisplayName()).trim();
        String enName = StrUtil.nullToEmpty(detail.getName()).trim();
        u.append("【技能名称】").append(StrUtil.isNotBlank(display) ? display : "（未设置）").append("\n");
        u.append("【英文名】").append(StrUtil.isNotBlank(enName) ? enName : "（未设置）").append("\n");
        if (wsCtx != null) {
            if (wsCtx.instanceId() != null) {
                u.append("【实例ID】").append(wsCtx.instanceId()).append("\n");
            }
            u.append("【用户账号】").append(StrUtil.nullToEmpty(wsCtx.username())).append("\n");
            if (StrUtil.isNotBlank(wsCtx.workspaceAbsPath())) {
                u.append("【个人工作区路径】（wanji.profile 下绝对路径，含 SKILL.md）\n");
                u.append(wsCtx.workspaceAbsPath().trim()).append("\n");
            }
            if (StrUtil.isNotBlank(wsCtx.sessionAttachmentsDir())) {
                u.append("【本会话附件目录】\n").append(wsCtx.sessionAttachmentsDir().trim()).append("\n");
            }
            if (StrUtil.isNotBlank(wsCtx.sessionOutputsDir())) {
                u.append("【用户产出目录】\n").append(wsCtx.sessionOutputsDir().trim()).append("\n");
            }
        }
        u.append("\n【用户询问】\n");
        String q = StrUtil.nullToEmpty(userMsg).trim();
        if (StrUtil.isBlank(q)) {
            u.append("（用户未输入文字说明）");
        } else {
            u.append(q);
        }
        if (CollUtil.isNotEmpty(attachmentUrls)) {
            u.append("\n\n【附件访问地址】（基于 wanji.profile 的磁盘绝对路径，供本机读取）\n");
            for (String url : attachmentUrls) {
                u.append("- ").append(url).append("\n");
            }
        }
        return u.toString();
    }

    /** 与旧版 mock-stream 行为一致，便于未配置技能模型时联调（同样不附带 SKILL 正文） */
    private void streamFallbackMock(SseEmitter emitter, SkillDetailResponse detail, String userMsg,
            List<String> urls, StreamWorkspaceContext wsCtx, HttpServletRequest httpRequest) {
        try {
            emitSidebandAckAndModelStatus(emitter);
        } catch (Exception e) {
            log.debug("技能占位流式 ack/status 失败: {}", e.toString());
        }

        String meta = buildUserPayload(detail, userMsg, urls, wsCtx);
        String reply = "（技能模拟回复：请在模型管理中添加并开启「技能模型」后使用真实大模型；"
                + "真实环境下由技能模型按【个人工作区路径】读取 SKILL.md。）\n\n" + meta;

        AtomicBoolean aborted = new AtomicBoolean(false);
        Runnable abortMock = () -> aborted.set(true);
        emitter.onCompletion(abortMock);
        emitter.onTimeout(abortMock);
        emitter.onError(e -> abortMock.run());
        scheduleAsyncDisconnectSignals(httpRequest, abortMock);

        new Thread(() -> {
            try {
                int chunkChars = 48;
                for (int i = 0; i < reply.length(); i += chunkChars) {
                    if (aborted.get()) {
                        return;
                    }
                    int end = Math.min(reply.length(), i + chunkChars);
                    String part = reply.substring(i, end);
                    String chunkJson = skillSseChatChunkJson(part);
                    if (chunkJson != null) {
                        emitter.send(SseEmitter.event().data(chunkJson).build());
                    }
                    Thread.sleep(20);
                }
                if (aborted.get()) {
                    return;
                }
                try {
                    emitter.send(SseEmitter.event().data("[DONE]").build());
                } catch (Exception ignore) {
                    // ignore
                }
                emitter.complete();
            } catch (Exception e) {
                try {
                    emitter.completeWithError(e);
                } catch (Exception ignore) {
                }
            }
        }, "skill-fallback-mock").start();
    }
}
