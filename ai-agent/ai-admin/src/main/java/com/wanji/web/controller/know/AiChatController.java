package com.wanji.web.controller.know;

import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wanji.common.core.controller.BaseController;
import com.wanji.common.core.domain.AjaxResult;
import com.wanji.common.exception.ServiceException;
import com.wanji.common.utils.SecurityUtils;
import com.wanji.know.domain.AiAgent;
import com.wanji.know.domain.AiChatMessage;
import com.wanji.know.domain.AiChatSession;
import com.wanji.know.domain.AiKnowledge;
import com.wanji.know.chat.capability.ChatModelCapability;
import com.wanji.know.chat.capability.ChatModelCapabilityResolver;
import com.wanji.know.dto.response.ChatKnowledgeBaseResponse;
import com.wanji.know.dto.request.ChatRequest;
import com.wanji.know.dto.response.ChatResponseRsult;
import com.wanji.know.dto.request.AgentSkillRagBridgeRequest;
import com.wanji.know.dto.request.FlowChatRequest;
import com.wanji.know.dto.request.TaskChatRequest;
import com.wanji.know.mapper.AiAgentMapper;
import com.wanji.know.mapper.AiChatMessageMapper;
import com.wanji.know.mapper.AiChatSessionMapper;
import com.wanji.know.mapper.AiKnowledgeMapper;
import com.wanji.know.service.IFlowModelService;
import com.wanji.know.service.ISessionKnowledgeSelectionService;
import com.wanji.know.service.IAiChatAttachmentService;
import com.wanji.know.service.IAiChatService;
import com.wanji.know.service.IChatSpeechTranscribeService;
import com.wanji.know.service.IGeneralAgentConfigService;
import com.wanji.know.service.ISkillStreamService;
import com.wanji.know.service.ITaskChatService;
import com.wanji.know.service.IAgentSuggestionFeedbackService;
import com.wanji.know.service.support.AccessibleKnowledgeResolver;
import com.wanji.know.service.support.GeneralAgentRequestGuard;
import com.wanji.know.service.speech.SpeechStreamSessionManager;
import com.wanji.know.service.speech.SpeechStreamSession;
import com.wanji.know.service.StreamContextHolder;
import com.wanji.know.service.support.ChatConcurrencyLimiter;
import com.wanji.know.service.support.DeptAccessGuard;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import reactor.core.Disposable;
import reactor.core.publisher.Flux;
import reactor.core.scheduler.Schedulers;

import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;

/**
 * 聊天Controller
 *
 * @author wanji
 * @date 2026-02-03
 */
@Tag(name = "智能体聊天")
@RestController
@RequiredArgsConstructor
@Slf4j
@RequestMapping("/know/chat")
public class AiChatController extends BaseController {

    private final IAiChatService aiChatService;
    private final ChatModelCapabilityResolver capabilityResolver;
    private final IFlowModelService flowModelService;
    private final ISkillStreamService skillStreamService;
    private final ITaskChatService taskChatService;
    private final IAiChatAttachmentService aiChatAttachmentService;
    private final AiAgentMapper aiAgentMapper;
    private final AiKnowledgeMapper aiKnowledgeMapper;
    private final AiChatMessageMapper aiChatMessageMapper;
    private final AiChatSessionMapper aiChatSessionMapper;
    private final ISessionKnowledgeSelectionService sessionKnowledgeSelectionService;
    private final IChatSpeechTranscribeService chatSpeechTranscribeService;
    private final GeneralAgentRequestGuard generalAgentRequestGuard;
    private final AccessibleKnowledgeResolver accessibleKnowledgeResolver;
    private final IGeneralAgentConfigService generalAgentConfigService;
    private final SpeechStreamSessionManager speechStreamSessionManager;
    private final IAgentSuggestionFeedbackService agentSuggestionFeedbackService;
    private final DeptAccessGuard deptAccessGuard;
    private final ChatConcurrencyLimiter chatConcurrencyLimiter;

    /** 部门归属拒绝提示 */
    private static final String MSG_AGENT_DEPT_DENIED = "没有权限：仅智能体所属部门可访问";

    /**
     * 显式中断流式响应（已废弃：前端改为 AbortController 断开 SSE，由 onCompletion + doOnCancel 入库）。
     */
    @Deprecated
    @Operation(summary = "中断流式回答（已废弃，请客户端断开 SSE）")
    @PostMapping("/abort")
    public AjaxResult abortStream(@RequestParam Long sessionId) {
        StreamContextHolder.StreamContext ctx = StreamContextHolder.CONTEXTS.remove(sessionId);
        if (ctx == null) {
            return success();
        }
        Disposable sub = ctx.subscriptionRef.getAndSet(null);
        if (sub != null) {
            sub.dispose();
            log.info("收到显式中断请求，已取消流式响应 sessionId={}", sessionId);
        }
        Long msgId = ctx.messageIdRef.get();
        String contentToSave = ctx.contentAccum.toString();
        if (msgId != null && !contentToSave.isEmpty()) {
            try {
                aiChatMessageMapper.updateContentById(msgId, contentToSave);
                log.info("已保存中断时的消息内容 messageId={} length={}", msgId, contentToSave.length());
            } catch (Exception ex) {
                log.warn("保存中断消息内容失败 messageId={}", msgId, ex);
            }
        }
        return success();
    }

    /**
     * 发送消息（同步）
     */
    @Operation(summary = "发送消息")
    @PostMapping("/send")
    public AjaxResult sendMessage(@Valid @RequestBody ChatRequest request) {
        AjaxResult err = requireAgentDeptByUniqueKey(request.getUniqueKey());
        if (err != null) {
            return err;
        }
        AiAgent agent = findAgentByUniqueKey(request.getUniqueKey());
        if (agent != null && com.wanji.know.constant.AgentType.GENERAL.equals(agent.getAgentType())) {
            try {
                generalAgentRequestGuard.requireWebAvailable();
                com.wanji.know.dto.general.GeneralChatPrincipal principal = generalAgentRequestGuard.requirePrincipal();
                if (request.getSessionId() != null) {
                    generalAgentRequestGuard.requireOwnedSession(request.getSessionId(), principal);
                }
                if (!Boolean.TRUE.equals(generalAgentConfigService.getConfig().getWebSearchEnabled())) {
                    request.setEnableWebSearch(false);
                }
                request.setExternalUserKey(principal.getUsername());
                request.setUsername(null);
                request.setTicketNo(null);
                request.setChatSource(com.wanji.know.constant.ChatSource.PLATFORM.getCode());
            } catch (com.wanji.common.exception.ServiceException e) {
                return AjaxResult.error(e.getCode() == null ? 403 : e.getCode(), e.getMessage());
            }
        }
        String chatUserKey = currentChatUserKey();
        if (!chatConcurrencyLimiter.tryAcquire(chatUserKey)) {
            return error(chatConcurrencyLimiter.busyMessage());
        }
        try {
            ChatResponseRsult response = aiChatService.chat(request);
            return success(response);
        } finally {
            chatConcurrencyLimiter.release(chatUserKey);
        }
    }

