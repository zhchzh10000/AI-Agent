package com.wanji.know.schedule;

import com.wanji.common.exception.ServiceException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.concurrent.Semaphore;

/**
 * 定时任务执行调度：许可控制 + 领取 + 提交线程池。
 *
 * <p>许可数与线程数一致；提交成功后由本类的包装 Runnable 在 finally 释放许可，
 * 提交失败（校验失败/队列拒绝）由 execute 方法释放。这样 Runner 不需要反向依赖本类，避免循环依赖。</p>
 */
@Service
@Slf4j
public class ScheduleExecutionService {

    private final ScheduleStore store;
    private final ScheduleRunner runner;
    private final ScheduleProperties props;
    private final ThreadPoolTaskExecutor executor;
    private final Semaphore permits;

    public ScheduleExecutionService(ScheduleStore store,
                                    ScheduleRunner runner,
                                    ScheduleProperties props,
                                    @Qualifier("scheduleRunExecutor") ThreadPoolTaskExecutor executor) {
        this.store = store;
        this.runner = runner;
        this.props = props;
        this.executor = executor;
        this.permits = new Semaphore(props.getMaxConcurrentRuns());
    }

    /**
     * 手动执行：获取许可、领取、提交；返回运行 ID。
     */
    public Long executeManual(Long taskId, Long userId, LocalDateTime now) {
        if (!permits.tryAcquire()) {
            throw new ServiceException("当前执行繁忙，请稍后重试");
        }
        boolean submitted = false;
        try {
            ClaimResult claim = store.claim(taskId, userId, ScheduleTriggerKind.MANUAL, now);
            if (claim == null) {
                throw new ServiceException("任务当前不可执行");
            }
            submit(claim);
            submitted = true;
            return claim.runId();
        } finally {
            if (!submitted) {
                permits.release();
            }
        }
    }

    /**
     * 自动执行：无许可/不可领取时静默跳过。
     */
    public void executeAuto(Long taskId, LocalDateTime now) {
        if (!permits.tryAcquire()) {
            return;
        }
        boolean submitted = false;
        try {
            ClaimResult claim = store.claim(taskId, null, ScheduleTriggerKind.TIMER, now);
            if (claim == null) {
                return;
            }
            submit(claim);
            submitted = true;
        } finally {
            if (!submitted) {
                permits.release();
            }
        }
    }

    private void submit(ClaimResult claim) {
        try {
            executor.execute(() -> {
                try {
                    runner.run(claim);
                } finally {
                    permits.release();
                }
            });
        } catch (Exception e) {
            try {
                store.finish(claim.runId(), ScheduleRunState.FAILED, null,
                        "执行队列已满：" + e.getMessage(), LocalDateTime.now(props.zoneId()));
            } catch (Exception finishError) {
                log.error("[Schedule] 队列拒绝后收尾失败 runId={}", claim.runId(), finishError);
            }
            throw new ServiceException("当前执行繁忙，请稍后重试");
        }
    }
}
