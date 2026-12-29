package com.wanji.know.agent.workbench;

import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.Date;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 工作台运行注册表（MVP 单实例内存版；多副本时改为 Redis）。
 * <p>已结束的运行会在内存中保留一段时间供状态查询，超过保留期后自动回收，避免句柄和正文长期占用内存。</p>
 */
@Component
@Slf4j
public class WorkbenchRunRegistry {

    private final Map<String, WorkbenchRunHandle> runs = new ConcurrentHashMap<>();

    private final WorkbenchAdminGuard adminGuard;

    private final WorkbenchRunAuditService auditService;

    private final WorkbenchProperties properties;

    public WorkbenchRunRegistry(WorkbenchAdminGuard adminGuard, WorkbenchRunAuditService auditService,
            WorkbenchProperties properties) {
        this.adminGuard = adminGuard;
        this.auditService = auditService;
        this.properties = properties;
    }

    public WorkbenchRunHandle create(Long sessionId, String userKey) {
        return create(sessionId, userKey, true);
    }

    /**
     * 创建运行句柄。
     *
     * @param clientBound 是否参与客户端断开租约巡检；定时任务等无交互客户端的运行为 false
     */
    public WorkbenchRunHandle create(Long sessionId, String userKey, boolean clientBound) {
        purgeExpired(System.currentTimeMillis());
        String runId = UUID.randomUUID().toString();
        WorkbenchRunHandle handle = new WorkbenchRunHandle(runId, sessionId, userKey, clientBound);
        runs.put(runId, handle);
        return handle;
    }

    public WorkbenchRunHandle get(String runId) {
        return runId == null ? null : runs.get(runId);
    }

    /** 记录运行事件，供刷新后按 afterSeq 续传。 */
    public void recordEvent(String runId, String eventType, String data) {
        WorkbenchRunHandle handle = get(runId);
        if (handle != null) {
            handle.appendEvent(eventType, data);
        }
    }

    /** SSE 心跳、active-run、事件续传、状态查询都会调用，延长客户端租约。 */
    public void touchClient(String runId) {
        WorkbenchRunHandle handle = get(runId);
        if (handle != null) {
            handle.touchClient();
        }
    }

    /**
     * 客户端租约巡检：超过 disconnect-grace-seconds 没有任何客户端访问才取消。
     * 刷新页面后 active-run / events 轮询会自动续租，旧页面关闭不会再误杀任务。
     * 定时任务等服务端驱动的运行没有客户端，不参与本巡检（由运行自身超时与僵尸巡检兜底）。
     */
    @Scheduled(fixedDelayString = "${wanji.agent.workbench.disconnect-check-interval-ms:15000}")
    public void cleanupExpiredClientLeases() {
        cleanupExpiredClientLeases(System.currentTimeMillis());
    }

    int cleanupExpiredClientLeases(long now) {
        long graceMs = Math.max(0, properties.getDisconnectGraceSeconds()) * 1000L;
        int cancelled = 0;
        for (WorkbenchRunHandle handle : runs.values()) {
            if (!handle.isClientBound() || !isActive(handle) || now - handle.lastClientSeenAt() <= graceMs) {
                continue;
            }
            log.info("客户端租约过期，取消运行 runId={} sessionId={} lastSeenAgoMs={}",
                handle.runId(), handle.sessionId(), now - handle.lastClientSeenAt());
            handle.cancel();
            auditService.markCancelling(handle.runId());
            cancelled++;
        }
        return cancelled;
    }

    /** 查询某会话当前仍在运行的 run（同会话同时只允许一个）。 */
    public WorkbenchRunHandle findActiveBySession(Long sessionId, String userKey) {
        if (sessionId == null) {
            return null;
        }
        WorkbenchRunHandle newest = null;
        for (WorkbenchRunHandle handle : runs.values()) {
            if (!sessionId.equals(handle.sessionId()) || !isActive(handle)) {
                continue;
            }
            if (userKey != null && !userKey.equals(handle.userKey())) {
                continue;
            }
            if (newest == null || handle.startedAt() > newest.startedAt()) {
                newest = handle;
            }
        }
        return newest;
    }

    public boolean cancel(String runId, String userKey) {
        WorkbenchRunHandle handle = get(runId);
        if (handle == null
                || (!handle.userKey().equals(userKey) && !adminGuard.isSuperAdmin(userKey))) {
            return false;
        }
        if (!isActive(handle)) {
            return false;
        }
        handle.cancel();
        auditService.markCancelling(runId);
        return true;
    }

    /**
     * 按会话取消仍在运行的请求，用于客户端断开或 SSE 超时后的兜底。
     */
    public int cancelBySession(Long sessionId, String userKey) {
        if (sessionId == null) {
            return 0;
        }
        int cancelled = 0;
        for (WorkbenchRunHandle handle : runs.values()) {
            if (sessionId.equals(handle.sessionId())
                    && (userKey == null || userKey.equals(handle.userKey()))
                    && isActive(handle)) {
                handle.cancel();
                auditService.markCancelling(handle.runId());
                cancelled++;
            }
        }
        return cancelled;
    }

