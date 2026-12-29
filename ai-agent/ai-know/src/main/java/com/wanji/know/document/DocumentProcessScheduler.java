package com.wanji.know.document;

import com.wanji.common.core.redis.RedisCache;
import com.wanji.know.config.DocumentProcessConfig;
import com.wanji.know.domain.AiDocuments;
import com.wanji.know.service.IAiDocumentsService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * 文档处理调度器（统一调度器驱动）。
 * <p>批量上传、重新处理、失败自动重试、崩溃自愈全部由本调度器按全局并发上限领取执行：
 * <ul>
 *   <li>请求层只负责「登记任务」（置 PROCESSING / next_retry_at=now），不直接 submit 解析；</li>
 *   <li>每轮扫描领取一批可处理文档（初始 PROCESSING 或 FAILED 且退避到期的自动重试）；</li>
 *   <li>多实例一致性：Leader 租约保证单实例扫描；Redis 原子计数限全局并发；每文档 SETNX 锁杜绝重复执行；</li>
 *   <li>新 Leader 上任即重置并发计数，从而即刻回收并续跑崩溃/重启残留的 PROCESSING 孤儿任务。</li>
 * </ul>
 */
@Slf4j
@Component
public class DocumentProcessScheduler {

    private static final String LEADER_KEY = "doc:process:leader";
    private static final String INFLIGHT_KEY = "doc:process:inflight";
    /** 在飞文档集合（成员=已派发的 docId），用于 in-flight 自愈：识别「锁已过期却仍占 in-flight」的僵死槽位 */
    private static final String INFLIGHT_IDS_KEY = "doc:process:inflight:ids";
    /** 每个在飞文档的派发起始时间（epoch 毫秒），供硬超时看门狗按墙钟时长回收超时任务 */
    private static final String START_TIME_KEY_PREFIX = "doc:process:start:";
    private static final String LOCK_PREFIX = "doc:process:lock:";

    private final DocumentProcessConfig config;
    private final ExecutorService documentProcessExecutor;
    private final RedisCache redisCache;
    private final IAiDocumentsService aiDocumentsService;
    /** 实例身份：重启即变；用于 Leader 租约续期与锁归属校验 */
    private final String instanceId = UUID.randomUUID().toString();

    public DocumentProcessScheduler(@Qualifier("documentProcessExecutor") ExecutorService documentProcessExecutor,
                                    RedisCache redisCache,
                                    IAiDocumentsService aiDocumentsService,
                                    DocumentProcessConfig config) {
        this.documentProcessExecutor = documentProcessExecutor;
        this.redisCache = redisCache;
        this.aiDocumentsService = aiDocumentsService;
        this.config = config;
    }

    @Scheduled(fixedDelayString = "${doc.process.scan-interval-ms:15000}", initialDelay = 5000)
    public void scan() {
        if (!config.isEnabled()) {
            return;
        }
        try {
            if (!isLeaderOrAcquire()) {
                return;
            }
        } catch (Exception e) {
            log.warn("文档处理 Leader 租约获取异常(本批次跳过): {}", e.getMessage());
            return;
        }
        try {
            int max = Math.max(1, config.getMaxConcurrency());
            // 领取窗口放宽到 batchLimit，不要收窄到 max：多实例下候选按 id 升序，若最低 id 的若干文档锁被其它 Pod 持有，
            // limit==max 时每轮只看到这几个被锁文档、全部 skip、一趟都派不出去（处理中恒为 0 卡死）。
            // 放宽后每轮可跳过被锁文档、顺次派发后续空闲文档；真正的并发闸仍由 inflight<max + 每文档锁兜底。
            int limit = Math.max(1, config.getBatchLimit());
            int dispatched = 0;
            try {
                // 每轮先回收「锁已过期却仍占 in-flight」的僵死槽位，否则会被永不完成的挂起任务永远卡在 inflight>=max
                reclaimStaleInflight();
                // 其次按「派发起始 + 硬超时」回收：即便锁仍在位（如外部调用挂死且无超时），超时也强制释放槽位
                watchdogTimeoutInflight();
                List<AiDocuments> candidates = aiDocumentsService.claimProcessCandidates(limit, config.getRetryMax());
                for (AiDocuments doc : candidates) {
                    if (inflight() >= max) {
                        break; // 全局在飞已达上限，其余下轮再取（锁未抢则不占配额）
                    }
                    if (!tryAcquireDocLock(doc.getId())) {
                        continue; // 锁被持有：其它 Pod 正在处理或锁未过期
                    }
                    long slot = incrementInflight();
                    if (slot > max) {
                        decrementInflight();
                        releaseDocLock(doc.getId());
                        continue;
                    }
                    addInflightDoc(doc.getId());
                    recordStartTime(doc.getId());
                    log.info("文档调度派发 docId={} 槽位{}/{} title={}", doc.getId(), slot, max, doc.getTitle());
                    dispatch(doc.getId());
                    dispatched++;
                }
            } catch (Exception e) {
                log.error("文档处理调度扫描异常", e);
            }
            // 每轮（默认 15s）调度心跳：处理中=在飞数(Redis 原子计数)，排队待处理=可领取总数−在飞。
            long processing = Math.max(0, inflight());
            long queued = Math.max(0, aiDocumentsService.countQueued() - processing);
            log.info("文档处理队列状态: 处理中={}, 排队待处理={}, 本轮派发={}", processing, queued, dispatched);
        } catch (Exception e) {
            log.error("文档处理调度扫描异常", e);
        }
    }

