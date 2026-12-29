package com.wanji.know.schedule;

import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.wanji.common.core.domain.entity.SysUser;
import com.wanji.common.core.domain.model.LoginUser;
import com.wanji.common.enums.UserStatus;
import com.wanji.common.exception.ServiceException;
import com.wanji.common.utils.SecurityUtils;
import com.wanji.framework.web.service.UserDetailsServiceImpl;
import com.wanji.know.agent.workbench.GeneralWorkPrecheck;
import com.wanji.know.agent.workbench.WorkbenchProperties;
import com.wanji.know.agent.workbench.WorkbenchRunRegistry;
import com.wanji.know.agent.workbench.WorkbenchSkillService;
import com.wanji.know.agent.workbench.WorkbenchStreamService;
import com.wanji.know.chat.SessionExecutionAdmissionGuard;
import com.wanji.know.constant.AgentType;
import com.wanji.know.constant.ChatSource;
import com.wanji.know.domain.AiAgent;
import com.wanji.know.domain.AiChatMessage;
import com.wanji.know.domain.AiChatSession;
import com.wanji.know.domain.AiChatTask;
import com.wanji.know.dto.general.GeneralChatPrincipal;
import com.wanji.know.dto.request.TaskChatRequest;
import com.wanji.know.dto.workbench.GeneralWorkContext;
import com.wanji.know.dto.workbench.WorkbenchChatRequest;
import com.wanji.know.dto.workbench.WorkbenchSkillView;
import com.wanji.know.mapper.AiChatMessageMapper;
import com.wanji.know.mapper.AiChatTaskMapper;
import com.wanji.know.mapper.AiKnowledgeMapper;
import com.wanji.know.service.IGeneralAgentConfigService;
import com.wanji.know.service.ITaskChatService;
import com.wanji.know.util.AgentKnowledgeIdResolver;
import com.wanji.system.service.ISysUserService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 定时任务执行器：复用任务模式 {@link ITaskChatService#streamTaskChat}。
 *
 * <p>负责服务端身份恢复、配置校验、知识库解析、事件消费、进度、结果关联与失败收尾。
 * 任务模式的 {@code complete.messageId} 是用户消息 ID，回答消息 ID 必须从
 * {@code start.taskId} 回查 {@code ai_chat_task.message_id}。</p>
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class ScheduleRunnerImpl implements ScheduleRunner {

    private final ScheduleStore store;
    private final ScheduleAccess access;
    private final ScheduleProperties props;
    private final ITaskChatService chatService;
    private final AiKnowledgeMapper aiKnowledgeMapper;
    private final AiChatTaskMapper aiChatTaskMapper;
    private final AiChatMessageMapper aiChatMessageMapper;
    private final ISysUserService sysUserService;
    private final UserDetailsServiceImpl userDetailsService;
    private final WorkbenchStreamService workbenchStreamService;
    private final WorkbenchSkillService workbenchSkillService;
    private final WorkbenchRunRegistry workbenchRunRegistry;
    private final WorkbenchProperties workbenchProperties;
    private final SessionExecutionAdmissionGuard admissionGuard;
    private final IGeneralAgentConfigService generalAgentConfigService;
    private final GeneralWorkPrecheck generalWorkPrecheck;

    @Override
    public void run(ClaimResult claim) {
        SecurityContext previous = SecurityContextHolder.getContext();
        SecurityContext current = SecurityContextHolder.createEmptyContext();
        try {
            SysUser user = requireActiveUser(claim);
            LoginUser loginUser = (LoginUser) userDetailsService.createLoginUser(user);
            current.setAuthentication(new UsernamePasswordAuthenticationToken(
                    loginUser, null, loginUser.getAuthorities()));
            SecurityContextHolder.setContext(current);
            runInternal(claim);
        } catch (ScheduleConfigException e) {
            log.warn("[Schedule] 配置失效，运行失败并暂停任务 runId={} taskId={} err={}",
                    claim.runId(), claim.taskId(), e.getMessage());
            safeFinish(claim, "配置失效：" + e.getMessage(), true);
        } catch (Exception e) {
            log.error("[Schedule] 执行异常 runId={} taskId={}", claim.runId(), claim.taskId(), e);
            safeFinish(claim, StrUtil.blankToDefault(e.getMessage(), "执行异常"), false);
        } finally {
            SecurityContextHolder.setContext(previous);
        }
    }

    private void runInternal(ClaimResult claim) {
        ScheduleSpec spec;
        try {
            spec = ScheduleSpec.fromJson(claim.specJson());
            spec.normalize();
        } catch (Exception e) {
            throw new ScheduleConfigException("任务配置损坏", e);
        }

        AiAgent agent;
        AiChatSession session;
        try {
            agent = access.requireUsableAgent(spec.getAgentId());
            access.requireEnabledModelForAgent(spec.getModelId(), agent);
            session = access.requireOwnedSession(claim.sessionId(), claim.agentId(), claim.userKey());
        } catch (ServiceException e) {
            throw new ScheduleConfigException(e.getMessage(), e);
        }

        if (AgentType.GENERAL.equals(agent.getAgentType())) {
            if (!ScheduleMode.WORK.equals(claim.mode())) {
                throw new ScheduleConfigException("通用智能体仅支持工作模式定时任务");
            }
            try {
                access.requireModeAvailable(claim.mode(), agent);
            } catch (ServiceException e) {
                throw new ScheduleConfigException(e.getMessage(), e);
            }
            runGeneralWork(claim, spec, agent, session);
            return;
        }

        List<Long> kbIds;
        try {
            kbIds = AgentKnowledgeIdResolver.resolveRetrievalLeafIds(aiKnowledgeMapper, agent);
        } catch (Exception e) {
            throw new ScheduleConfigException("知识库解析失败：" + e.getMessage(), e);
        }

        if (ScheduleMode.WORK.equals(claim.mode())) {
            runWork(claim, spec, agent, session, kbIds);
            return;
        }

        TaskChatRequest req = new TaskChatRequest();
        req.setUniqueKey(agent.getUniqueKey());
        req.setSessionId(claim.sessionId());
        req.setMessage(buildMessage(claim, spec));
        req.setAiModelId(spec.getModelId());
        req.setSelectedKnowledgeIds(kbIds);
        req.setEnableKnowledge(!kbIds.isEmpty());
        req.setEnableWebSearch(false);
        req.setExternalUserKey(claim.userKey());
        req.setChatSource(ChatSource.SCHEDULE.getCode());
        req.setScheduledRound(true);
        req.setScheduleRunId(claim.runId());
        req.setPlannerTimeoutSeconds(props.getPlannerTimeoutSeconds());
        req.setStepTimeoutSeconds(props.getStepTimeoutSeconds());
        req.setAggregationTimeoutSeconds(props.getAggregationTimeoutSeconds());
        req.setStepMax(props.getStepMax());

        store.updateProgress(claim.runId(), "任务规划中…");

        AtomicReference<Long> aiChatTaskId = new AtomicReference<>();
        AtomicReference<Long> userMessageId = new AtomicReference<>();
        AtomicReference<String> stage = new AtomicReference<>("任务规划中");
        StringBuilder answer = new StringBuilder();
        AtomicBoolean error = new AtomicBoolean(false);
        AtomicReference<String> errorMsg = new AtomicReference<>();
        AtomicBoolean completeReceived = new AtomicBoolean(false);
        AtomicReference<String> completeStatus = new AtomicReference<>();
        AtomicLong lastSave = new AtomicLong(0);

        try {
            chatService.streamTaskChat(req, claim.userKey())
                    .takeUntil(event -> "complete".equals(event.get("eventType")))
                    .doOnNext(event -> handleEvent(event, claim, aiChatTaskId, userMessageId, stage,
                            answer, error, errorMsg, completeReceived, completeStatus, lastSave))
                    .blockLast(Duration.ofMinutes(props.getRunTimeoutMinutes()));
        } catch (Exception e) {
            String message = StrUtil.blankToDefault(e.getMessage(), "未知错误");
            if (message.contains("Timeout")) {
                message = "执行超时（超过" + props.getRunTimeoutMinutes() + "分钟）";
            }
            fail(claim, aiChatTaskId.get(), "执行中断：" + message);
            return;
        }

        if (error.get()) {
            fail(claim, aiChatTaskId.get(), StrUtil.blankToDefault(errorMsg.get(), "任务执行失败"));
            return;
        }
        if (!completeReceived.get()) {
            fail(claim, aiChatTaskId.get(), "任务模式未正常结束");
            return;
        }
        if (!"completed".equals(completeStatus.get())) {
            fail(claim, aiChatTaskId.get(), "任务执行未完成：" + StrUtil.blankToDefault(completeStatus.get(), "unknown"));
            return;
        }
        finishSuccess(claim, aiChatTaskId.get(), userMessageId.get());
    }

    /**
     * 工作模式执行：工作台技能/工具/产物链路。
     *
     * <p>技能按方案 A：每次执行读取用户当前启用的技能实例；工作台 complete.messageId 直接作为回答消息 ID。</p>
     */
    private void runWork(ClaimResult claim, ScheduleSpec spec, AiAgent agent,
                         AiChatSession session, List<Long> kbIds) {
        requireWorkbenchAccess(session);

        SessionExecutionAdmissionGuard.AdmissionResult admission =
                admissionGuard.admitScheduledWork(claim.sessionId(), claim.runId());
        if (!admission.admitted()) {
            throw new ServiceException(admission.reason());
        }

        List<Long> skillIds;
        try {
            skillIds = workbenchSkillService.listSkills(claim.userKey()).stream()
                    .filter(WorkbenchSkillView::isEnabled)
                    .map(WorkbenchSkillView::getInstanceId)
                    .distinct()
                    .toList();
        } catch (Exception e) {
            throw new ScheduleConfigException("工作技能解析失败：" + e.getMessage(), e);
        }

        WorkbenchChatRequest req = new WorkbenchChatRequest();
        req.setSessionId(claim.sessionId());
        req.setUniqueKey(agent.getUniqueKey());
        req.setMessage(buildMessage(claim, spec));
        req.setModelId(spec.getModelId());
        req.setSelectedKnowledgeIds(kbIds);
        req.setEnableKnowledge(!kbIds.isEmpty());
        req.setEnableWebSearch(false);
        req.setSkillIds(skillIds);

        log.info("[Schedule] 工作模式开始 runId={} taskId={} skillCount={}",
                claim.runId(), claim.taskId(), skillIds.size());
        store.updateProgress(claim.runId(), "工作模式准备中…");
        // 定时执行固定走 4 参旧入口（allowScheduleCreation=false），禁止注入自然语言创建工具
        consumeWorkStream(claim, workbenchStreamService.stream(req, claim.userKey(), null, null));
    }

    /**
     * 通用智能体工作模式：固定工作模式、全部当前可访问知识库、会话快照模型。
     */
    private void runGeneralWork(ClaimResult claim, ScheduleSpec spec, AiAgent agent,
                                AiChatSession session) {
        requireGeneralWorkAccess(session);

        SessionExecutionAdmissionGuard.AdmissionResult admission =
                admissionGuard.admitScheduledWork(claim.sessionId(), claim.runId());
        if (!admission.admitted()) {
            throw new ServiceException(admission.reason());
        }

        WorkbenchChatRequest req = new WorkbenchChatRequest();
        req.setSessionId(claim.sessionId());
        req.setUniqueKey(agent.getUniqueKey());
        req.setMessage(buildMessage(claim, spec));
        // 通用会话使用快照模型；不传任务级 modelId
        req.setModelId(null);
        // 统一使用全部当前可访问知识库，由 GeneralWorkPrecheck 展开
        req.setEnableKnowledge(true);
        req.setSelectedKnowledgeIds(null);
        req.setEnableWebSearch(false);
        req.setSkillIds(null);

        GeneralChatPrincipal principal = generalPrincipal();
        GeneralWorkContext context = generalWorkPrecheck.precheck(req, principal);

        if (!workbenchStreamService.tryAcquireGeneral(claim.userKey())) {
            throw new ServiceException("通用工作模式繁忙，请稍后重试");
        }
        Flux<Map<String, String>> flux;
        try {
            // 定时执行固定走 4 参旧入口（allowScheduleCreation=false），禁止注入自然语言创建工具
            flux = workbenchStreamService.streamGeneral(req, context, null, null);
        } catch (RuntimeException e) {
            workbenchStreamService.releaseGeneral(claim.userKey());
            throw e;
        }

        log.info("[Schedule] 通用工作模式开始 runId={} taskId={} sessionId={}",
                claim.runId(), claim.taskId(), claim.sessionId());
        store.updateProgress(claim.runId(), "通用工作模式准备中…");
        consumeWorkStream(claim, flux);
    }

    private void consumeWorkStream(ClaimResult claim, Flux<Map<String, String>> flux) {
        AtomicReference<String> workbenchRunId = new AtomicReference<>();
        AtomicReference<Long> answerMessageId = new AtomicReference<>();
        AtomicReference<Long> userMessageId = new AtomicReference<>();
        AtomicReference<String> stage = new AtomicReference<>("工作模式准备中");
        StringBuilder answer = new StringBuilder();
        AtomicBoolean error = new AtomicBoolean(false);
        AtomicReference<String> errorMsg = new AtomicReference<>();
        AtomicBoolean completeReceived = new AtomicBoolean(false);
        AtomicBoolean cancelled = new AtomicBoolean(false);
        AtomicLong lastSave = new AtomicLong(0);

        try {
            flux.takeUntil(event -> {
                        String type = event == null ? null : event.get("eventType");
                        return "complete".equals(type) || "cancelled".equals(type);
                    })
                    .doOnNext(event -> handleWorkEvent(event, claim, workbenchRunId, answerMessageId,
                            userMessageId, stage, answer, error, errorMsg, completeReceived,
                            cancelled, lastSave))
                    .blockLast(Duration.ofMinutes(props.getWorkRunTimeoutMinutes()));
        } catch (Exception e) {
            String message = StrUtil.blankToDefault(e.getMessage(), "未知错误");
            if (message.contains("Timeout")) {
                message = "执行超时（超过" + props.getWorkRunTimeoutMinutes() + "分钟）";
            }
            failWork(claim, workbenchRunId.get(), "工作模式执行中断：" + message);
            return;
        }

        if (cancelled.get()) {
            failWork(claim, workbenchRunId.get(),
                    StrUtil.blankToDefault(errorMsg.get(), "工作台运行已取消"));
            return;
        }
        if (error.get()) {
            failWork(claim, workbenchRunId.get(),
                    StrUtil.blankToDefault(errorMsg.get(), "工作台执行失败"));
            return;
        }
        if (!completeReceived.get() || answerMessageId.get() == null) {
            failWork(claim, workbenchRunId.get(), "工作台未正常结束");
            return;
        }
        finishWorkSuccess(claim, answerMessageId.get(), workbenchRunId.get());
    }

    private void requireGeneralWorkAccess(AiChatSession session) {
        if (!props.isWorkEnabled()) {
            throw new ScheduleConfigException("工作模式定时任务未开放");
        }
        if (!workbenchProperties.isEnabled()) {
            throw new ScheduleConfigException("工作台未启用");
        }
        if (!ChatSource.WORKBENCH.getCode().equals(session.getSource())) {
            throw new ScheduleConfigException("会话不是工作模式会话");
        }
        if (!generalAgentConfigService.isEnabled()) {
            throw new ScheduleConfigException("通用智能体已停用");
        }
        if (!generalAgentConfigService.isWorkModeEnabled()) {
            throw new ScheduleConfigException("通用智能体工作模式未开放");
        }
        if (!hasPermission("know:general:work")) {
            throw new ScheduleConfigException("没有通用工作模式权限");
        }
    }

    private GeneralChatPrincipal generalPrincipal() {
        LoginUser loginUser = SecurityUtils.getLoginUser();
        SysUser user = loginUser == null ? null : loginUser.getUser();
        if (user == null || user.getUserId() == null || user.getUserName() == null) {
            throw new ScheduleConfigException("通用智能体执行缺少登录身份");
        }
        return new GeneralChatPrincipal(user.getUserId(), user.getUserName(),
                user.getDeptId(), user.isAdmin());
    }

    private boolean hasPermission(String permission) {
        LoginUser loginUser;
        try {
            loginUser = SecurityUtils.getLoginUser();
        } catch (ServiceException e) {
            return false;
        }
        if (loginUser == null || loginUser.getPermissions() == null) {
            return false;
        }
        return loginUser.getPermissions().contains("*:*:*")
                || loginUser.getPermissions().contains(permission);
    }

    private void requireWorkbenchAccess(AiChatSession session) {
        if (!props.isWorkEnabled()) {
            throw new ScheduleConfigException("工作模式定时任务未开放");
        }
        if (!workbenchProperties.isEnabled()) {
            throw new ScheduleConfigException("工作台未启用");
        }
        if (!ChatSource.WORKBENCH.getCode().equals(session.getSource())) {
            throw new ScheduleConfigException("会话不是工作模式会话");
        }
        LoginUser loginUser;
        try {
            loginUser = SecurityUtils.getLoginUser();
        } catch (ServiceException e) {
            loginUser = null;
        }
        Set<String> permissions = loginUser == null ? Set.of() : loginUser.getPermissions();
        if (!permissions.contains("*:*:*") && !permissions.contains("know:workbench:use")) {
            throw new ScheduleConfigException("没有工作模式权限");
        }
    }

    private void handleWorkEvent(Map<String, String> event, ClaimResult claim,
                                 AtomicReference<String> workbenchRunId,
                                 AtomicReference<Long> answerMessageId,
                                 AtomicReference<Long> userMessageId,
                                 AtomicReference<String> stage,
                                 StringBuilder answer,
                                 AtomicBoolean error,
                                 AtomicReference<String> errorMsg,
                                 AtomicBoolean completeReceived,
                                 AtomicBoolean cancelled,
                                 AtomicLong lastSave) {
        try {
            String type = event == null ? null : event.get("eventType");
            String data = event == null ? null : event.get("data");
            if (StrUtil.isBlank(type)) {
                return;
            }
            switch (type) {
                case "start": {
                    JSONObject obj = JSONUtil.parseObj(data);
                    String runId = obj.getStr("runId");
                    Long assistantId = obj.getLong("assistantMessageId");
                    Long userMsgId = obj.getLong("userMessageId");
                    if (StrUtil.isNotBlank(runId)) {
                        workbenchRunId.set(runId);
                        store.bindWorkbenchRun(claim.runId(), runId);
                    }
                    if (assistantId != null) {
                        // 草稿 assistant id；complete 会用最终回答 id 覆盖
                        answerMessageId.set(assistantId);
                    }
                    if (userMsgId != null) {
                        userMessageId.set(userMsgId);
                    }
                    stage.set("工作模式执行中");
                    saveProgress(claim.runId(), stage, answer, lastSave);
                    break;
                }
                case "stage": {
                    JSONObject obj = JSONUtil.parseObj(data);
                    String label = obj.getStr("label");
                    if (StrUtil.isNotBlank(label)) {
                        stage.set(label);
                    }
                    saveProgress(claim.runId(), stage, answer, lastSave);
                    break;
                }
                case "chunk": {
                    JSONObject obj = JSONUtil.parseObj(data);
                    String content = obj.getStr("content");
                    if (StrUtil.isBlank(content)) {
                        return;
                    }
                    String trimmed = content.trim();
                    if ("</think>".equals(trimmed) || "<thinking>".equals(trimmed)
                            || "</thinking>".equals(trimmed)) {
                        return;
                    }
                    synchronized (answer) {
                        answer.append(content);
                    }
                    saveProgress(claim.runId(), stage, answer, lastSave);
                    break;
                }
                case "complete": {
                    JSONObject obj = JSONUtil.parseObj(data);
                    Long messageId = obj.getLong("messageId");
                    if (messageId != null) {
                        answerMessageId.set(messageId);
                    }
                    completeReceived.set(true);
                    break;
                }
                case "cancelled": {
                    cancelled.set(true);
                    errorMsg.set("工作台运行已取消");
                    break;
                }
                case "error": {
                    JSONObject obj = JSONUtil.parseObj(data);
                    error.set(true);
                    errorMsg.set(StrUtil.blankToDefault(obj.getStr("message"), "工作台执行失败"));
                    break;
                }
                case "artifact": {
                    log.info("[Schedule] 工作模式收到产物 runId={}", claim.runId());
                    break;
                }
                default:
                    // references / context_usage / think 等不影响结果
                    break;
            }
        } catch (Exception e) {
            log.warn("[Schedule] 工作模式事件解析失败 runId={} event={}", claim.runId(), event, e);
        }
    }

    private void finishWorkSuccess(ClaimResult claim, Long answerMessageId, String workbenchRunId) {
        AiChatMessage msg = aiChatMessageMapper.selectById(answerMessageId);
        if (msg == null
                || !claim.sessionId().equals(msg.getSessionId())
                || !"assistant".equals(msg.getRole())
                || StrUtil.isBlank(msg.getContent())) {
            failWork(claim, workbenchRunId, "工作模式回答消息校验失败");
            return;
        }
        store.finish(claim.runId(), ScheduleRunState.SUCCESS, answerMessageId, null, now());
        log.info("[Schedule] 工作模式成功 runId={} taskId={} workbenchRunId={} messageId={}",
                claim.runId(), claim.taskId(), workbenchRunId, answerMessageId);
    }

    private void failWork(ClaimResult claim, String workbenchRunId, String errorText) {
        cancelWorkbench(claim, workbenchRunId);
        String text = StrUtil.blankToDefault(errorText, "工作模式执行失败");
        log.warn("[Schedule] 工作模式失败 runId={} taskId={} workbenchRunId={} error={}",
                claim.runId(), claim.taskId(), workbenchRunId, text);
        store.finish(claim.runId(), ScheduleRunState.FAILED, null, text, now());
    }

    private void cancelWorkbench(ClaimResult claim, String workbenchRunId) {
        if (StrUtil.isBlank(workbenchRunId)) {
            return;
        }
        try {
            workbenchRunRegistry.cancel(workbenchRunId, claim.userKey());
        } catch (Exception e) {
            log.warn("[Schedule] 取消工作台运行失败 runId={} workbenchRunId={}",
                    claim.runId(), workbenchRunId, e);
        }
    }

    private void handleEvent(Map<String, String> event,
                             ClaimResult claim,
                             AtomicReference<Long> aiChatTaskId,
                             AtomicReference<Long> userMessageId,
                             AtomicReference<String> stage,
                             StringBuilder answer,
                             AtomicBoolean error,
                             AtomicReference<String> errorMsg,
                             AtomicBoolean completeReceived,
                             AtomicReference<String> completeStatus,
                             AtomicLong lastSave) {
        try {
            String type = event == null ? null : event.get("eventType");
            String data = event == null ? null : event.get("data");
            if (StrUtil.isBlank(type)) {
                return;
            }
            switch (type) {
                case "start": {
                    JSONObject obj = JSONUtil.parseObj(data);
                    Long taskId = obj.getLong("taskId");
                    Long messageId = obj.getLong("messageId");
                    if (taskId != null) {
                        aiChatTaskId.set(taskId);
                        store.bindChatTask(claim.runId(), taskId);
                    }
                    if (messageId != null) {
                        userMessageId.set(messageId);
                    }
                    stage.set("已开始执行");
                    saveProgress(claim.runId(), stage, answer, lastSave);
                    break;
                }
                case "stage": {
                    JSONObject obj = JSONUtil.parseObj(data);
                    String step = obj.getStr("step");
                    String label = obj.getStr("label");
                    if (("task_plan".equals(step) || "task_step".equals(step))
                            && StrUtil.isNotBlank(label)) {
                        stage.set(label);
                    }
                    saveProgress(claim.runId(), stage, answer, lastSave);
                    break;
                }
                case "think":
                    // 思考链不进入进度正文
                    break;
                case "chunk": {
                    JSONObject obj = JSONUtil.parseObj(data);
                    String content = obj.getStr("content");
                    if (StrUtil.isBlank(content)) {
                        return;
                    }
                    String trimmed = content.trim();
                    if ("</think>".equals(trimmed) || "<thinking>".equals(trimmed)
                            || "</thinking>".equals(trimmed)) {
                        return;
                    }
                    synchronized (answer) {
                        answer.append(content);
                    }
                    saveProgress(claim.runId(), stage, answer, lastSave);
                    break;
                }
                case "error": {
                    JSONObject obj = JSONUtil.parseObj(data);
                    error.set(true);
                    String message = obj.getStr("message");
                    errorMsg.set(StrUtil.blankToDefault(message, "任务执行失败"));
                    break;
                }
                case "complete": {
                    completeReceived.set(true);
                    JSONObject obj = JSONUtil.parseObj(data);
                    completeStatus.set(obj.getStr("status"));
                    String message = obj.getStr("errorMessage");
                    if (StrUtil.isNotBlank(message)) {
                        errorMsg.set(message);
                    }
                    break;
                }
                default:
                    // references / context_usage / attachment_summary 等不影响执行结果
                    break;
            }
        } catch (Exception e) {
            // 单个事件解析失败不能中断整轮；结果仍以 complete/error 为准
            log.warn("[Schedule] 事件解析失败 runId={} event={}", claim.runId(), event, e);
        }
    }

    private void saveProgress(Long runId, AtomicReference<String> stage,
                              StringBuilder answer, AtomicLong lastSave) {
        long now = System.currentTimeMillis();
        long last = lastSave.get();
        if (now - last < props.getProgressSaveIntervalMs()) {
            return;
        }
        if (!lastSave.compareAndSet(last, now)) {
            return;
        }
        try {
            String text;
            synchronized (answer) {
                text = answer.toString().trim();
            }
            String label = StrUtil.blankToDefault(stage.get(), "任务执行中");
            store.updateProgress(runId, text.isEmpty() ? label : label + "\n" + text);
        } catch (Exception e) {
            log.warn("[Schedule] 进度写库失败 runId={}", runId, e);
        }
    }

    private void finishSuccess(ClaimResult claim, Long aiChatTaskId, Long userMessageId) {
        if (aiChatTaskId == null) {
            fail(claim, "未收到任务开始事件，无法关联回答");
            return;
        }
        AiChatTask chatTask = aiChatTaskMapper.selectAiChatTaskById(aiChatTaskId);
        if (chatTask == null || !"done".equals(chatTask.getStatus())) {
            fail(claim, aiChatTaskId, "任务模式未正常完成（status="
                    + (chatTask == null ? "null" : chatTask.getStatus()) + "）");
            return;
        }
        Long answerMessageId = chatTask.getMessageId();
        if (answerMessageId == null || answerMessageId.equals(userMessageId)) {
            // ai_chat_task.message_id 初始写用户消息 ID；仍是它说明 assistant 消息未落库
            fail(claim, aiChatTaskId, "回答消息未落库");
            return;
        }
        AiChatMessage answerMsg = aiChatMessageMapper.selectById(answerMessageId);
        if (answerMsg == null
                || !claim.sessionId().equals(answerMsg.getSessionId())
                || !"assistant".equals(answerMsg.getRole())
                || StrUtil.isBlank(answerMsg.getContent())) {
            fail(claim, aiChatTaskId, "回答消息校验失败");
            return;
        }
        store.finish(claim.runId(), ScheduleRunState.SUCCESS, answerMessageId, null, now());
        log.info("[Schedule] 运行成功 runId={} taskId={} aiChatTaskId={} messageId={}",
                claim.runId(), claim.taskId(), aiChatTaskId, answerMessageId);
    }

    private void fail(ClaimResult claim, Long chatTaskId, String errorText) {
        abortChatTaskQuietly(chatTaskId);
        fail(claim, errorText);
    }

    private void fail(ClaimResult claim, String errorText) {
        String text = StrUtil.blankToDefault(errorText, "任务执行失败");
        log.warn("[Schedule] 运行失败 runId={} taskId={} error={}", claim.runId(), claim.taskId(), text);
        store.finish(claim.runId(), ScheduleRunState.FAILED, null, text, now());
    }

    private void abortChatTaskQuietly(Long chatTaskId) {
        if (chatTaskId == null) {
            return;
        }
        try {
            store.abortChatTask(chatTaskId);
        } catch (Exception e) {
            log.warn("[Schedule] 中止任务模式失败 chatTaskId={}", chatTaskId, e);
        }
    }

    private void safeFinish(ClaimResult claim, String errorText, boolean pauseIfEnabled) {
        try {
            if (pauseIfEnabled) {
                store.finishFailedAndPauseIfEnabled(claim.runId(), claim.taskId(), errorText, now());
            } else {
                store.finish(claim.runId(), ScheduleRunState.FAILED, null, errorText, now());
            }
        } catch (Exception e) {
            log.error("[Schedule] 运行收尾失败 runId={} taskId={}", claim.runId(), claim.taskId(), e);
        }
    }

    private SysUser requireActiveUser(ClaimResult claim) {
        SysUser user = sysUserService.selectUserById(claim.userId());
        if (user == null) {
            throw new ScheduleConfigException("任务创建人不存在");
        }
        if (!UserStatus.OK.getCode().equals(user.getStatus())) {
            throw new ScheduleConfigException("任务创建人已被停用");
        }
        if (UserStatus.DELETED.getCode().equals(user.getDelFlag())) {
            throw new ScheduleConfigException("任务创建人已被删除");
        }
        if (!StrUtil.nullToEmpty(claim.userKey()).equals(StrUtil.nullToEmpty(user.getUserName()))) {
            throw new ScheduleConfigException("任务创建人用户名已变化");
        }
        return user;
    }

    private String buildMessage(ClaimResult claim, ScheduleSpec spec) {
        String time = ScheduleTimeUtils.formatSecond(LocalDateTime.now(props.zoneId()));
        return "【定时任务 #" + claim.runId() + " · " + time + " 北京时间】\n" + spec.getPrompt();
    }

    private LocalDateTime now() {
        return LocalDateTime.now(props.zoneId());
    }
}
