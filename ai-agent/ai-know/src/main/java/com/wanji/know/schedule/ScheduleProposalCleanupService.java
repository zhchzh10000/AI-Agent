package com.wanji.know.schedule;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 草案定时清理：到期 pending 置 expired；cancelled/expired 超过保留期后分批删除。
 *
 * <p>多实例重复执行由状态条件与按 ID 删除保证幂等；每批事务有界。</p>
 */
@Component
@Slf4j
@RequiredArgsConstructor
public class ScheduleProposalCleanupService {

    private final ScheduleProposalService proposalService;

    @Scheduled(initialDelay = 60_000L, fixedDelay = 3_600_000L)
    public void cleanup() {
        try {
            proposalService.cleanupOnce();
        } catch (Exception e) {
            log.warn("[ScheduleProposal] 定时清理失败: {}", e.getMessage());
        }
    }
}