    private void dispatch(Long docId) {
        documentProcessExecutor.submit(() -> {
            try {
                aiDocumentsService.processDocumentFromDispatcher(docId);
            } catch (Exception e) {
                log.error("调度执行文档处理异常 docId={}", docId, e);
            } finally {
                releaseDocLock(docId);
                decrementInflight();
                removeInflightDoc(docId);
                removeStartTime(docId);
            }
        });
    }

    /**
     * Leader 租约：SETNX 抢到即成为 Leader（重置全局并发计数）；已是本 Leader 则续租。
     * 非 Leader 返回 false，本轮不扫库。
     */
    private boolean isLeaderOrAcquire() {
        Boolean acquired = redisCache.redisTemplate.opsForValue().setIfAbsent(
                LEADER_KEY, instanceId, config.getLeaderTtlSeconds(), TimeUnit.SECONDS);
        if (Boolean.TRUE.equals(acquired)) {
            // 多实例安全：不可整体清空共享 in-flight 计数/集合。整体删除会把其它仍存活 Pod 正在进行的工作
            // 一并抹掉，造成「处理中=0」假象 + 并发上限失真（9/3 事故根因）。改为调和：
            // 移除「锁已消失」的崩溃残留（保持 8/27 的崩溃自愈），保留其它实例在位锁对应的在飞文档，
            // 再从集合重建计数。
            reconcileInflightOnLeader();
            log.info("文档处理调度器成为 Leader, instance={}", instanceId);
            return true;
        }
        Object current = redisCache.redisTemplate.opsForValue().get(LEADER_KEY);
        if (instanceId.equals(current)) {
            redisCache.redisTemplate.expire(LEADER_KEY, config.getLeaderTtlSeconds(), TimeUnit.SECONDS);
            return true;
        }
        return false;
    }

    /**
     * 上位后调和共享 in-flight 状态：从 in-flight 集合剔除「锁已消失（崩溃残留）」的成员并重建计数，
     * 保留「锁仍在位（其它存活实例正在处理）」的文档。既自愈崩溃实例遗留的高位计数，也不误清其它实例的在飞工作。
     */
    private void reconcileInflightOnLeader() {
        try {
            Set<Object> members = redisCache.redisTemplate.opsForSet().members(INFLIGHT_IDS_KEY);
            int kept = 0;
            if (members != null) {
                for (Object m : members) {
                    if (m == null) {
                        continue;
                    }
                    String docId = m.toString();
                    if (!Boolean.TRUE.equals(redisCache.redisTemplate.hasKey(LOCK_PREFIX + docId))) {
                        removeInflightDoc(Long.valueOf(docId));
                    } else {
                        kept++;
                    }
                }
            }
            redisCache.redisTemplate.opsForValue().set(INFLIGHT_KEY, kept);
        } catch (Exception e) {
            log.warn("调和 in-flight 状态失败(忽略, 下轮再试): {}", e.getMessage());
        }
    }

    private boolean tryAcquireDocLock(Long docId) {
        return Boolean.TRUE.equals(redisCache.redisTemplate.opsForValue().setIfAbsent(
                LOCK_PREFIX + docId, instanceId, config.getLockTtlSeconds(), TimeUnit.SECONDS));
    }

    private void releaseDocLock(Long docId) {
        String key = LOCK_PREFIX + docId;
        if (instanceId.equals(redisCache.redisTemplate.opsForValue().get(key))) {
            redisCache.redisTemplate.delete(key);
        }
    }

    private long inflight() {
        Object v = redisCache.redisTemplate.opsForValue().get(INFLIGHT_KEY);
        return v == null ? 0 : Long.parseLong(String.valueOf(v));
    }

    private long incrementInflight() {
        Long v = redisCache.redisTemplate.opsForValue().increment(INFLIGHT_KEY);
        return v == null ? 0 : v;
    }

    private void decrementInflight() {
        Long v = redisCache.redisTemplate.opsForValue().decrement(INFLIGHT_KEY);
        if (v != null && v < 0) {
            redisCache.redisTemplate.opsForValue().set(INFLIGHT_KEY, 0);
        }
    }

    private void addInflightDoc(Long docId) {
        try {
            redisCache.redisTemplate.opsForSet().add(INFLIGHT_IDS_KEY, String.valueOf(docId));
        } catch (Exception e) {
            log.warn("in-flight 集合登记失败(忽略) docId={}: {}", docId, e.getMessage());
        }
    }

