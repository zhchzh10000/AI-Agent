package com.wanji.know.schedule;

import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.wanji.common.core.domain.model.LoginUser;
import com.wanji.common.exception.ServiceException;
import com.wanji.common.utils.SecurityUtils;
import com.wanji.know.chat.SessionExecutionAdmissionGuard;
import com.wanji.know.agent.workbench.WorkbenchProperties;
import com.wanji.know.agent.workbench.WorkbenchSessionService;
import com.wanji.know.constant.ChatSource;
import com.wanji.know.domain.AiAgent;
import com.wanji.know.domain.AiChatSession;
import com.wanji.know.domain.AiChatTask;
import com.wanji.know.domain.AiScheduledTask;
import com.wanji.know.domain.AiScheduledTaskRun;
import com.wanji.know.mapper.AiChatTaskMapper;
import com.wanji.know.mapper.AiScheduledTaskMapper;
import com.wanji.know.mapper.AiScheduledTaskRunMapper;
import com.wanji.know.service.IAiChatService;
import com.wanji.know.service.IGeneralAgentConfigService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Date;
import java.util.Set;

/**
 * 定时任务事务边界：创建、编辑、暂停、恢复、删除、领取、完成。
 *
 * <p>所有写操作先锁任务行；领取时再锁固定会话行，形成
 * 任务行 → 会话行的固定加锁顺序，避免与普通聊天准入互相死锁。</p>
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class ScheduleStore {

    private static final int SESSION_TITLE_MAX_LENGTH = 200;
    private static final int ERROR_TEXT_MAX_LENGTH = 300;

    private final AiScheduledTaskMapper taskMapper;
    private final AiScheduledTaskRunMapper runMapper;
    private final AiChatTaskMapper aiChatTaskMapper;
    private final ScheduleQuotaService quotaService;
    private final SessionExecutionAdmissionGuard admissionGuard;
    private final IAiChatService aiChatService;
    private final WorkbenchSessionService workbenchSessionService;
    private final WorkbenchProperties workbenchProperties;
    private final IGeneralAgentConfigService generalAgentConfigService;
    private final ScheduleProperties props;

    /**
     * 创建任务：校验规格、容量、创建固定会话、写入任务。
     *
     * @return 任务 ID
     */
    @Transactional
    public Long createTask(Long userId, String userKey, ScheduleSpec spec, LocalDateTime now) {
        normalizeAndValidate(spec, now);
        LocalDateTime next = spec.nextRunAfter(now, zone());
        if (next == null) {
            throw new ServiceException("单次执行时间必须晚于当前时间");
        }
        String mode = spec.getMode();
        requireWorkModeAvailable(mode, spec.getAgentId());

        quotaService.lockAndCheck(userId, true, true, ScheduleMode.WORK.equals(mode));

        String sessionTitle = buildSessionTitle(spec.getTitle());
        AiChatSession session = ScheduleMode.WORK.equals(mode)
                ? workbenchSessionService.create(userKey, spec.getAgentId(), sessionTitle)
                : aiChatService.createSession(spec.getAgentId(), sessionTitle, userKey,
                        ChatSource.SCHEDULE.getCode());

        Date nowDate = toDate(now);
        AiScheduledTask task = new AiScheduledTask();
        task.setUserId(userId);
        task.setUserKey(userKey);
        task.setAgentId(spec.getAgentId());
        task.setSessionId(session.getId());
        task.setSpecJson(spec.toJson());
        task.setState(ScheduleTaskState.ENABLED);
        task.setMode(mode);
        task.setNextRun(toDate(next));
        task.setCreateTime(nowDate);
        task.setUpdateTime(nowDate);
        taskMapper.insert(task);
        return task.getId();
    }

    /**
     * 编辑任务：智能体不可变；已结束任务编辑后恢复启用（需校验启用配额）。
     */
    @Transactional
    public void updateTask(Long taskId, Long userId, ScheduleSpec spec, LocalDateTime now) {
        AiScheduledTask task = requireOwnedTaskForUpdate(taskId, userId);
        if (runMapper.countRunning(taskId) > 0) {
            throw new ServiceException("任务正在执行中，不能编辑");
        }

        normalizeAndValidate(spec, now);
        if (!task.getAgentId().equals(spec.getAgentId())) {
            throw new ServiceException("编辑时不允许更换智能体，请复制任务后重新创建");
        }
        String taskMode = StrUtil.blankToDefault(task.getMode(), ScheduleMode.CHAT);
        if (!taskMode.equals(spec.getMode())) {
            throw new ServiceException("编辑时不允许切换执行模式，请复制任务后重新创建");
        }
        requireWorkModeAvailable(taskMode, task.getAgentId());

        String oldState = task.getState();
        String newState = oldState;
        if (ScheduleTaskState.COMPLETED.equals(oldState)) {
            // 已结束任务编辑后恢复启用，需要占用启用配额
            quotaService.lockAndCheck(userId, false, true, ScheduleMode.WORK.equals(taskMode));
            newState = ScheduleTaskState.ENABLED;
        }

        LocalDateTime next = spec.nextRunAfter(now, zone());
        if (ScheduleTaskState.ENABLED.equals(newState) && next == null) {
            throw new ServiceException("单次执行时间必须晚于当前时间");
        }

        aiChatService.updateSession(task.getSessionId(), buildSessionTitle(spec.getTitle()));

        Date nowDate = toDate(now);
        LambdaUpdateWrapper<AiScheduledTask> update = Wrappers.<AiScheduledTask>lambdaUpdate()
                .eq(AiScheduledTask::getId, taskId)
                .set(AiScheduledTask::getSpecJson, spec.toJson())
                .set(AiScheduledTask::getState, newState)
                .set(AiScheduledTask::getNextRun, next == null ? null : toDate(next))
                .set(AiScheduledTask::getUpdateTime, nowDate);
        taskMapper.update(null, update);
    }

    /**
     * 暂停：仅 enabled 可暂停；保留 next_run，不终止正在运行的执行。
     */
    @Transactional
    public void pause(Long taskId, Long userId) {
        AiScheduledTask task = requireOwnedTaskForUpdate(taskId, userId);
        if (!ScheduleTaskState.ENABLED.equals(task.getState())) {
            throw new ServiceException("只有已启用的任务可以暂停");
        }
        LambdaUpdateWrapper<AiScheduledTask> update = Wrappers.<AiScheduledTask>lambdaUpdate()
                .eq(AiScheduledTask::getId, taskId)
                .set(AiScheduledTask::getState, ScheduleTaskState.PAUSED)
                .set(AiScheduledTask::getUpdateTime, toDate(LocalDateTime.now(zone())));
        taskMapper.update(null, update);
    }

    /**
     * 恢复：仅 paused 可恢复；重新校验配置与启用配额，从现在重算 next_run。
     */
    @Transactional
    public void resume(Long taskId, Long userId, LocalDateTime now) {
        AiScheduledTask task = requireOwnedTaskForUpdate(taskId, userId);
        if (!ScheduleTaskState.PAUSED.equals(task.getState())) {
            throw new ServiceException("只有已暂停的任务可以恢复");
        }
        if (runMapper.countRunning(taskId) > 0) {
            throw new ServiceException("任务正在执行中，请稍后再恢复");
        }

        ScheduleSpec spec = parseSpec(task.getSpecJson());
        normalizeAndValidate(spec, now);
        String taskMode = StrUtil.blankToDefault(task.getMode(), ScheduleMode.CHAT);
        if (!taskMode.equals(spec.getMode())) {
            throw new ServiceException("任务配置损坏，请重新创建");
        }
        requireWorkModeAvailable(taskMode, task.getAgentId());
        LocalDateTime next = spec.nextRunAfter(now, zone());
        if (next == null) {
            throw new ServiceException("单次执行时间已过，请编辑任务重新选择时间");
        }

        quotaService.lockAndCheck(userId, false, true, ScheduleMode.WORK.equals(taskMode));

        LambdaUpdateWrapper<AiScheduledTask> update = Wrappers.<AiScheduledTask>lambdaUpdate()
                .eq(AiScheduledTask::getId, taskId)
                .set(AiScheduledTask::getState, ScheduleTaskState.ENABLED)
                .set(AiScheduledTask::getNextRun, toDate(next))
                .set(AiScheduledTask::getUpdateTime, toDate(now));
        taskMapper.update(null, update);
    }

    /**
     * 删除：软删除，释放 50/3 配额；运行中禁止删除。
     */
    @Transactional
    public void delete(Long taskId, Long userId) {
        AiScheduledTask task = requireOwnedTaskForUpdate(taskId, userId);
        if (runMapper.countRunning(taskId) > 0) {
            throw new ServiceException("任务正在执行中，不能删除");
        }
        LambdaUpdateWrapper<AiScheduledTask> update = Wrappers.<AiScheduledTask>lambdaUpdate()
                .eq(AiScheduledTask::getId, taskId)
                .set(AiScheduledTask::getState, ScheduleTaskState.DELETED)
                .set(AiScheduledTask::getNextRun, null)
                .set(AiScheduledTask::getUpdateTime, toDate(LocalDateTime.now(zone())));
        taskMapper.update(null, update);
    }

    /**
     * 领取任务。
     *
     * <p>自动触发：校验到期/启用/无运行/会话空闲，插入运行后推进 next_run；
     * 手动触发：校验归属/无运行/会话空闲，不推进 next_run。</p>
     *
     * @return 领取结果；不可领取返回 null
     */
    @Transactional
    public ClaimResult claim(Long taskId, Long manualUserId, String triggerKind, LocalDateTime now) {
        AiScheduledTask task = taskMapper.selectByIdForUpdate(taskId);
        if (task == null || ScheduleTaskState.DELETED.equals(task.getState())) {
            return null;
        }

        boolean manual = ScheduleTriggerKind.MANUAL.equals(triggerKind);
        String taskMode = StrUtil.blankToDefault(task.getMode(), ScheduleMode.CHAT);
        if (ScheduleMode.WORK.equals(taskMode) && !props.isWorkEnabled()) {
            if (manual) {
                throw new ServiceException("工作模式定时任务未开放");
            }
            pauseInvalidTask(taskId, now, new ServiceException("工作模式定时任务未开放"));
            return null;
        }
        if (manual) {
            if (!task.getUserId().equals(manualUserId)) {
                throw new ServiceException("任务不存在或无权限");
            }
        } else {
            if (!ScheduleTaskState.ENABLED.equals(task.getState())
                    || task.getNextRun() == null
                    || task.getNextRun().after(toDate(now))) {
                return null;
            }
        }

        if (runMapper.countRunning(taskId) > 0) {
            if (manual) {
                throw new ServiceException("任务正在执行中");
            }
            return null;
        }

        // 与任务会话内的其他执行共用会话行锁；自动冲突不推进 next_run、不记失败
        boolean executionRunning;
        try {
            executionRunning = admissionGuard.lockAndHasRunningExecution(task.getSessionId(), taskMode);
        } catch (ServiceException e) {
            if (manual) {
                throw e;
            }
            // 会话不存在等配置类问题：自动暂停，避免每 15 秒重复失败
            pauseInvalidTask(taskId, now, e);
            return null;
        }
        if (executionRunning) {
            if (manual) {
                throw new ServiceException("会话正在执行中，请稍后重试");
            }
            return null;
        }

        ScheduleSpec spec;
        LocalDateTime next = null;
        try {
            spec = ScheduleSpec.fromJson(task.getSpecJson());
            spec.normalize();
            if (!manual) {
                next = spec.nextRunAfter(now, zone());
            }
        } catch (Exception e) {
            if (manual) {
                throw new ServiceException("任务配置损坏，请重新创建");
            }
            pauseInvalidTask(taskId, now, e);
            return null;
        }

        Date scheduledAt = manual ? null : task.getNextRun();
        AiScheduledTaskRun run = new AiScheduledTaskRun();
        run.setTaskId(taskId);
        run.setTriggerKind(triggerKind);
        run.setScheduledAt(scheduledAt);
        run.setStartedAt(toDate(now));
        run.setState(ScheduleRunState.RUNNING);
        run.setMode(taskMode);
        run.setSpecJson(task.getSpecJson());
        run.setProgress("");
        run.setUnread(0);

        try {
            runMapper.insert(run);
        } catch (DuplicateKeyException e) {
            // active_task 唯一索引兜底：已有运行中记录
            if (manual) {
                throw new ServiceException("任务正在执行中");
            }
            return null;
        }

        if (!manual) {
            String nextState = next == null ? ScheduleTaskState.COMPLETED : ScheduleTaskState.ENABLED;
            LambdaUpdateWrapper<AiScheduledTask> update = Wrappers.<AiScheduledTask>lambdaUpdate()
                    .eq(AiScheduledTask::getId, taskId)
                    .set(AiScheduledTask::getState, nextState)
                    .set(AiScheduledTask::getNextRun, next == null ? null : toDate(next))
                    .set(AiScheduledTask::getUpdateTime, toDate(now));
            taskMapper.update(null, update);
        }

        return new ClaimResult(run.getId(), task.getId(), task.getUserId(), task.getUserKey(),
                task.getAgentId(), task.getSessionId(), taskMode, task.getSpecJson(), scheduledAt);
    }

    /**
     * 结算超时运行：按模式使用不同阈值（对话 22 分钟 / 工作 37 分钟），
     * run 置 failed，并按 chat_task_id 把仍 running 的任务模式置 aborted。
     *
     * @return 本次结算的运行数（多表更新的受影响行数不能直接使用）
     */
    @Transactional
    public int recoverStale(LocalDateTime now) {
        int chatRows = recoverStaleByMode(now, ScheduleMode.CHAT, props.getStaleRunMinutes());
        int workRows = recoverStaleByMode(now, ScheduleMode.WORK, props.getWorkStaleRunMinutes());
        int rows = chatRows + workRows;
        if (rows > 0) {
            log.warn("[Schedule] 超时运行已结算 chat={} work={}", chatRows, workRows);
        }
        return rows;
    }

    private int recoverStaleByMode(LocalDateTime now, String mode, int staleMinutes) {
        Date threshold = toDate(now.minusMinutes(staleMinutes));
        String timeoutText = "执行超时（超过" + staleMinutes + "分钟未完成）";
        return runMapper.recoverStale(toDate(now), threshold, timeoutText, mode);
    }

    /**
     * 完成运行：仅更新仍为 running 的行。
     */
    @Transactional
    public void finish(Long runId, String state, Long messageId, String errorText, LocalDateTime now) {
        int rows = runMapper.finish(runId, state, toDate(now), messageId, truncateError(errorText));
        if (rows == 0) {
            log.warn("[Schedule] 运行已被其他流程结算，跳过完成写库 runId={} state={}", runId, state);
        }
    }

    /**
     * 配置类失败：同一事务中把运行置 failed，并把仍 enabled 的任务置 paused。
     */
    @Transactional
    public void finishFailedAndPauseIfEnabled(Long runId, Long taskId, String errorText, LocalDateTime now) {
        Date nowDate = toDate(now);
        int rows = runMapper.finish(runId, ScheduleRunState.FAILED, nowDate, null, truncateError(errorText));
        if (rows == 0) {
            log.warn("[Schedule] 运行已被其他流程结算，仍尝试暂停任务 runId={} taskId={}", runId, taskId);
        }
        LambdaUpdateWrapper<AiScheduledTask> update = Wrappers.<AiScheduledTask>lambdaUpdate()
                .eq(AiScheduledTask::getId, taskId)
                .eq(AiScheduledTask::getState, ScheduleTaskState.ENABLED)
                .set(AiScheduledTask::getState, ScheduleTaskState.PAUSED)
                .set(AiScheduledTask::getUpdateTime, nowDate);
        taskMapper.update(null, update);
    }

    /** 更新运行进度；仅运行中有效。 */
    public void updateProgress(Long runId, String progress) {
        runMapper.updateProgress(runId, progress == null ? "" : progress);
    }

    /** 绑定任务模式执行记录；仅首次绑定。 */
    public void bindChatTask(Long runId, Long chatTaskId) {
        if (chatTaskId == null) {
            return;
        }
        int rows = runMapper.bindChatTaskId(runId, chatTaskId);
        if (rows == 0) {
            log.info("[Schedule] chat_task_id 未绑定（可能已绑定或运行已结束） runId={} chatTaskId={}",
                    runId, chatTaskId);
        }
    }

    /** 绑定工作台运行 ID；仅首次绑定，便于超时/失败时取消。 */
    public void bindWorkbenchRun(Long runId, String workbenchRunId) {
        if (StrUtil.isBlank(workbenchRunId)) {
            return;
        }
        int rows = runMapper.bindWorkbenchRunId(runId, workbenchRunId);
        if (rows == 0) {
            log.info("[Schedule] workbench_run_id 未绑定（可能已绑定或运行已结束） runId={} workbenchRunId={}",
                    runId, workbenchRunId);
        }
    }

    /**
     * 超时/失败时尽力中止仍 running 的任务模式。
     *
     * <p>与终态闸门配合：中止后 {@code ChatTaskTerminalService.finishIfRunning} 将拒绝晚写回答。</p>
     */
    @Transactional
    public void abortChatTask(Long chatTaskId) {
        if (chatTaskId == null) {
            return;
        }
        int rows = aiChatTaskMapper.update(null, Wrappers.<AiChatTask>lambdaUpdate()
                .eq(AiChatTask::getId, chatTaskId)
                .eq(AiChatTask::getStatus, "running")
                .set(AiChatTask::getStatus, "aborted")
                .set(AiChatTask::getUpdateTime, toDate(LocalDateTime.now(zone()))));
        if (rows > 0) {
            log.warn("[Schedule] 已中止任务模式 chatTaskId={}", chatTaskId);
        }
    }

    /** 标记已读；先校验任务归属。 */
    @Transactional
    public void markRead(Long taskId, Long userId, Long through) {
        AiScheduledTask task = taskMapper.selectById(taskId);
        requireOwned(task, userId);
        if (through != null) {
            runMapper.markRead(taskId, through);
        }
    }

    private AiScheduledTask requireOwnedTaskForUpdate(Long taskId, Long userId) {
        AiScheduledTask task = taskMapper.selectByIdForUpdate(taskId);
        requireOwned(task, userId);
        return task;
    }

    private void requireOwned(AiScheduledTask task, Long userId) {
        if (task == null
                || ScheduleTaskState.DELETED.equals(task.getState())
                || !task.getUserId().equals(userId)) {
            throw new ServiceException("任务不存在或无权限");
        }
    }

    private void normalizeAndValidate(ScheduleSpec spec, LocalDateTime now) {
        try {
            spec.normalize();
            spec.validate(now, zone());
        } catch (IllegalArgumentException e) {
            throw new ServiceException(e.getMessage());
        }
    }

    private void requireWorkModeAvailable(String mode, Long agentId) {
        if (!ScheduleMode.WORK.equals(mode)) {
            return;
        }
        if (!props.isWorkEnabled()) {
            throw new ServiceException("工作模式定时任务未开放");
        }
        if (!workbenchProperties.isEnabled()) {
            throw new ServiceException("工作台未启用");
        }
        LoginUser loginUser;
        try {
            loginUser = SecurityUtils.getLoginUser();
        } catch (ServiceException e) {
            // 无登录态按无权限处理
            loginUser = null;
        }
        Set<String> permissions = loginUser == null || loginUser.getPermissions() == null
                ? Set.of() : loginUser.getPermissions();
        boolean admin = permissions.contains("*:*:*");

        if (isGeneralAgent(agentId)) {
            if (!generalAgentConfigService.isScheduleEnabled()) {
                throw new ServiceException("通用智能体定时任务未开放");
            }
            if (!generalAgentConfigService.isEnabled()) {
                throw new ServiceException("通用智能体已停用");
            }
            if (!generalAgentConfigService.isWorkModeEnabled()) {
                throw new ServiceException("通用智能体工作模式未开放");
            }
            if (!admin && !permissions.contains("know:general:work")) {
                throw new ServiceException("没有通用工作模式权限");
            }
            return;
        }

        if (!admin && !permissions.contains("know:workbench:use")) {
            throw new ServiceException("没有工作模式权限");
        }
    }

    private boolean isGeneralAgent(Long agentId) {
        if (agentId == null) {
            return false;
        }
        try {
            AiAgent generalAgent = generalAgentConfigService.getGeneralAgent();
            return generalAgent != null && agentId.equals(generalAgent.getId());
        } catch (Exception e) {
            return false;
        }
    }

    private ScheduleSpec parseSpec(String specJson) {
        try {
            ScheduleSpec spec = ScheduleSpec.fromJson(specJson);
            spec.normalize();
            return spec;
        } catch (Exception e) {
            throw new ServiceException("任务配置损坏，请重新创建");
        }
    }

    private void pauseInvalidTask(Long taskId, LocalDateTime now, Exception cause) {
        log.error("[Schedule] 任务配置损坏，自动暂停 taskId={}", taskId, cause);
        LambdaUpdateWrapper<AiScheduledTask> update = Wrappers.<AiScheduledTask>lambdaUpdate()
                .eq(AiScheduledTask::getId, taskId)
                .eq(AiScheduledTask::getState, ScheduleTaskState.ENABLED)
                .set(AiScheduledTask::getState, ScheduleTaskState.PAUSED)
                .set(AiScheduledTask::getUpdateTime, toDate(now));
        taskMapper.update(null, update);
    }

    private String buildSessionTitle(String title) {
        String raw = "定时任务：" + StrUtil.blankToDefault(title, "未命名");
        return raw.length() > SESSION_TITLE_MAX_LENGTH
                ? raw.substring(0, SESSION_TITLE_MAX_LENGTH)
                : raw;
    }

    private String truncateError(String errorText) {
        String text = StrUtil.nullToEmpty(errorText).replaceAll("\\s+", " ").trim();
        if (text.isEmpty()) {
            return null;
        }
        return text.length() > ERROR_TEXT_MAX_LENGTH
                ? text.substring(0, ERROR_TEXT_MAX_LENGTH)
                : text;
    }

    private ZoneId zone() {
        return props.zoneId();
    }

    private Date toDate(LocalDateTime time) {
        return ScheduleTimeUtils.toDate(time, zone());
    }
}