    /**
     * 流式发送消息（SSE）- 使用 SseEmitter + 单次订阅，避免 MVC 对 Flux
     * 的「先订后取消、再在另一线程重订」导致的重复调用大模型与流不结束问题。
     */
    @Operation(summary = "流式发送消息（SSE）- 统一任务管线")
    @PostMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter streamMessage(@Valid @RequestBody TaskChatRequest request, HttpServletResponse response) {
        AjaxResult err = requireAgentDeptByUniqueKey(request.getUniqueKey());
        if (err != null) {
            return sseErrorEmitter("NO_PERMISSION", MSG_AGENT_DEPT_DENIED);
        }
        AiAgent agent = findAgentByUniqueKey(request.getUniqueKey());
        if (agent != null && com.wanji.know.constant.AgentType.GENERAL.equals(agent.getAgentType())) {
            return streamGeneralChat(request, response);
        }
        // 普通 Web 会话身份只取登录态，禁止请求体伪造 externalUserKey/username/ticketNo
        request.setExternalUserKey(null);
        request.setUsername(null);
        request.setTicketNo(null);
        disableSseResponseBuffering(response);
        // 长超时，由服务端在流结束时 complete；客户端断开时 onCompletion/onTimeout 会取消订阅
        long timeoutMs = 5 * 60 * 1000L;
        SseEmitter emitter = new SseEmitter(timeoutMs);

        Flux<Map<String, String>> flux = chatConcurrencyLimiter.limit(currentChatUserKey(),
                taskChatService.streamTaskChat(request, getUsername())
                        .onErrorResume(e -> {
                            log.error("流式响应出错", e);
                            String errorData = String.format("{\"code\":\"%s\",\"message\":\"%s\"}",
                                    "STREAM_ERROR", escapeJsonForSse(e.getMessage()));
                            return Flux.just(Map.of("eventType", "error", "data", errorData));
                        })
                        .doOnComplete(() -> log.info("任务模式流式响应完成")));

        AtomicReference<Disposable> subRef = new AtomicReference<>();
        Disposable subscription = flux
                .subscribeOn(Schedulers.boundedElastic())
                .limitRate(1)
                .subscribe(
                        event -> {
                            String eventType = event.get("eventType");
                            String data = event.get("data");
                            try {
                                emitter.send(SseEmitter.event()
                                        .name(eventType != null ? eventType : "message")
                                        .data(data != null ? data : ""));
                            } catch (IOException e) {
                                log.info("客户端已断开任务模式流");
                                Disposable sub = subRef.get();
                                if (sub != null && !sub.isDisposed()) {
                                    sub.dispose();
                                }
                            }
                        },
                        e -> {
                            try {
                                emitter.completeWithError(e);
                            } catch (Throwable t) {
                                log.warn("completeWithError 失败", t);
                            }
                        },
                        () -> {
                            try {
                                emitter.complete();
                            } catch (Throwable t) {
                                log.warn("emitter.complete 失败", t);
                            }
                        });
        subRef.set(subscription);
        return emitter;
    }

    /**
     * 通用智能体对话流式入口：单轮 streamChatWithMetadata，不进入任务管线。
     *
     * <p>所有守卫与范围校验都在创建 SseEmitter 之前完成，失败时设置真实 HTTP 状态并返回 SSE error。</p>
     */
    private SseEmitter streamGeneralChat(TaskChatRequest request, HttpServletResponse response) {
        com.wanji.know.dto.general.GeneralChatPrincipal principal;
        try {
            generalAgentRequestGuard.requireWebAvailable();
            principal = generalAgentRequestGuard.requirePrincipal();
            if (request.getSessionId() != null) {
                generalAgentRequestGuard.requireOwnedSession(request.getSessionId(), principal);
            }
            if (!Boolean.TRUE.equals(generalAgentConfigService.getConfig().getWebSearchEnabled())) {
                request.setEnableWebSearch(false);
            }
            // 身份只取 Token；Web 入口也覆盖为登录用户名，保持会话 userKey 一致
            request.setExternalUserKey(principal.getUsername());
            request.setUsername(null);
            request.setTicketNo(null);
            request.setChatSource(com.wanji.know.constant.ChatSource.PLATFORM.getCode());
            if (request.isKnowledgeRetrievalEnabled()) {
                boolean defaultAll = request.getSelectedKnowledgeIds() == null;
                List<Long> selected = accessibleKnowledgeResolver.validateAndNormalize(
                        principal.getUserId(), request.getSelectedKnowledgeIds());
                if (selected == null || selected.isEmpty()) {
                    response.setStatus(defaultAll ? 403 : 400);
                    return sseErrorEmitter(defaultAll ? "KB_SCOPE_EMPTY" : "KB_SELECT_EMPTY",
                            defaultAll ? "暂无可检索的知识库，请联系管理员" : "请至少选择一个知识库，或关闭知识库检索");
                }
                request.setSelectedKnowledgeIds(selected);
            }
        } catch (com.wanji.know.exception.GeneralAgentException e) {
            int status = e.getHttpStatus() > 0 ? e.getHttpStatus() : 403;
            response.setStatus(status);
            return sseErrorEmitter("GENERAL_GUARD_DENIED", e.getMessage());
        } catch (com.wanji.common.exception.ServiceException e) {
            int status = e.getCode() == null ? 403 : e.getCode();
            response.setStatus(status);
            return sseErrorEmitter("GENERAL_GUARD_DENIED", e.getMessage());
        }

        disableSseResponseBuffering(response);
        long timeoutMs = 5 * 60 * 1000L;
        SseEmitter emitter = new SseEmitter(timeoutMs);
        Flux<Map<String, String>> flux = chatConcurrencyLimiter.limit(currentChatUserKey(),
                aiChatService.streamChatWithMetadata(request, true, null)
                        .onErrorResume(e -> {
                            log.error("通用智能体流式响应出错", e);
                            String errorData = String.format("{\"code\":\"%s\",\"message\":\"%s\"}",
                                    "STREAM_ERROR", escapeJsonForSse(e.getMessage()));
                            return Flux.just(Map.of("eventType", "error", "data", errorData));
                        }));
        AtomicReference<Disposable> subRef = new AtomicReference<>();
        Disposable subscription = flux
                .subscribeOn(Schedulers.boundedElastic())
                .limitRate(1)
                .subscribe(
                        event -> {
                            String eventType = event.get("eventType");
                            String data = event.get("data");
                            try {
                                emitter.send(SseEmitter.event()
                                        .name(eventType != null ? eventType : "message")
                                        .data(data != null ? data : ""));
                            } catch (IOException e) {
                                log.info("客户端已断开通用智能体流");
                                Disposable sub = subRef.get();
                                if (sub != null && !sub.isDisposed()) {
                                    sub.dispose();
                                }
                            }
                        },
                        e -> {
                            try {
                                emitter.completeWithError(e);
                            } catch (Throwable t) {
                                log.warn("通用智能体 completeWithError 失败", t);
                            }
                        },
                        () -> {
                            try {
                                emitter.complete();
                            } catch (Throwable t) {
                                log.warn("通用智能体 emitter.complete 失败", t);
                            }
                        });
        subRef.set(subscription);
        return emitter;
    }

    /** 按 uniqueKey 加载智能体；用于在 Controller 层按 agent_type 分支 */
    private AiAgent findAgentByUniqueKey(String uniqueKey) {
        if (StrUtil.isBlank(uniqueKey)) {
            return null;
        }
        return aiAgentMapper.selectOne(new LambdaQueryWrapper<AiAgent>()
                .eq(AiAgent::getUniqueKey, uniqueKey)
                .last("LIMIT 1"));
    }

