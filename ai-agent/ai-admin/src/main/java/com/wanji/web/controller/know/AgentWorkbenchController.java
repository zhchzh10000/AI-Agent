package com.wanji.web.controller.know;

import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.wanji.common.core.domain.AjaxResult;
import com.wanji.common.exception.ServiceException;
import com.wanji.common.utils.SecurityUtils;
import com.wanji.know.agent.workbench.GeneralWorkPrecheck;
import com.wanji.know.agent.workbench.WorkbenchProperties;
import com.wanji.know.agent.workbench.WorkbenchRunHandle;
import com.wanji.know.agent.workbench.WorkbenchRunRegistry;
import com.wanji.know.agent.workbench.WorkbenchSessionService;
import com.wanji.know.agent.workbench.WorkbenchStreamService;
import com.wanji.know.chat.SessionExecutionAdmissionGuard;
import com.wanji.know.constant.AgentType;
import com.wanji.know.domain.AiAgent;
import com.wanji.know.domain.AiChatMessage;
import com.wanji.know.domain.AiChatSession;
import com.wanji.know.dto.general.GeneralChatPrincipal;
import com.wanji.know.dto.workbench.GeneralWorkContext;
import com.wanji.know.dto.workbench.WorkbenchChatRequest;
import com.wanji.know.dto.workbench.WorkbenchSessionCreateRequest;
import com.wanji.know.dto.workbench.WorkbenchTitleRequest;
import com.wanji.know.exception.GeneralAgentException;
import com.wanji.know.schedule.ScheduleActor;
import com.wanji.know.service.support.GeneralAgentRequestGuard;
import com.wanji.know.mapper.AiAgentMapper;
import com.wanji.know.mapper.AiChatSessionMapper;
import com.wanji.know.service.IGeneralAgentConfigService;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import reactor.core.publisher.Flux;
import reactor.core.scheduler.Schedulers;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 工作台会话与流式接口。
 */
@RestController
@RequestMapping("/know/agent/workbench")
@RequiredArgsConstructor
@Slf4j
@PreAuthorize("@ss.hasAnyPermi('know:workbench:use,know:general:work')")
public class AgentWorkbenchController {

    /** SSE 心跳：定期写空事件，用于及时发现客户端断开并触发取消 */
    private static final ScheduledExecutorService SSE_HEARTBEAT = Executors.newScheduledThreadPool(1, runnable -> {
        Thread thread = new Thread(runnable, "workbench-sse-heartbeat");
        thread.setDaemon(true);
        return thread;
    });

    /** 客户端断开后的取消由运行租约巡检处理，不再由旧 SSE 请求一次性调度。 */

    private final WorkbenchSessionService sessionService;

    private final WorkbenchStreamService streamService;

    private final WorkbenchRunRegistry runRegistry;

    private final WorkbenchProperties properties;

    private final AiAgentMapper aiAgentMapper;

    private final AiChatSessionMapper aiChatSessionMapper;

    private final IGeneralAgentConfigService generalAgentConfigService;

    private final GeneralAgentRequestGuard generalAgentRequestGuard;

    private final GeneralWorkPrecheck generalWorkPrecheck;

    private final SessionExecutionAdmissionGuard admissionGuard;

    @GetMapping("/sessions")
    public AjaxResult listSessions(@RequestParam(value = "agentUniqueKey", required = false) String agentUniqueKey) {
        Long agentId = resolveAgentId(agentUniqueKey);
        List<AiChatSession> sessions = sessionService.list(SecurityUtils.getUsername(), agentId);
        return AjaxResult.success(sessions);
    }

    @PostMapping("/sessions")
    public AjaxResult createSession(@RequestBody(required = false) WorkbenchSessionCreateRequest body) {
        String title = body == null ? null : body.getTitle();
        Long agentId = resolveAgentId(body == null ? null : body.getAgentUniqueKey());
        return AjaxResult.success(sessionService.create(SecurityUtils.getUsername(), agentId, title));
    }

    @PutMapping("/sessions/{id}")
    public AjaxResult renameSession(@PathVariable Long id, @RequestBody WorkbenchTitleRequest body) {
        requireWorkAccessBySession(id);
        sessionService.rename(id, body == null ? null : body.getTitle(), SecurityUtils.getUsername());
        return AjaxResult.success();
    }