    private void removeInflightDoc(Long docId) {
        try {
            redisCache.redisTemplate.opsForSet().remove(INFLIGHT_IDS_KEY, String.valueOf(docId));
        } catch (Exception e) {
            log.warn("in-flight 集合移除失败(忽略) docId={}: {}", docId, e.getMessage());
        }
    }

    private void recordStartTime(Long docId) {
        try {
            redisCache.redisTemplate.opsForValue().set(START_TIME_KEY_PREFIX + docId,
                    System.currentTimeMillis(), config.getProcessingTimeoutSeconds() + 120, TimeUnit.SECONDS);
        } catch (Exception e) {
            log.warn("记录派发开始时间失败(忽略) docId={}: {}", docId, e.getMessage());
        }
    }

    private void removeStartTime(Long docId) {
        try {
            redisCache.redisTemplate.delete(START_TIME_KEY_PREFIX + docId);
        } catch (Exception e) {
            log.warn("移除派发开始时间失败(忽略) docId={}: {}", docId, e.getMessage());
        }
    }

    /**
     * 硬超时看门狗：对「派发后超过 {@code processingTimeoutSeconds} 仍未完成」的在飞文档强制释放槽位。
     * <p>与 {@link #reclaimStaleInflight()}（依锁过期回收）互补：即便锁仍在位——例如外部模型调用慢/挂起——
     * 看门狗也按墙钟时长把它从 inflight 集合摘除、归还配额，使调度器得以继续派发后续文档，不整体楔死。</p>
     * <p>注意：<b>只归还 in-flight 槽位，不打断原 worker 线程、不改文档状态、不删执行锁</b>。
     * 原线程继续自行收尾（外部调用已由 OCR/模型读超时兜底到点返回），跑完自然 release 锁并按状态机落实
     * （成功→ENABLED，失败→FAILED 重试）；锁到 TTL 仍未结束时由 {@link #reclaimStaleInflight()} / 下一轮领取接手。
     * 这样既不误杀「合法但偏慢」的大文档（避免 failed→enabled 的非法状态转换把成功结果丢掉），
     * 又能保证并发槽位不被长期占死。</p>
     */
    private void watchdogTimeoutInflight() {
        try {
            Set<Object> members = redisCache.redisTemplate.opsForSet().members(INFLIGHT_IDS_KEY);
            if (members == null || members.isEmpty()) {
                return;
            }
            long timeoutMs = config.getProcessingTimeoutSeconds() * 1000L;
            long now = System.currentTimeMillis();
            for (Object m : members) {
                if (m == null) {
                    continue;
                }
                String key = START_TIME_KEY_PREFIX + m;
                Object startVal = redisCache.redisTemplate.opsForValue().get(key);
                if (startVal == null) {
                    continue; // 无开始时间（异常旧数据/兼容），交给锁过期回收或正常完成
                }
                long start;
                try {
                    start = Long.parseLong(String.valueOf(startVal));
                } catch (NumberFormatException e) {
                    continue;
                }
                if (now - start <= timeoutMs) {
                    continue;
                }
                Long docId = Long.valueOf(m.toString());
                removeInflightDoc(docId);
                decrementInflight();
                removeStartTime(docId);
                log.warn("文档处理硬超时看门狗：释放超时槽位 docId={}, 运行>{}s（原线程继续收尾，锁到期自动接管）",
                        docId, timeoutMs / 1000);
            }
        } catch (Exception e) {
            // 看门狗失败不影响主流程，下轮再试
            log.warn("文档处理硬超时看门狗扫描异常(忽略, 下轮再试): {}", e.getMessage());
        }
    }

    /**
     * in-flight 自愈：回收「锁已过期却仍占 in-flight」的僵死槽位。
     * <p>worker 若挂在无超时的调用上（已被补丁 A 的读超时消除），锁 TTL 到期后 Redis 锁消失，
     * 但 in-flight 计数永远不会 DECR，把调度器永久卡死在 {@code inflight>=max}、一趟都派不出去。
     * 此处对每个在飞 docId 校验其锁，锁已消失者视为僵死，DECR 归还配额并解除集合占用，使调度器继续派发。
     * 锁仍在位的一律不动，正常长任务不受影响。</p>
     */
    private void reclaimStaleInflight() {
        try {
            Set<Object> members = redisCache.redisTemplate.opsForSet().members(INFLIGHT_IDS_KEY);
            if (members == null || members.isEmpty()) {
                return;
            }
            for (Object m : members) {
                if (m == null) {
                    continue;
                }
                String docId = m.toString();
                if (!Boolean.TRUE.equals(redisCache.redisTemplate.hasKey(LOCK_PREFIX + docId))) {
                    removeInflightDoc(Long.valueOf(docId));
                    decrementInflight();
                    log.warn("文档处理 in-flight 自愈：回收僵死槽位 docId={}", docId);
                }
            }
        } catch (Exception e) {
            // 集合扫描失败不影响主流程，下轮再试
            log.warn("文档处理 in-flight 自愈扫描异常(忽略, 下轮再试): {}", e.getMessage());
        }
    }
}