    /**
     * 流程模型（API工作流）流式端点 —— 纯标准 OpenAI、独立分支、不检索知识库、纯文本。
     * 落库在服务层独立完成，端点仅做 SSE 透传。
     */
    @Operation(summary = "流程模型流式回答（API工作流）")
    @PostMapping(value = "/flow-stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter flowStream(@Valid @RequestBody FlowChatRequest request) {
        AjaxResult err = requireAgentDeptByUniqueKey(request.getUniqueKey());
        if (err != null) {
            return sseErrorEmitter("NO_PERMISSION", MSG_AGENT_DEPT_DENIED);
        }
        long timeoutMs = 5 * 60 * 1000L;
        SseEmitter emitter = new SseEmitter(timeoutMs);

        Flux<Map<String, String>> flux = chatConcurrencyLimiter.limit(currentChatUserKey(),
                flowModelService.streamFlowChat(request, getUsername())
                        .onErrorResume(e -> {
                            log.error("流程模型流式响应出错", e);
                            String errorData = String.format("{\"code\":\"%s\",\"message\":\"%s\"}",
                                    "STREAM_ERROR", escapeJsonForSse(e.getMessage()));
                            return Flux.just(Map.of("eventType", "error", "data", errorData));
                        })
                        .doOnComplete(() -> log.info("流程模型流式响应完成")));

        flux.subscribeOn(Schedulers.boundedElastic())
                .subscribe(
                        event -> {
                            String eventType = event.get("eventType");
                            String data = event.get("data");
                            try {
                                emitter.send(SseEmitter.event()
                                        .name(eventType != null ? eventType : "message")
                                        .data(data != null ? data : ""));
                            } catch (IOException e) {
                                log.info("客户端已断开流程模型流");
                            }
                        },
                        e -> {
                            try {
                                emitter.completeWithError(e);
                            } catch (Throwable t) {
                                log.warn("completeWithError 失败", t);
                            }
                        },
                        () -> {
                            try {
                                emitter.complete();
                            } catch (Throwable t) {
                                log.warn("emitter.complete 失败", t);
                            }
                        });
        return emitter;
    }

    /**
     * 智能体聊天页「技能 + 知识库 RAG」串联流式（管理端）。
     * 选了技能时走技能模型管道；开启知识库且检索命中时把 RAG 片段拼进技能模型 user 文本。
     */
    @Operation(summary = "技能串联 RAG 流式回答（技能 + 知识库）")
    @PostMapping(value = "/skill-stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter skillStream(@Valid @RequestBody AgentSkillRagBridgeRequest request) {
        AjaxResult err = requireAgentDeptByUniqueKey(request.getUniqueKey());
        if (err != null) {
            return sseErrorEmitter("NO_PERMISSION", MSG_AGENT_DEPT_DENIED);
        }
        long timeoutMs = 5 * 60 * 1000L;
        SseEmitter emitter = new SseEmitter(timeoutMs);

        // 联网检索额度：在请求线程提前取 userId/deptId（Flux 异步线程无 SecurityContext，取不到会误记为 -1）
        Long webSearchUserId = null;
        Long webSearchDeptId = null;
        try {
            if (SecurityUtils.getLoginUser() != null) {
                webSearchUserId = SecurityUtils.getUserId();
                webSearchDeptId = SecurityUtils.getDeptId();
            }
        } catch (Exception ignore) {
            // 未登录（公开端场景）时保持 null，后端对 userId==null 跳过额度校验并按 -1 记录
        }

        Flux<Map<String, String>> flux = chatConcurrencyLimiter.limit(currentChatUserKey(),
                skillStreamService.streamAgentSkillRag(
                                request, getUsername(), webSearchUserId, webSearchDeptId)
                        .onErrorResume(e -> {
                            log.error("技能串联流式响应出错", e);
                            String errorData = String.format("{\"code\":\"%s\",\"message\":\"%s\"}",
                                    "STREAM_ERROR", escapeJsonForSse(e.getMessage()));
                            return Flux.just(Map.of("eventType", "error", "data", errorData));
                        })
                        .doOnComplete(() -> log.info("技能串联流式响应完成")));

        flux.subscribeOn(Schedulers.boundedElastic())
                .subscribe(
                        event -> {
                            String eventType = event.get("eventType");
                            String data = event.get("data");
                            try {
                                emitter.send(SseEmitter.event()
                                        .name(eventType != null ? eventType : "message")
                                        .data(data != null ? data : ""));
                            } catch (IOException e) {
                                log.info("客户端已断开技能串联流");
                            }
                        },
                        e -> {
                            try {
                                emitter.completeWithError(e);
                            } catch (Throwable t) {
                                log.warn("completeWithError 失败", t);
                            }
                        },
                        () -> {
                            try {
                                emitter.complete();
                            } catch (Throwable t) {
                                log.warn("emitter.complete 失败", t);
                            }
                        });
        return emitter;
    }

    /** Tomcat 默认 8KB 响应缓冲会把小 SSE 攒满再刷出，浏览器里就是很规律的「卡一会、喷一会」。必须在写出前把缓冲关掉。 */
    private static void disableSseResponseBuffering(HttpServletResponse response) {
        if (response == null) {
            return;
        }
        response.setHeader("Cache-Control", "no-cache, no-store, no-transform");
        response.setHeader("X-Accel-Buffering", "no");
        response.setHeader("Connection", "keep-alive");
        try {
            response.setBufferSize(1);
        } catch (IllegalStateException ignored) {
            // 响应已提交时不可再改 buffer
        }
    }

    /** 客户端断开 SSE 时保存部分内容并 cancel 订阅（替代显式 /abort，适配 K8s 多副本）。 */
    private void onSseClientDisconnect(Long sessionId, StreamContextHolder.StreamContext ctx, String scene) {
        Long msgId = ctx.messageIdRef.get();
        String contentToSave = ctx.contentAccum.toString();
        if (msgId != null && !contentToSave.isEmpty()) {
            try {
                aiChatMessageMapper.updateContentById(msgId, contentToSave);
                log.info("客户端断开已保存部分流式内容 scene={} sessionId={} messageId={} length={}",
                        scene, sessionId, msgId, contentToSave.length());
            } catch (Exception ex) {
                log.warn("保存中断消息内容失败 scene={} messageId={}", scene, msgId, ex);
            }
        }
        StreamContextHolder.CONTEXTS.remove(sessionId);
        Disposable sub = ctx.subscriptionRef.getAndSet(null);
        if (sub != null) {
            sub.dispose();
        }
    }

    /** 当前登录用户标识（并发限制用）。 */
    private String currentChatUserKey() {
        try {
            String username = getUsername();
            return StrUtil.isNotBlank(username) ? username : "anonymous";
        } catch (Exception e) {
            return "anonymous";
        }
    }

    private static String escapeJsonForSse(String s) {
        if (s == null)
            return "";
        return s.replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\n", "\\n")
                .replace("\r", "\\r");
    }