    @DeleteMapping("/sessions/{id}")
    public AjaxResult deleteSession(@PathVariable Long id) {
        requireWorkAccessBySession(id);
        sessionService.delete(id, SecurityUtils.getUsername());
        return AjaxResult.success();
    }

    @GetMapping("/sessions/{id}/messages")
    public AjaxResult messages(@PathVariable Long id) {
        requireWorkAccessBySession(id);
        List<AiChatMessage> messages = sessionService.messages(id, SecurityUtils.getUsername());
        return AjaxResult.success(messages);
    }

    @PostMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream(@RequestBody WorkbenchChatRequest request, HttpServletResponse response) {
        // 未通过功能权限校验时不创建 SseEmitter，直接返回真实 HTTP 状态
        Long streamSessionId = request == null ? null : request.getSessionId();
        AiAgent streamAgent = requireWorkAccessBySession(streamSessionId);
        // 定时任务固定会话：手动工作流与定时运行共用会话准入，冲突时在建立 SSE 前返回
        SessionExecutionAdmissionGuard.AdmissionResult admission =
                admissionGuard.admitManualWork(streamSessionId);
        if (!admission.admitted()) {
            throw new ServiceException(admission.reason());
        }
        String username = SecurityUtils.getUsername();
        Long webSearchUserId = null;
        Long webSearchDeptId = null;
        try {
            if (SecurityUtils.getLoginUser() != null) {
                webSearchUserId = SecurityUtils.getUserId();
                webSearchDeptId = SecurityUtils.getDeptId();
            }
        } catch (Exception ignore) {
            // 非登录态保持 null，由下游跳过额度校验
        }

        Flux<Map<String, String>> flux;
        if (AgentType.GENERAL.equals(streamAgent.getAgentType())) {
            GeneralChatPrincipal principal = generalAgentRequestGuard.requirePrincipal();
            GeneralWorkContext generalContext = generalWorkPrecheck.precheck(request, principal);
            if (!streamService.tryAcquireGeneral(principal.getUsername())) {
                throw new GeneralAgentException("当前任务较多，请稍后再试",
                        com.wanji.common.constant.HttpStatus.TOO_MANY_REQUESTS);
            }
            ScheduleActor scheduleActor = buildScheduleActor(principal);
            try {
                flux = streamService.streamGeneral(request, generalContext, webSearchUserId,
                        webSearchDeptId, scheduleActor, true);
            } catch (RuntimeException e) {
                streamService.releaseGeneral(principal.getUsername());
                throw e;
            }
        } else {
            ScheduleActor scheduleActor = buildScheduleActor(null);
            flux = streamService.stream(request, username, webSearchUserId, webSearchDeptId,
                    scheduleActor, true);
        }
        // 预校验与并发许可通过后再创建 SseEmitter，失败以真实 HTTP 状态返回
        disableSseResponseBuffering(response);
        long timeoutMs = Math.max(1, properties.getRunTimeoutMinutes()) * 60_000L + 30_000L;
        SseEmitter emitter = new SseEmitter(timeoutMs);
        Long sessionId = request == null ? null : request.getSessionId();
        AtomicBoolean clientGone = new AtomicBoolean(false);
        AtomicReference<String> runIdRef = new AtomicReference<>();
        AtomicReference<ScheduledFuture<?>> heartbeatRef = new AtomicReference<>();
        Runnable stopHeartbeat = () -> {
            ScheduledFuture<?> heartbeat = heartbeatRef.get();
            if (heartbeat != null) {
                heartbeat.cancel(false);
            }
        };
        long heartbeatSeconds = Math.max(5, properties.getSseHeartbeatSeconds());
        heartbeatRef.set(SSE_HEARTBEAT.scheduleAtFixedRate(() -> {
            if (clientGone.get()) {
                return;
            }
            try {
                emitter.send(SseEmitter.event().name("ping").data(""));
                String currentRunId = runIdRef.get();
                if (currentRunId != null) {
                    runRegistry.touchClient(currentRunId);
                }
            } catch (Exception e) {
                clientGone.set(true);
                stopHeartbeat.run();
            }
        }, heartbeatSeconds, heartbeatSeconds, TimeUnit.SECONDS));

        flux.subscribeOn(Schedulers.boundedElastic())
            .subscribe(
                event -> {
                    String eventType = event.get("eventType");
                    String data = event.get("data");
                    if ("start".equals(eventType)) {
                        runIdRef.set(runIdOf(data));
                    }
                    // 正文由 assistant 占位增量落库恢复；事件缓冲只保留结构性事件，避免 chunk 撑爆内存
                    String currentRunId = runIdRef.get();
                    if (currentRunId != null) {
                        runRegistry.touchClient(currentRunId);
                        if (!"chunk".equals(eventType) && !"think".equals(eventType)) {
                            runRegistry.recordEvent(currentRunId, eventType, data);
                        }
                    }
                    // 客户端已断开后继续消费剩余事件，让服务端完成取消收尾与落库
                    if (clientGone.get()) {
                        return;
                    }
                    try {
                        emitter.send(SseEmitter.event()
                            .name(eventType == null ? "message" : eventType)
                            .data(data == null ? "" : data));
                    } catch (IOException e) {
                        clientGone.set(true);
                        stopHeartbeat.run();
                    }
                },
                e -> {
                    // 流异常终止时由租约巡检兜底取消，避免旧请求直接误杀
                    stopHeartbeat.run();
                    try {
                        emitter.completeWithError(e);
                    } catch (Throwable t) {
                        log.warn("工作台 completeWithError 失败", t);
                    }
                },
                () -> {
                    stopHeartbeat.run();
                    try {
                        emitter.complete();
                    } catch (Throwable t) {
                        log.warn("工作台 emitter.complete 失败", t);
                    }
                });
        emitter.onTimeout(() -> {
            clientGone.set(true);
            stopHeartbeat.run();
        });
        emitter.onError(e -> {
            clientGone.set(true);
            stopHeartbeat.run();
        });
        return emitter;
    }

