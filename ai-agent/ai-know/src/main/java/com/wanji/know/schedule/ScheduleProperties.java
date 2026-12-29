package com.wanji.know.schedule;

import jakarta.annotation.PostConstruct;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.time.ZoneId;
import java.time.DateTimeException;

/**
 * 聊天定时任务配置。
 *
 * <p>所有超时、容量、并发参数集中在此；启动时校验，配置错误直接拒绝启动。</p>
 */
@Data
@Component
@ConfigurationProperties(prefix = "wanji.schedule")
public class ScheduleProperties {

    /** 自动扫描开关；关闭后手动执行仍可用 */
    private boolean enabled = true;

    /** 扫描间隔（毫秒） */
    private long scanIntervalMs = 15000L;

    /** 首次扫描延迟（毫秒） */
    private long scanInitialDelayMs = 15000L;

    /** 单次扫描最多领取任务数 */
    private int maxDuePerScan = 12;

    /** 每实例执行线程/许可数 */
    private int maxConcurrentRuns = 4;

    /** 单轮执行总超时（分钟） */
    private int runTimeoutMinutes = 20;

    /** running 超时结算阈值（分钟），必须大于总超时 */
    private int staleRunMinutes = 22;

    /** 是否允许工作模式定时任务；默认关闭，评审/CSO 后开启 */
    private boolean workEnabled = false;

    /** 工作模式单轮总超时（分钟） */
    private int workRunTimeoutMinutes = 35;

    /** 工作模式 running 超时结算阈值（分钟），必须大于工作总超时，且大于工作台 30 分钟 */
    private int workStaleRunMinutes = 37;

    /** 规划模型单次调用超时（秒） */
    private int plannerTimeoutSeconds = 90;

    /** 单个检索/执行步骤外层超时（秒） */
    private int stepTimeoutSeconds = 30;

    /** 汇总流式调用超时（秒） */
    private int aggregationTimeoutSeconds = 300;

    /** 任务模式步数上限 */
    private int stepMax = 4;

    /** 进度写库节流（毫秒） */
    private long progressSaveIntervalMs = 900L;

    /** 单用户未删除任务上限 */
    private int maxTasksPerUser = 50;

    /** 单用户启用任务上限 */
    private int maxEnabledPerUser = 3;

    /** 单用户工作模式启用任务上限（与工作台单用户并发 2 对齐） */
    private int maxWorkEnabledPerUser = 2;

    /** 是否允许工作模式自然语言创建定时任务；依赖 work-enabled，默认关闭 */
    private boolean nlCreateEnabled = false;

    /** 定时任务草案有效期（分钟） */
    private int proposalTtlMinutes = 1440;

    /** 单用户待确认草案硬上限 */
    private int maxPendingProposalsPerUser = 10;

    /** 草案列表每页条数 */
    private int proposalPageSize = 30;

    /** 清理每批处理条数 */
    private int proposalCleanupBatchSize = 500;

    /** 单次清理最大批次数 */
    private int proposalCleanupMaxBatches = 20;

    /** cancelled/expired 草案在原到期时间后保留天数 */
    private int proposalTerminalRetentionDays = 7;

    /** 调度时区 */
    private String zone = ScheduleTimeUtils.DEFAULT_ZONE.getId();

    /** 解析后的时区。 */
    public ZoneId zoneId() {
        return ZoneId.of(zone);
    }

    /**
     * 启动校验：参数为正、时区可解析、stale 必须大于总超时。
     */
    @PostConstruct
    public void validate() {
        requirePositive(scanIntervalMs, "scan-interval-ms");
        requirePositive(scanInitialDelayMs, "scan-initial-delay-ms");
        requirePositive(maxDuePerScan, "max-due-per-scan");
        requirePositive(maxConcurrentRuns, "max-concurrent-runs");
        requirePositive(runTimeoutMinutes, "run-timeout-minutes");
        requirePositive(staleRunMinutes, "stale-run-minutes");
        requirePositive(workRunTimeoutMinutes, "work-run-timeout-minutes");
        requirePositive(workStaleRunMinutes, "work-stale-run-minutes");
        requirePositive(plannerTimeoutSeconds, "planner-timeout-seconds");
        requirePositive(stepTimeoutSeconds, "step-timeout-seconds");
        requirePositive(aggregationTimeoutSeconds, "aggregation-timeout-seconds");
        requirePositive(stepMax, "step-max");
        requirePositive(progressSaveIntervalMs, "progress-save-interval-ms");
        requirePositive(maxTasksPerUser, "max-tasks-per-user");
        requirePositive(maxEnabledPerUser, "max-enabled-per-user");
        requirePositive(maxWorkEnabledPerUser, "max-work-enabled-per-user");
        requirePositive(proposalTtlMinutes, "proposal-ttl-minutes");
        requirePositive(maxPendingProposalsPerUser, "max-pending-proposals-per-user");
        requirePositive(proposalPageSize, "proposal-page-size");
        requirePositive(proposalCleanupBatchSize, "proposal-cleanup-batch-size");
        requirePositive(proposalCleanupMaxBatches, "proposal-cleanup-max-batches");
        requirePositive(proposalTerminalRetentionDays, "proposal-terminal-retention-days");

        if (proposalTtlMinutes < 5) {
            throw new IllegalStateException(
                    "wanji.schedule.proposal-ttl-minutes 不能小于 5（当前 " + proposalTtlMinutes + "）");
        }
        if (nlCreateEnabled && !workEnabled) {
            throw new IllegalStateException(
                    "wanji.schedule.nl-create-enabled=true 时必须同时开启 wanji.schedule.work-enabled");
        }

        if (staleRunMinutes <= runTimeoutMinutes) {
            throw new IllegalStateException(
                    "wanji.schedule.stale-run-minutes 必须大于 run-timeout-minutes（当前 "
                            + staleRunMinutes + " <= " + runTimeoutMinutes + "）");
        }
        if (workStaleRunMinutes <= workRunTimeoutMinutes) {
            throw new IllegalStateException(
                    "wanji.schedule.work-stale-run-minutes 必须大于 work-run-timeout-minutes（当前 "
                            + workStaleRunMinutes + " <= " + workRunTimeoutMinutes + "）");
        }
        try {
            ZoneId.of(zone);
        } catch (DateTimeException e) {
            throw new IllegalStateException("wanji.schedule.zone 不是合法时区：" + zone, e);
        }
    }

    private void requirePositive(long value, String name) {
        if (value <= 0) {
            throw new IllegalStateException("wanji.schedule." + name + " 必须大于 0");
        }
    }
}