    /** 部门归属校验：按 uniqueKey 解析智能体；uniqueKey 为空时跳过（交由会话创建时的部门校验兜底）。 */
    private AjaxResult requireAgentDeptByUniqueKey(String uniqueKey) {
        if (StrUtil.isBlank(uniqueKey)) {
            return null;
        }
        List<AiAgent> agents = aiAgentMapper.selectList(
                new LambdaQueryWrapper<AiAgent>().eq(AiAgent::getUniqueKey, uniqueKey));
        if (agents.isEmpty()) {
            return error("智能体不存在！");
        }
        return deptAccessGuard.check(agents.get(0).getDeptId(), MSG_AGENT_DEPT_DENIED);
    }

    /** 部门归属校验：按 agentId 解析智能体。 */
    private AjaxResult requireAgentDeptByAgentId(Long agentId) {
        if (agentId == null) {
            return error("agentId或uniqueKey必须提供一个！");
        }
        AiAgent agent = aiAgentMapper.selectById(agentId);
        if (agent == null) {
            return error("智能体不存在！");
        }
        return deptAccessGuard.check(agent.getDeptId(), MSG_AGENT_DEPT_DENIED);
    }

    /** 部门归属校验：按 sessionId 反查所属智能体。 */
    private AjaxResult requireAgentDeptBySessionId(Long sessionId) {
        if (sessionId == null) {
            return error("sessionId不能为空");
        }
        AiChatSession session = aiChatSessionMapper.selectById(sessionId);
        if (session == null) {
            return error("会话不存在！");
        }
        AiAgent sessionAgent = aiAgentMapper.selectById(session.getAgentId());
        if (sessionAgent != null
                && !com.wanji.know.constant.AgentType.GENERAL.equals(sessionAgent.getAgentType())
                && !currentChatUserKey().equals(session.getUserKey())) {
            return error("会话不存在或无权访问");
        }
        return requireAgentDeptByAgentId(session.getAgentId());
    }

    private static Long parseOptionalLong(Object value) {
        if (value == null || StrUtil.isBlank(value.toString())) {
            return null;
        }
        return Long.valueOf(value.toString().trim());
    }

    /** 构造携带错误信息的 SSE 响应体（部门拒绝等场景）。 */
    private SseEmitter sseErrorEmitter(String code, String message) {
        SseEmitter emitter = new SseEmitter(5000L);
        try {
            emitter.send(SseEmitter.event()
                    .name("error")
                    .data("{\"code\":\"" + code + "\",\"message\":\"" + escapeJsonForSse(message) + "\"}"));
            emitter.complete();
        } catch (IOException e) {
            emitter.completeWithError(e);
        }
        return emitter;
    }

    /**
     * 创建会话（/know/chat 为登录用户：userKey 使用当前登录用户名，公开页 /public/chat 保持原有逻辑）
     */
    @Operation(summary = "创建会话")
    @PostMapping("/session")
    public AjaxResult createSession(@RequestParam(required = false) Long agentId,
            @RequestParam(required = false) String uniqueKey,
            @RequestParam String title,
            @RequestParam(required = false) String userKey) {
        if (agentId == null && StrUtil.isNotBlank(uniqueKey)) {
            List<AiAgent> agents = aiAgentMapper.selectList(
                    new LambdaQueryWrapper<AiAgent>().eq(AiAgent::getUniqueKey, uniqueKey));
            if (agents.isEmpty()) {
                return error("智能体不存在！");
            }
            agentId = agents.get(0).getId();
        }
        if (agentId == null) {
            return error("agentId或uniqueKey必须提供一个！");
        }
        AjaxResult err = requireAgentDeptByAgentId(agentId);
        if (err != null) {
            return err;
        }
        // 通用智能体：强制登录，会话 userKey 取 Token 用户名
        AiAgent sessionAgent = aiAgentMapper.selectById(agentId);
        String userKeyToUse;
        if (sessionAgent != null && com.wanji.know.constant.AgentType.GENERAL.equals(sessionAgent.getAgentType())) {
            try {
                generalAgentRequestGuard.requireWebAvailable();
                userKeyToUse = generalAgentRequestGuard.requirePrincipal().getUsername();
            } catch (com.wanji.common.exception.ServiceException e) {
                return AjaxResult.error(e.getCode() == null ? 403 : e.getCode(), e.getMessage());
            }
        } else {
            userKeyToUse = StrUtil.isNotBlank(getUsername()) ? getUsername()
                    : (StrUtil.isNotBlank(userKey) ? userKey : "default");
        }
        AiChatSession session = aiChatService.createSession(agentId, title, userKeyToUse);
        return success(session);
    }

    /**
     * 获取会话列表（按 userKey 过滤：普通用户只看自己的，admin 不受权限控制看全部；公开页 /public/chat 保持原有）
     */
    @Operation(summary = "获取会话列表")
    @GetMapping("/sessions")
    public AjaxResult getSessions(@RequestParam(required = false) Long agentId,
            @RequestParam(required = false) String uniqueKey,
            @RequestParam(required = false) String userKey) {
        if (agentId == null && StrUtil.isNotBlank(uniqueKey)) {
            List<AiAgent> agents = aiAgentMapper.selectList(
                    new LambdaQueryWrapper<AiAgent>().eq(AiAgent::getUniqueKey, uniqueKey));
            if (agents.isEmpty()) {
                return error("智能体不存在！");
            }
            agentId = agents.get(0).getId();
        }
        if (agentId == null) {
            return error("agentId或uniqueKey必须提供一个！");
        }
        // 通用智能体：个人页管理员也只看本人会话；普通智能体保持 admin 可看全部
        AiAgent sessionAgent = aiAgentMapper.selectById(agentId);
        String userKeyToUse;
        if (sessionAgent != null && com.wanji.know.constant.AgentType.GENERAL.equals(sessionAgent.getAgentType())) {
            try {
                generalAgentRequestGuard.requireWebAvailable();
                userKeyToUse = generalAgentRequestGuard.requirePrincipal().getUsername();
            } catch (com.wanji.common.exception.ServiceException e) {
                return AjaxResult.error(e.getCode() == null ? 403 : e.getCode(), e.getMessage());
            }
        } else {
            userKeyToUse = isAdmin() ? null
                    : (StrUtil.isNotBlank(getUsername()) ? getUsername()
                            : (StrUtil.isNotBlank(userKey) ? userKey : "default"));
        }
        List<AiChatSession> sessions = aiChatService.getSessions(agentId, userKeyToUse);
        return success(sessions);
    }

    /**
     * 获取会话消息列表
     */
    @Operation(summary = "获取会话消息列表")
    @GetMapping("/messages/{sessionId}")
    public AjaxResult getMessages(@PathVariable Long sessionId,
            @RequestParam(required = false) Long beforeMessageOrder,
            @RequestParam(required = false) Integer pageSize) {
        AjaxResult err = requireGeneralSessionIfNeeded(sessionId);
        if (err != null) {
            return err;
        }
        return success(aiChatService.getMessagesPage(sessionId, beforeMessageOrder, pageSize));
    }

    /**
     * 删除会话
     */
    @Operation(summary = "删除会话")
    @DeleteMapping("/session/{sessionId}")
    public AjaxResult deleteSession(@PathVariable Long sessionId) {
        AjaxResult err = requireGeneralSessionIfNeeded(sessionId);
        if (err != null) {
            return err;
        }
        aiChatService.deleteSession(sessionId);
        return success();
    }