    @PostMapping("/runs/{runId}/cancel")
    public AjaxResult cancel(@PathVariable String runId) {
        WorkbenchRunHandle handle = runRegistry.get(runId);
        if (handle != null) {
            requireWorkAccessBySession(handle.sessionId());
        }
        boolean cancelled = runRegistry.cancel(runId, SecurityUtils.getUsername());
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("runId", runId);
        data.put("cancelled", cancelled);
        return AjaxResult.success(data);
    }

    @GetMapping("/sessions/{id}/active-run")
    public AjaxResult activeRun(@PathVariable Long id) {
        requireWorkAccessBySession(id);
        WorkbenchRunHandle handle = runRegistry.findActiveBySession(id, SecurityUtils.getUsername());
        if (handle == null) {
            return AjaxResult.success();
        }
        handle.touchClient();
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("runId", handle.runId());
        data.put("sessionId", handle.sessionId());
        data.put("status", handle.status());
        data.put("phase", handle.phase());
        data.put("assistantMessageId", handle.assistantMessageId());
        data.put("startedAt", handle.startedAt());
        long endAt = handle.finishedAt() == null ? System.currentTimeMillis() : handle.finishedAt();
        data.put("elapsedMs", endAt - handle.startedAt());
        return AjaxResult.success(data);
    }

    @GetMapping("/runs/{runId}/events")
    public AjaxResult runEvents(@PathVariable String runId,
            @RequestParam(value = "afterSeq", defaultValue = "0") long afterSeq) {
        WorkbenchRunHandle handle = runRegistry.get(runId);
        if (handle == null || !handle.userKey().equals(SecurityUtils.getUsername())) {
            return AjaxResult.error("运行不存在");
        }
        requireWorkAccessBySession(handle.sessionId());
        handle.touchClient();
        java.util.List<Map<String, Object>> events = new java.util.ArrayList<>();
        for (WorkbenchRunHandle.RunEvent event : handle.eventsAfter(afterSeq)) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("seq", event.seq());
            item.put("eventType", event.eventType());
            item.put("data", event.data());
            events.add(item);
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("runId", handle.runId());
        data.put("status", handle.status());
        data.put("firstSeq", handle.firstEventSeq());
        data.put("lastSeq", handle.lastEventSeq());
        data.put("nextSeq", handle.lastEventSeq() + 1);
        data.put("truncated", !events.isEmpty() && afterSeq < handle.firstEventSeq() - 1);
        data.put("events", events);
        return AjaxResult.success(data);
    }

