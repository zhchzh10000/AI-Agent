package com.wanji.know.chat;

import com.wanji.common.exception.ServiceException;
import com.wanji.know.agent.workbench.WorkbenchProperties;
import com.wanji.know.mapper.SessionExecutionAdmissionMapper;
import com.wanji.know.schedule.ScheduleMode;
import com.wanji.know.schedule.ScheduleProperties;
import com.wanji.know.schedule.ScheduleTimeUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Date;

/**
 * 会话执行准入：定时任务会话内的普通聊天、定时对话、定时工作与手动工作共用一把会话行锁。
 *
 * <p>锁内检查 {@code ai_agent_run}、{@code ai_chat_task}、{@code ai_scheduled_task_run}
 * 三类执行记录，并先结算僵尸记录；事务只包住准入判断，不覆盖模型调用。</p>
 *
 * <p>普通会话不写定时任务，手动工作入口对非 {@code source=schedule} 会话直接放行。</p>
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class SessionExecutionAdmissionGuard {

    private final SessionExecutionAdmissionMapper admissionMapper;
    private final ScheduleProperties props;
    private final WorkbenchProperties workbenchProperties;

    /**
     * 定时任务领取时使用：锁会话行，按模式判断是否有执行在跑。
     *
     * <p>领取发生在插入运行记录之前，因此不需要排除自身。</p>
     *
     * @return true 表示会话忙，本次领取应跳过或拒绝
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean lockAndHasRunningExecution(Long sessionId, String mode) {
        lockSessionOrThrow(sessionId);
        abortStaleExecutions(sessionId);

        if (admissionMapper.countRunningChatTasks(sessionId) > 0) {
            return true;
        }
        if (admissionMapper.countRunningScheduledRuns(sessionId, null) > 0) {
            return true;
        }
        // 对话模式不写 ai_agent_run；工作模式需要额外检查工作台运行
        return ScheduleMode.WORK.equals(mode)
                && admissionMapper.countRunningAgentRuns(sessionId, workStaleThreshold()) > 0;
    }

    /**
     * 定时运行进入任务模式前使用：排除自身运行，检查同会话是否有其他执行。
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public AdmissionResult admitScheduledRun(Long sessionId, Long scheduleRunId) {
        lockSessionOrThrow(sessionId);
        abortStaleExecutions(sessionId);

        if (admissionMapper.countRunningChatTasks(sessionId) > 0) {
            return AdmissionResult.busy("会话正在执行中");
        }
        if (admissionMapper.countRunningScheduledRuns(sessionId, scheduleRunId) > 0) {
            return AdmissionResult.busy("会话正在执行定时任务");
        }
        if (admissionMapper.countRunningAgentRuns(sessionId, workStaleThreshold()) > 0) {
            return AdmissionResult.busy("会话正在执行工作台任务");
        }
        return AdmissionResult.ok();
    }

    /**
     * 任务会话内普通聊天进入任务模式前使用。
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public AdmissionResult admitManualChat(Long sessionId) {
        lockSessionOrThrow(sessionId);
        abortStaleExecutions(sessionId);

        if (admissionMapper.countRunningChatTasks(sessionId) > 0) {
            return AdmissionResult.busy("会话正在执行中，请稍后重试");
        }
        if (admissionMapper.countRunningScheduledRuns(sessionId, null) > 0) {
            return AdmissionResult.busy("定时任务正在执行中，请稍后重试");
        }
        if (admissionMapper.countRunningAgentRuns(sessionId, workStaleThreshold()) > 0) {
            return AdmissionResult.busy("会话正在执行工作台任务，请稍后重试");
        }
        return AdmissionResult.ok();
    }

    /**
     * 工作台手动流入口使用：仅对定时任务固定会话做准入，普通工作会话直接放行。
     *
     * <p>由工作台流在写用户消息、创建运行前调用，因此使用 REQUIRED 事务独立包住行锁。</p>
     */
    @Transactional
    public AdmissionResult admitManualWork(Long sessionId) {
        if (sessionId == null) {
            return AdmissionResult.ok();
        }
        // 工作模式任务会话来源是 workbench，不能按 source 判断；以是否存在未删除定时任务为准
        if (admissionMapper.countScheduledTasksBySession(sessionId) == 0) {
            return AdmissionResult.ok();
        }

        lockSessionOrThrow(sessionId);
        abortStaleExecutions(sessionId);

        if (admissionMapper.countRunningChatTasks(sessionId) > 0) {
            return AdmissionResult.busy("会话正在执行中，请稍后重试");
        }
        if (admissionMapper.countRunningScheduledRuns(sessionId, null) > 0) {
            return AdmissionResult.busy("定时任务正在执行中，请稍后重试");
        }
        if (admissionMapper.countRunningAgentRuns(sessionId, workStaleThreshold()) > 0) {
            return AdmissionResult.busy("会话正在执行工作台任务，请稍后重试");
        }
        return AdmissionResult.ok();
    }

    /**
     * 定时工作运行前使用：排除自身调度运行，检查工作台与任务模式是否有并发执行。
     */
    @Transactional
    public AdmissionResult admitScheduledWork(Long sessionId, Long scheduleRunId) {
        lockSessionOrThrow(sessionId);
        abortStaleExecutions(sessionId);

        if (admissionMapper.countRunningChatTasks(sessionId) > 0) {
            return AdmissionResult.busy("会话正在执行中");
        }
        if (admissionMapper.countRunningScheduledRuns(sessionId, scheduleRunId) > 0) {
            return AdmissionResult.busy("会话正在执行定时任务");
        }
        if (admissionMapper.countRunningAgentRuns(sessionId, workStaleThreshold()) > 0) {
            return AdmissionResult.busy("会话正在执行工作台任务");
        }
        return AdmissionResult.ok();
    }

    private void lockSessionOrThrow(Long sessionId) {
        if (sessionId == null) {
            throw new ServiceException("会话不能为空");
        }
        Long locked = admissionMapper.lockSession(sessionId);
        if (locked == null) {
            throw new ServiceException("会话不存在");
        }
    }

    /**
     * 结算僵尸记录：任务模式按对话 stale 阈值，工作台运行按工作台超时 + 宽限 + 5 分钟。
     */
    private void abortStaleExecutions(Long sessionId) {
        ZoneId zone = props.zoneId();
        LocalDateTime now = LocalDateTime.now(zone);
        Date nowDate = ScheduleTimeUtils.toDate(now, zone);

        Date chatThreshold = ScheduleTimeUtils.toDate(
                now.minusMinutes(props.getStaleRunMinutes()), zone);
        int aborted = admissionMapper.abortStaleChatTasks(sessionId, chatThreshold, nowDate);
        if (aborted > 0) {
            log.warn("[Admission] 结算僵尸任务模式记录 sessionId={} count={}", sessionId, aborted);
        }

        int agentAborted = admissionMapper.abortStaleAgentRuns(
                sessionId, workStaleThreshold(), nowDate);
        if (agentAborted > 0) {
            log.warn("[Admission] 结算僵尸工作台运行 sessionId={} count={}", sessionId, agentAborted);
        }
    }

    private Date workStaleThreshold() {
        ZoneId zone = props.zoneId();
        int minutes = Math.max(1, workbenchProperties.getRunTimeoutMinutes())
                + Math.max(0, workbenchProperties.getStaleRunGraceMinutes())
                + 5;
        return ScheduleTimeUtils.toDate(LocalDateTime.now(zone).minusMinutes(minutes), zone);
    }

    /**
     * 准入结果。
     */
    public record AdmissionResult(boolean admitted, String reason) {

        public static AdmissionResult ok() {
            return new AdmissionResult(true, null);
        }

        public static AdmissionResult busy(String reason) {
            return new AdmissionResult(false, reason);
        }
    }
}