    /**
     * 设置会话置顶
     */
    @Operation(summary = "设置会话置顶")
    @PutMapping("/session/{sessionId}/top")
    public AjaxResult setSessionTop(@PathVariable Long sessionId, @RequestParam Boolean top) {
        AjaxResult err = requireGeneralSessionIfNeeded(sessionId);
        if (err != null) {
            return err;
        }
        aiChatService.setSessionTop(sessionId, top);
        return success();
    }

    /**
     * 手动压缩上下文：上下文进度条 ≥50% 时点击，用 LLM 把会话历史总结为摘要，
     * 后续提问用摘要替换原始历史，使整体上下文占用降到 10% 以内。原文保留、可撤销。
     */
    @Operation(summary = "压缩上下文")
    @PostMapping("/session/{sessionId}/compact")
    public AjaxResult compactSession(@PathVariable Long sessionId) {
        AjaxResult err = requireGeneralSessionIfNeeded(sessionId);
        if (err != null) {
            return err;
        }
        return success(aiChatService.compactSession(sessionId));
    }

    /**
     * 撤销上下文压缩：清空会话历史摘要，恢复原始历史参与上下文。
     */
    @Operation(summary = "撤销压缩上下文")
    @DeleteMapping("/session/{sessionId}/compact")
    public AjaxResult undoCompactSession(@PathVariable Long sessionId) {
        AjaxResult err = requireGeneralSessionIfNeeded(sessionId);
        if (err != null) {
            return err;
        }
        return success(aiChatService.undoCompactSession(sessionId));
    }

    /**
     * 获取智能体关联的知识库列表
     */
    @Operation(summary = "获取智能体关联的知识库列表")
    @GetMapping("/knowledge-bases")
    public AjaxResult getKnowledgeBases(@RequestParam String uniqueKey) {
        // 查找智能体（uniqueKey应该是唯一的，使用selectOne更高效）
        AiAgent agent = aiAgentMapper.selectOne(
                new LambdaQueryWrapper<AiAgent>()
                        .eq(AiAgent::getUniqueKey, uniqueKey)
                        .last("LIMIT 1"));
        if (agent == null) {
            return error("智能体不存在！");
        }

        // 通用智能体：返回当前登录用户可访问的二级库；禁止走 know_ids 固定绑定逻辑
        if (com.wanji.know.constant.AgentType.GENERAL.equals(agent.getAgentType())) {
            generalAgentRequestGuard.requireWebAvailable();
            com.wanji.know.dto.general.GeneralChatPrincipal principal = generalAgentRequestGuard.requirePrincipal();
            return success(accessibleKnowledgeResolver.resolveChatKnowledgeList(principal.getUserId()));
        }

        // 获取关联的知识库ID列表
        if (StrUtil.isBlank(agent.getKnowIds())) {
            return success(List.of());
        }

        // 解析知识库ID并查询知识库详情
        String[] knowIdArray = agent.getKnowIds().split(",");
        List<Long> knowIdList = java.util.Arrays.stream(knowIdArray)
                .filter(StrUtil::isNotBlank)
                .map(Long::parseLong)
                .distinct() // 去重，避免重复查询
                .collect(java.util.stream.Collectors.toList());

        if (knowIdList.isEmpty()) {
            return success(List.of());
        }

        List<ChatKnowledgeBaseResponse> result = com.wanji.know.util.ChatKnowledgeBaseListBuilder
                .build(aiKnowledgeMapper, knowIdList);
        result = result.stream()
                .filter(r -> r != null && Integer.valueOf(2).equals(r.getLevel()))
                .collect(java.util.stream.Collectors.toList());
        return success(result);
    }

    /**
     * 查询会话有效对话模型能力：前端用于历史 skipped 图片提示与上传前能力展示。
     */
    @Operation(summary = "查询会话有效对话模型能力")
    @GetMapping("/session/{sessionId}/capability")
    public AjaxResult sessionCapability(@PathVariable Long sessionId) {
        AjaxResult err = requireGeneralAttachmentSessionIfNeeded(sessionId);
        if (err != null) {
            return err;
        }
        try {
            ChatModelCapability capability = capabilityResolver.resolveForSession(sessionId, null);
            java.util.Map<String, Object> data = new java.util.HashMap<>();
            data.put("modelId", capability.modelId());
            data.put("multimodal", capability.multimodal());
            data.put("image2TextEnabled", capability.image2TextEnabled());
            return success(data);
        } catch (Exception e) {
            return error(e.getMessage());
        }
    }

    /**
     * 获取会话的知识库选择（从 Redis 恢复，跨浏览器有效）
     */
    @Operation(summary = "获取会话知识库选择")
    @GetMapping("/session/{sessionId}/knowledge-selection")
    public AjaxResult getKnowledgeSelection(@PathVariable Long sessionId) {
        AiChatSession session = aiChatSessionMapper.selectById(sessionId);
        if (session == null)
            return error("会话不存在！");
        AjaxResult generalErr = requireGeneralKnowledgeSelectionIfNeeded(sessionId);
        if (generalErr != null) {
            return generalErr;
        }
        if (!isAdmin() && StrUtil.isNotBlank(getUsername()) && !getUsername().equals(session.getUserKey())) {
            return error("无权限访问该会话！");
        }
        Map<String, Object> data = sessionKnowledgeSelectionService.loadSelection(sessionId);
        if (data.isEmpty()) {
            data.put("selectedKnowledgeIds", List.<Long>of());
            data.put("enableWebSearch", false);
            data.put("enableKnowledge", true);
            data.put("hasSelection", false);
        }
        return success(data);
    }

    /**
     * 保存会话的知识库选择（存 Redis，跨浏览器持久化）
     */
    @Operation(summary = "保存会话知识库选择")
    @PutMapping("/session/{sessionId}/knowledge-selection")
    public AjaxResult saveKnowledgeSelection(@PathVariable Long sessionId, @RequestBody Map<String, Object> params) {
        AiChatSession session = aiChatSessionMapper.selectById(sessionId);
        if (session == null)
            return error("会话不存在！");
        AjaxResult generalErr = requireGeneralKnowledgeSelectionIfNeeded(sessionId);
        if (generalErr != null) {
            return generalErr;
        }
        if (!isAdmin() && StrUtil.isNotBlank(getUsername()) && !getUsername().equals(session.getUserKey())) {
            return error("无权限访问该会话！");
        }
        @SuppressWarnings("unchecked")
        List<?> raw = (List<?>) params.get("selectedKnowledgeIds");
        List<Long> ids = raw != null ? raw.stream()
                .map(e -> e instanceof Number ? ((Number) e).longValue() : Long.parseLong(String.valueOf(e)))
                .toList() : List.of();
        Boolean enableWebSearch = params != null && params.containsKey("enableWebSearch")
                ? Boolean.TRUE.equals(params.get("enableWebSearch"))
                : null;
        Boolean enableKnowledge = params != null && params.containsKey("enableKnowledge")
                ? Boolean.TRUE.equals(params.get("enableKnowledge"))
                : null;
        String selectedSkillKey = null;
        if (params != null && params.containsKey("selectedSkillKey")) {
            Object rawKey = params.get("selectedSkillKey");
            selectedSkillKey = rawKey == null ? "" : String.valueOf(rawKey);
        }
        String selectionMode = params != null && params.get("selectionMode") != null
                ? String.valueOf(params.get("selectionMode"))
                : null;
        sessionKnowledgeSelectionService.saveSelection(sessionId, ids, enableWebSearch, enableKnowledge,
                selectedSkillKey, selectionMode);
        return success();
    }