    @GetMapping("/runs/{runId}")
    public AjaxResult run(@PathVariable String runId) {
        WorkbenchRunHandle handle = runRegistry.get(runId);
        if (handle == null || !handle.userKey().equals(SecurityUtils.getUsername())) {
            return AjaxResult.error("运行不存在");
        }
        requireWorkAccessBySession(handle.sessionId());
        handle.touchClient();
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("runId", handle.runId());
        data.put("sessionId", handle.sessionId());
        data.put("status", handle.status());
        data.put("phase", handle.phase());
        data.put("assistantMessageId", handle.assistantMessageId());
        long endAt = handle.finishedAt() == null ? System.currentTimeMillis() : handle.finishedAt();
        data.put("elapsedMs", endAt - handle.startedAt());
        return AjaxResult.success(data);
    }

    private Long resolveAgentId(String agentUniqueKey) {
        return resolveAgent(agentUniqueKey).getId();
    }

    private AiAgent resolveAgent(String agentUniqueKey) {
        if (StrUtil.isBlank(agentUniqueKey)) {
            throw new ServiceException("agentUniqueKey 不能为空");
        }
        AiAgent agent = aiAgentMapper.selectOne(new LambdaQueryWrapper<AiAgent>()
            .eq(AiAgent::getUniqueKey, agentUniqueKey.trim())
            .last("LIMIT 1"));
        if (agent == null) {
            throw new ServiceException("智能体不存在");
        }
        requireWorkAccess(agent);
        return agent;
    }

    /** 普通智能体要求 know:workbench:use；GENERAL 要求工作模式已开放且具备 know:general:work。 */
    private void requireWorkAccess(AiAgent agent) {
        if (agent == null) {
            throw new GeneralAgentException("智能体不存在", com.wanji.common.constant.HttpStatus.FORBIDDEN);
        }
        if (AgentType.GENERAL.equals(agent.getAgentType())) {
            if (!generalAgentConfigService.isEnabled() || !generalAgentConfigService.isWorkModeEnabled()) {
                throw new GeneralAgentException("通用智能体工作模式未开放",
                        com.wanji.common.constant.HttpStatus.FORBIDDEN);
            }
            if (!SecurityUtils.hasPermi("know:general:work")) {
                throw new GeneralAgentException("没有通用工作模式权限",
                        com.wanji.common.constant.HttpStatus.FORBIDDEN);
            }
            return;
        }
        if (!SecurityUtils.hasPermi("know:workbench:use")) {
            throw new GeneralAgentException("没有工作台权限",
                    com.wanji.common.constant.HttpStatus.FORBIDDEN);
        }
    }

    /**
     * 在当前控制器线程构造定时任务身份快照；失败返回 null，由下游判定不注入工具。
     * 通用智能体合并 Token 主体与当前权限集合，避免流线程再读 SecurityUtils。
     */
    private ScheduleActor buildScheduleActor(GeneralChatPrincipal principal) {
        try {
            com.wanji.common.core.domain.model.LoginUser loginUser = SecurityUtils.getLoginUser();
            if (loginUser == null) {
                return null;
            }
            if (principal != null) {
                return ScheduleActor.of(principal.getUserId(), principal.getUsername(),
                        principal.getDeptId(), principal.isAdmin(), loginUser.getPermissions());
            }
            return ScheduleActor.from(loginUser);
        } catch (Exception e) {
            log.debug("构造定时任务身份快照失败: {}", e.getMessage());
            return null;
        }
    }

    /** 以会话所属智能体做功能权限校验；会话归属仍由 WorkbenchSessionService.requireOwned 负责。 */
    private AiAgent requireWorkAccessBySession(Long sessionId) {
        AiChatSession session = sessionId == null ? null : aiChatSessionMapper.selectById(sessionId);
        if (session == null) {
            throw new GeneralAgentException("会话不存在或无权访问",
                    com.wanji.common.constant.HttpStatus.FORBIDDEN);
        }
        AiAgent agent = session.getAgentId() == null ? null : aiAgentMapper.selectById(session.getAgentId());
        requireWorkAccess(agent);
        return agent;
    }

    private static String runIdOf(String startEventData) {
        if (StrUtil.isBlank(startEventData)) {
            return null;
        }
        try {
            return JSONUtil.parseObj(startEventData).getStr("runId");
        } catch (Exception e) {
            log.warn("解析运行启动事件失败: {}", e.getMessage());
            return null;
        }
    }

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
}