    /**
     * 按会话集合取消在途运行：用于关闭 GENERAL 工作模式时批量回滚。
     */
    public int cancelBySessions(java.util.Collection<Long> sessionIds, String reason) {
        if (sessionIds == null || sessionIds.isEmpty()) {
            return 0;
        }
        int cancelled = 0;
        for (WorkbenchRunHandle handle : runs.values()) {
            if (sessionIds.contains(handle.sessionId()) && isActive(handle)) {
                log.info("关闭工作模式，取消在途运行 runId={} sessionId={} reason={}",
                        handle.runId(), handle.sessionId(), reason);
                handle.cancel();
                auditService.markCancelling(handle.runId());
                cancelled++;
            }
        }
        return cancelled;
    }

    public void finish(String runId, String status) {
        WorkbenchRunHandle handle = get(runId);
        if (handle != null) {
            handle.status(status);
            handle.phase("DONE");
            handle.finishedAt(System.currentTimeMillis());
        }
    }

    /**
     * 定期回收已结束且超过保留期的运行句柄。
     */
    @Scheduled(fixedDelayString = "${wanji.agent.workbench.run-cleanup-interval-ms:60000}")
    public void cleanupExpiredRuns() {
        purgeExpired(System.currentTimeMillis());
    }

    /**
     * 巡检本进程内超过最大执行时长仍未收尾的运行。正常路径由流服务的整轮超时负责，
     * 这里是兜底：工具或上游阻塞导致 Flux 无法终止时，主动取消并落终态。
     */
    @Scheduled(fixedDelayString = "${wanji.agent.workbench.stale-run-check-interval-ms:60000}")
    public void cleanupStaleRuns() {
        cleanupStaleRuns(System.currentTimeMillis());
    }

    int cleanupStaleRuns(long now) {
        long timeoutMs = (Math.max(1, properties.getRunTimeoutMinutes())
            + Math.max(0, properties.getStaleRunGraceMinutes())) * 60_000L;
        int cancelled = 0;
        for (WorkbenchRunHandle handle : runs.values()) {
            if (!isActive(handle) || now - handle.startedAt() <= timeoutMs) {
                continue;
            }
            long elapsed = Math.max(0, now - handle.startedAt());
            String reason = "运行超过最大执行时长且未正常收尾，已自动取消";
            log.warn("检测到僵尸运行 runId={} sessionId={} elapsedMs={}，主动取消",
                handle.runId(), handle.sessionId(), elapsed);
            handle.cancel();
            auditService.markStale(handle.runId(), elapsed, reason);
            finish(handle.runId(), "CANCELLED");
            cancelled++;
        }
        return cancelled;
    }

    /**
     * 定期清理数据库中超过最大执行时长仍为 RUNNING/CANCELLING 的记录，
     * 覆盖进程异常退出、内存句柄已丢失的情况。
     */
    @Scheduled(fixedDelayString = "${wanji.agent.workbench.stale-run-db-cleanup-interval-ms:300000}")
    public void cleanupStaleDbRuns() {
        if (!properties.isStaleRunDbCleanupEnabled()) {
            return;
        }
        long staleMs = (Math.max(1, properties.getRunTimeoutMinutes())
            + Math.max(0, properties.getStaleRunGraceMinutes())) * 60_000L;
        auditService.cancelStaleRuns(new Date(System.currentTimeMillis() - staleMs),
            "运行超过最大执行时长且未正常收尾，已自动取消");
    }

    /**
     * 启动时清理上次进程遗留的 RUNNING/CANCELLING 记录。
     * 当前运行登记表是单实例内存版，多副本部署时应关闭此开关。
     */
    @EventListener(ApplicationReadyEvent.class)
    public void cleanupStaleRunsOnStartup() {
        if (!properties.isStartupStaleCleanupEnabled()) {
            return;
        }
        long graceMs = Math.max(0, properties.getStartupStaleRunGraceMinutes()) * 60_000L;
        int cancelled = auditService.cancelStaleRuns(
            new Date(System.currentTimeMillis() - graceMs), "服务重启，运行已中断");
        if (cancelled > 0) {
            log.warn("启动清理残留运行 {} 条", cancelled);
        }
    }

    private void purgeExpired(long now) {
        long ttlMs = Math.max(1, properties.getRunRetentionMinutes()) * 60_000L;
        int before = runs.size();
        runs.entrySet().removeIf(entry -> {
            Long finishedAt = entry.getValue().finishedAt();
            return finishedAt != null && now - finishedAt > ttlMs;
        });
        int removed = before - runs.size();
        if (removed > 0) {
            log.debug("回收已结束的工作台运行 {} 个，剩余 {}", removed, runs.size());
        }
    }

    private static boolean isActive(WorkbenchRunHandle handle) {
        return "RUNNING".equals(handle.status()) || "CANCELLING".equals(handle.status());
    }
}