    /**
     * 更新会话标题
     */
    @Operation(summary = "更新会话标题")
    @PutMapping("/session/{sessionId}")
    public AjaxResult updateSession(@PathVariable Long sessionId, @RequestBody java.util.Map<String, String> params) {
        AjaxResult err = requireGeneralSessionIfNeeded(sessionId);
        if (err != null) {
            return err;
        }
        String title = params.get("title");
        if (StrUtil.isBlank(title)) {
            return error("会话标题不能为空！");
        }
        aiChatService.updateSession(sessionId, title);
        return success();
    }

    /**
     * 删除消息
     */
    @Operation(summary = "删除消息")
    @DeleteMapping("/message/{messageId}")
    public AjaxResult deleteMessage(@PathVariable Long messageId) {
        AjaxResult err = requireGeneralMessageIfNeeded(messageId);
        if (err != null) {
            return err;
        }
        aiChatService.deleteMessage(messageId);
        return success();
    }

    /**
     * 重新生成回答（SSE 流式）- 与首次回答共用 streamChatWithMetadata，复用相同的事件格式与 SseEmitter
     * 订阅逻辑，保证 references、格式一致，并支持中断时入库。
     */
    @Operation(summary = "重新生成回答")
    @PostMapping(value = "/message/{messageId}/regenerate", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter regenerateMessage(@PathVariable Long messageId, @RequestBody Map<String, Object> params,
            HttpServletResponse response) {
        disableSseResponseBuffering(response);
        Long sessionId = null;
        if (params != null && params.get("sessionId") != null) {
            Object sid = params.get("sessionId");
            if (sid instanceof Number) {
                sessionId = ((Number) sid).longValue();
            } else if (sid instanceof String) {
                try {
                    sessionId = Long.parseLong((String) sid);
                } catch (NumberFormatException e) {
                    log.warn("sessionId 格式无效: {}", sid);
                }
            }
        }
        Boolean enableWebSearch = params != null && params.containsKey("enableWebSearch")
                ? Boolean.TRUE.equals(params.get("enableWebSearch"))
                : null;
        String message = params != null && params.get("message") != null
                ? params.get("message").toString().trim()
                : null;
        if (StrUtil.isBlank(message))
            message = null;
        if (sessionId == null) {
            SseEmitter emitter = new SseEmitter(5000L);
            try {
                emitter.send(SseEmitter.event()
                        .name("error")
                        .data("{\"code\":\"INVALID_REQUEST\",\"message\":\"sessionId不能为空\"}"));
                emitter.complete();
            } catch (IOException e) {
                emitter.completeWithError(e);
            }
            return emitter;
        }

        AjaxResult deptErr = requireAgentDeptBySessionId(sessionId);
        if (deptErr != null) {
            return sseErrorEmitter("NO_PERMISSION", MSG_AGENT_DEPT_DENIED);
        }
        AjaxResult generalErr = requireGeneralSessionIfNeeded(sessionId);
        if (generalErr != null) {
            response.setStatus(403);
            return sseErrorEmitter("NO_PERMISSION", "会话不存在或无权访问");
        }

        String chatUserKey = currentChatUserKey();
        if (!chatConcurrencyLimiter.tryAcquire(chatUserKey)) {
            return sseErrorEmitter("CHAT_BUSY", chatConcurrencyLimiter.busyMessage());
        }
        aiChatService.warmupEmbeddingModel();
        long timeoutMs = 5 * 60 * 1000L;
        SseEmitter emitter = new SseEmitter(timeoutMs);
        final Long finalSessionId = sessionId;

        List<Long> kbFallback = parseLongIdList(params != null ? params.get("selectedKnowledgeIds") : null);
        Boolean enableKnowledge = params != null && params.containsKey("enableKnowledge")
                ? Boolean.TRUE.equals(params.get("enableKnowledge"))
                : null;
        Flux<Map<String, String>> flux;
        try {
            flux = aiChatService.regenerateMessage(
                    messageId, sessionId, enableWebSearch, message, kbFallback, enableKnowledge)
                    .onErrorResume(e -> {
                        log.error("重新生成流式响应出错", e);
                        String errorData = String.format("{\"code\":\"%s\",\"message\":\"%s\"}",
                                "REGENERATE_ERROR", escapeJsonForSse(e.getMessage()));
                        return Flux.just(Map.of("eventType", "error", "data", errorData));
                    })
                    .doOnComplete(() -> log.info("重新生成流式响应完成"))
                    .doFinally(signal -> chatConcurrencyLimiter.release(chatUserKey));
        } catch (RuntimeException ex) {
            chatConcurrencyLimiter.release(chatUserKey);
            throw ex;
        }

        StreamContextHolder.StreamContext ctx = new StreamContextHolder.StreamContext();
        StreamContextHolder.CONTEXTS.put(finalSessionId, ctx);
        ObjectMapper objectMapper = new ObjectMapper();

        Disposable subscription = flux
                .subscribeOn(Schedulers.boundedElastic())
                .limitRate(1)
                .subscribe(
                        event -> {
                            Disposable sub = ctx.subscriptionRef.get();
                            if (sub != null && sub.isDisposed())
                                return;
                            String eventType = event.get("eventType");
                            String data = event.get("data");
                            if ("start".equals(eventType) && data != null && !data.isEmpty()) {
                                try {
                                    JsonNode node = objectMapper.readTree(data);
                                    if (node.has("messageId"))
                                        ctx.messageIdRef.set(node.get("messageId").asLong());
                                } catch (Exception ignored) {
                                }
                            }
                            if ("chunk".equals(eventType) || "think".equals(eventType) || "complete".equals(eventType)) {
                                if (data != null && !data.isEmpty()) {
                                    try {
                                        JsonNode node = objectMapper.readTree(data);
                                        if (node.has("content") && node.get("content").isTextual())
                                            ctx.contentAccum.append(node.get("content").asText());
                                    } catch (Exception ignored) {
                                    }
                                }
                            }
                            try {
                                emitter.send(SseEmitter.event()
                                        .name(eventType != null ? eventType : "message")
                                        .data(data != null ? data : ""));
                            } catch (IOException e) {
                                log.info("客户端已断开，取消重新生成流式响应 sessionId={}", finalSessionId);
                                Long msgId = ctx.messageIdRef.get();
                                String contentToSave = ctx.contentAccum.toString();
                                if (msgId != null && !contentToSave.isEmpty()) {
                                    try {
                                        aiChatMessageMapper.updateContentById(msgId, contentToSave);
                                        log.info("已保存中断时的消息内容 messageId={} length={}", msgId, contentToSave.length());
                                    } catch (Exception ex) {
                                        log.warn("保存中断消息内容失败 messageId={}", msgId, ex);
                                    }
                                }
                                StreamContextHolder.CONTEXTS.remove(finalSessionId);
                                if (sub != null)
                                    sub.dispose();
                                return;
                            }
                        },
                        e -> {
                            try {
                                emitter.completeWithError(e);
                            } catch (Throwable t) {
                                log.warn("completeWithError 失败", t);
                            }
                        },
                        () -> {
                            try {
                                emitter.complete();
                            } catch (Throwable t) {
                                log.warn("emitter.complete 失败", t);
                            }
                        });
        ctx.subscriptionRef.set(subscription);

        emitter.onCompletion(() -> onSseClientDisconnect(finalSessionId, ctx, "regenerate-completion"));
        emitter.onTimeout(() -> onSseClientDisconnect(finalSessionId, ctx, "regenerate-timeout"));
        emitter.onError(e -> onSseClientDisconnect(finalSessionId, ctx, "regenerate-error"));
        return emitter;
    }

    /**
     * 提交反馈
     * 
     * @param
     */
    @Operation(summary = "提交反馈")
    @PostMapping("/feedback")
    public AjaxResult submitFeedback(@RequestBody java.util.Map<String, Object> params) {
        Long messageId = Long.valueOf(params.get("messageId").toString());
        AjaxResult err = requireGeneralMessageIfNeeded(messageId);
        if (err != null) {
            return err;
        }
        String type = params.get("type").toString();
        String content = params.containsKey("content") ? params.get("content").toString() : "";
        Integer versionOrder = params.containsKey("versionOrder") && params.get("versionOrder") != null
                ? Integer.valueOf(params.get("versionOrder").toString())
                : null;
        List<String> reasonTags = parseReasonTags(params.get("reasonTags"));
        Integer score = params.containsKey("score") && params.get("score") != null
                ? Integer.valueOf(params.get("score").toString())
                : null;
        aiChatService.submitFeedback(messageId, type, content, versionOrder, reasonTags, score);
        return success();
    }

    /**
     * 取消反馈（删除点赞/拉踩）- 支持 DELETE 和 POST（部分代理/网关对 DELETE 支持不佳）
     */
    @Operation(summary = "取消反馈")
    @DeleteMapping("/feedback")
    public AjaxResult cancelFeedbackDelete(@RequestParam Long messageId,
            @RequestParam(required = false) Integer versionOrder) {
        AjaxResult err = requireGeneralMessageIfNeeded(messageId);
        if (err != null) {
            return err;
        }
        aiChatService.cancelFeedback(messageId, versionOrder);
        return success();
    }

    @Operation(summary = "取消反馈(POST)")
    @PostMapping("/feedback/cancel")
    public AjaxResult cancelFeedbackPost(@RequestBody Map<String, Object> params) {
        Long messageId = params != null && params.get("messageId") != null
                ? Long.valueOf(params.get("messageId").toString())
                : null;
        Integer versionOrder = params != null && params.containsKey("versionOrder")
                && params.get("versionOrder") != null
                        ? Integer.valueOf(params.get("versionOrder").toString())
                        : null;
        if (messageId == null)
            return error("messageId不能为空");
        AjaxResult err = requireGeneralMessageIfNeeded(messageId);
        if (err != null) {
            return err;
        }
        aiChatService.cancelFeedback(messageId, versionOrder);
        return success();
    }

    @Operation(summary = "提交智能体建议反馈")
    @PostMapping("/suggestion-feedback")
    public AjaxResult submitSuggestionFeedback(@RequestBody Map<String, Object> params) {
        if (params == null || params.get("agentId") == null) {
            return error("agentId不能为空");
        }
        Long agentId = Long.valueOf(params.get("agentId").toString());
        String presetType = params.get("presetType") != null ? params.get("presetType").toString() : null;
        String content = params.get("content") != null ? params.get("content").toString() : null;
        agentSuggestionFeedbackService.submit(agentId, presetType, content);
        return success("提交成功");
    }

    @Operation(summary = "我的智能体建议反馈列表")
    @GetMapping("/suggestion-feedback/list")
    public AjaxResult listMySuggestionFeedback(@RequestParam Long agentId,
                                               @RequestParam(required = false, defaultValue = "50") int limit) {
        return success(agentSuggestionFeedbackService.listMine(agentId, limit));
    }

    @SuppressWarnings("unchecked")
    private List<String> parseReasonTags(Object raw) {
        if (raw == null)
            return null;
        if (raw instanceof List) {
            List<?> list = (List<?>) raw;
            return list.stream()
                    .map(v -> v != null ? v.toString().trim() : null)
                    .filter(StrUtil::isNotBlank)
                    .collect(java.util.stream.Collectors.toList());
        }
        return null;
    }

    /**
     * 创建附件记录（文件已通过/common/upload上传）
     */
    @Operation(summary = "创建附件记录")
    @PostMapping("/attachments")
    public AjaxResult createAttachment(@RequestBody java.util.Map<String, Object> params) {
        Long sessionId = Long.valueOf(params.get("sessionId").toString());
        AjaxResult err = requireGeneralAttachmentSessionIfNeeded(sessionId);
        if (err != null) {
            return err;
        }
        String fileName = params.get("fileName").toString();
        String originalFileName = params.get("originalFileName").toString();
        String fileType = params.get("fileType").toString();
        Long fileSize = Long.valueOf(params.get("fileSize").toString());
        boolean skipOcr = Boolean.TRUE.equals(params.get("skipOcr"));
        Long aiModelId;
        try {
            aiModelId = parseOptionalLong(params.get("aiModelId"));
        } catch (NumberFormatException e) {
            return error("aiModelId格式无效");
        }
        com.wanji.know.dto.response.AttachmentUploadResponse response = aiChatAttachmentService
                .createAttachment(sessionId, fileName, originalFileName, fileType, fileSize,
                        skipOcr, aiModelId, getUsername());
        return success(response);
    }

    /**
     * 获取附件详情
     */
    @Operation(summary = "获取附件详情")
    @GetMapping("/attachments/{attachmentId}")
    public AjaxResult getAttachment(@PathVariable Long attachmentId) {
        var attachment = aiChatAttachmentService.getAttachment(attachmentId);
        if (attachment == null) {
            return error("附件不存在！");
        }
        AjaxResult err = requireGeneralAttachmentSessionIfNeeded(attachment.getSessionId());
        if (err != null) {
            return err;
        }
        return success(attachment);
    }

    /**
     * 获取会话的所有附件
     */
    @Operation(summary = "获取会话的所有附件")
    @GetMapping("/attachments/session/{sessionId}")
    public AjaxResult getAttachmentsBySession(@PathVariable Long sessionId) {
        AjaxResult err = requireGeneralAttachmentSessionIfNeeded(sessionId);
        if (err != null) {
            return err;
        }
        return success(aiChatAttachmentService.getAttachmentsBySessionId(sessionId));
    }

    /**
     * 删除附件
     */
    @Operation(summary = "删除附件")
    @DeleteMapping("/attachments/{attachmentId}")
    public AjaxResult deleteAttachment(@PathVariable Long attachmentId) {
        var attachment = aiChatAttachmentService.getAttachment(attachmentId);
        if (attachment != null) {
            AjaxResult err = requireGeneralAttachmentSessionIfNeeded(attachment.getSessionId());
            if (err != null) {
                return err;
            }
        }
        aiChatAttachmentService.deleteAttachment(attachmentId);
        return success();
    }

    /**
     * 通用智能体消息端点归属守卫；普通智能体保持原逻辑。
     */
    private AjaxResult requireGeneralMessageIfNeeded(Long messageId) {
        if (messageId == null) {
            return error("messageId不能为空");
        }
        AiChatMessage message = aiChatMessageMapper.selectById(messageId);
        if (message == null) {
            return error("消息不存在！");
        }
        return requireGeneralSessionIfNeeded(message.getSessionId());
    }

    /**
     * 通用智能体附件端点归属守卫；普通智能体保持原逻辑。
     */
    private AjaxResult requireGeneralSessionIfNeeded(Long sessionId) {
        AiChatSession session = aiChatSessionMapper.selectById(sessionId);
        if (session == null) {
            return error("会话不存在！");
        }
        AiAgent agent = aiAgentMapper.selectById(session.getAgentId());
        if (agent != null && com.wanji.know.constant.AgentType.GENERAL.equals(agent.getAgentType())) {
            try {
                generalAgentRequestGuard.requireWebAvailable();
                com.wanji.know.dto.general.GeneralChatPrincipal principal = generalAgentRequestGuard.requirePrincipal();
                generalAgentRequestGuard.requireOwnedSession(session.getId(), principal);
            } catch (com.wanji.common.exception.ServiceException e) {
                return AjaxResult.error(e.getCode() == null ? 403 : e.getCode(), e.getMessage());
            }
        }
        return null;
    }

    /**
     * 附件端点守卫：GENERAL 工作会话按工作归属校验，其余保持聊天守卫。
     */
    private AjaxResult requireGeneralAttachmentSessionIfNeeded(Long sessionId) {
        AiChatSession session = aiChatSessionMapper.selectById(sessionId);
        if (session == null) {
            return error("会话不存在！");
        }
        AiAgent agent = aiAgentMapper.selectById(session.getAgentId());
        if (agent != null && !com.wanji.know.constant.AgentType.GENERAL.equals(agent.getAgentType())
                && !currentChatUserKey().equals(session.getUserKey())) {
            return error("会话不存在或无权访问");
        }
        if (agent != null && com.wanji.know.constant.AgentType.GENERAL.equals(agent.getAgentType())
                && com.wanji.know.constant.ChatSource.WORKBENCH.getCode().equals(session.getSource())) {
            generalAgentRequestGuard.requireWebAvailable();
            com.wanji.know.dto.general.GeneralChatPrincipal principal = generalAgentRequestGuard.requirePrincipal();
            generalAgentRequestGuard.requireOwnedGeneralWorkSession(session.getId(), principal);
            return null;
        }
        return requireGeneralSessionIfNeeded(sessionId);
    }

    /**
     * 知识库选择端点守卫（P0-1 方案 2）：GENERAL 工作会话本人放行，其他进入聊天守卫。
     */
    private AjaxResult requireGeneralKnowledgeSelectionIfNeeded(Long sessionId) {
        AiChatSession session = aiChatSessionMapper.selectById(sessionId);
        if (session == null) {
            return error("会话不存在！");
        }
        AiAgent agent = aiAgentMapper.selectById(session.getAgentId());
        if (agent != null && com.wanji.know.constant.AgentType.GENERAL.equals(agent.getAgentType())
                && com.wanji.know.constant.ChatSource.WORKBENCH.getCode().equals(session.getSource())) {
            generalAgentRequestGuard.requireWebAvailable();
            com.wanji.know.dto.general.GeneralChatPrincipal principal = generalAgentRequestGuard.requirePrincipal();
            generalAgentRequestGuard.requireOwnedGeneralWorkSession(session.getId(), principal);
            return null;
        }
        return requireGeneralSessionIfNeeded(sessionId);
    }

    private static List<Long> parseLongIdList(Object raw) {
        if (!(raw instanceof List<?> list)) {
            return List.of();
        }
        List<Long> ids = new java.util.ArrayList<>();
        for (Object e : list) {
            if (e instanceof Number n) {
                ids.add(n.longValue());
            } else if (e != null) {
                try {
                    ids.add(Long.parseLong(e.toString()));
                } catch (NumberFormatException ignored) {
                    // skip invalid id
                }
            }
        }
        return ids;
    }

    @Operation(summary = "语音转文字（飞书 H5 录音上传）")
    @PostMapping(value = "/speech/transcribe", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public AjaxResult transcribeSpeech(@RequestParam("file") MultipartFile file) {
        if (file == null || file.isEmpty()) {
            return error("请上传音频文件");
        }
        try {
            String text = chatSpeechTranscribeService.transcribe(file.getBytes(),
                    file.getOriginalFilename());
            return success(Map.of("text", text));
        } catch (ServiceException e) {
            return error(e.getMessage());
        } catch (IllegalStateException e) {
            log.warn("语音转写失败: {}", e.getMessage());
            return error(cn.hutool.core.util.StrUtil.blankToDefault(e.getMessage(), "语音识别失败，请稍后重试"));
        } catch (Exception e) {
            log.warn("语音转写失败: {}", e.getMessage(), e);
            return error("语音识别失败，请稍后重试");
        }
    }

    @Operation(summary = "创建流式语音识别会话")
    @PostMapping("/speech/stream/session")
    public AjaxResult createSpeechStreamSession() {
        try {
            SpeechStreamSession session = speechStreamSessionManager.createSession();
            return success(Map.of("sessionId", session.getSessionId()));
        } catch (ServiceException e) {
            return error(e.getMessage());
        } catch (Exception e) {
            log.warn("创建语音流会话失败: {}", e.getMessage(), e);
            return error("无法启动流式语音识别");
        }
    }

    @Operation(summary = "订阅流式语音识别 SSE")
    @GetMapping(value = "/speech/stream/{sessionId}/events", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter speechStreamEvents(@PathVariable String sessionId, HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store, no-transform");
        response.setHeader("X-Accel-Buffering", "no");
        return speechStreamSessionManager.subscribe(sessionId);
    }

    @Operation(summary = "上传 PCM 音频分片")
    @PostMapping(value = "/speech/stream/{sessionId}/chunk", consumes = MediaType.APPLICATION_OCTET_STREAM_VALUE)
    public AjaxResult speechStreamChunk(@PathVariable String sessionId, @RequestBody byte[] body) {
        if (body == null || body.length == 0) {
            return success();
        }
        try {
            speechStreamSessionManager.sendChunk(sessionId, body);
            return success();
        } catch (ServiceException e) {
            return error(e.getMessage());
        } catch (Exception e) {
            log.warn("语音流分片失败: {}", e.getMessage());
            return error("语音分片上传失败");
        }
    }

    @Operation(summary = "取消流式语音识别")
    @PostMapping("/speech/stream/{sessionId}/cancel")
    public AjaxResult speechStreamCancel(@PathVariable String sessionId) {
        speechStreamSessionManager.cancelSession(sessionId);
        return success();
    }

    @Operation(summary = "结束流式语音识别")
    @PostMapping("/speech/stream/{sessionId}/finish")
    public AjaxResult speechStreamFinish(@PathVariable String sessionId) {
        try {
            speechStreamSessionManager.finish(sessionId);
            return success();
        } catch (ServiceException e) {
            return error(e.getMessage());
        } catch (Exception e) {
            log.warn("结束语音流失败: {}", e.getMessage());
            return error("结束语音识别失败");
        }
    }

}
