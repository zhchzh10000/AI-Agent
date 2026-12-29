package com.wanji.know.schedule;

import com.wanji.know.mapper.AiScheduledTaskMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 定时任务扫描器：结算超时运行、查询到期任务、提交执行。
 *
 * <p>扫描线程只做查询/领取/提交，不执行模型；单次领取失败不影响其他任务。</p>
 */
@Component
@Slf4j
@RequiredArgsConstructor
public class ScheduleDispatcher {

    private final ScheduleProperties props;
    private final ScheduleStore store;
    private final ScheduleExecutionService executionService;
    private final AiScheduledTaskMapper taskMapper;

    @Scheduled(initialDelayString = "${wanji.schedule.scan-initial-delay-ms:15000}",
               fixedDelayString = "${wanji.schedule.scan-interval-ms:15000}")
    public void scan() {
        if (!props.isEnabled()) {
            return;
        }

        LocalDateTime now = LocalDateTime.now(props.zoneId());
        try {
            int recovered = store.recoverStale(now);
            if (recovered > 0) {
                log.warn("[Schedule] 超时运行已结算 count={}", recovered);
            }
        } catch (Exception e) {
            log.error("[Schedule] 超时运行结算失败", e);
        }

        List<Long> dueTaskIds;
        try {
            dueTaskIds = taskMapper.selectDueTaskIds(
                    ScheduleTimeUtils.toDate(now, props.zoneId()), props.getMaxDuePerScan());
        } catch (Exception e) {
            log.error("[Schedule] 查询到期任务失败", e);
            return;
        }
        if (dueTaskIds == null || dueTaskIds.isEmpty()) {
            return;
        }

        for (Long taskId : dueTaskIds) {
            try {
                executionService.executeAuto(taskId, now);
            } catch (Exception e) {
                // 单个任务失败不影响本轮其他任务
                log.error("[Schedule] 自动领取失败 taskId={}", taskId, e);
            }
        }
    }
}
