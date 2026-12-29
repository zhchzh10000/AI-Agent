package com.wanji.know.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

import java.util.List;

/**
 * 文档处理调度器配置（统一调度器驱动，含失败自动重试）。
 * <p>对应 application.yml / 环境变量前缀 {@code doc.process}。不配置即用下方默认值。</p>
 */
@Data
@Configuration
@ConfigurationProperties(prefix = "doc.process")
public class DocumentProcessConfig {

    /** 总开关：false 时调度器不扫库不派发（保留手动/同步路径） */
    private boolean enabled = true;

    /** 全局并发上限：整个集群同时解析的文档数（多实例用 Redis 原子计数）。默认 16≈本机 CPU*2 */
    private int maxConcurrency = 16;

    /** 每轮最多领取/派发的文档数（也是批量接口单次上限） */
    private int batchLimit = 30;

    /** @Scheduled 扫描间隔（毫秒） */
    private long scanIntervalMs = 15000;

    /** 单文档 Redis 执行锁 TTL（秒）；Pod 崩溃后超时被其它实例回收续跑。须 > processingTimeoutSeconds，
     *  否则看门狗先放槽位后锁到期，慢而成功的原 worker 未收尾就被重领取，造成重复处理。 */
    private long lockTtlSeconds = 900;

    /**
     * 单文档处理硬超时（秒，自派发起墙钟时长）：超过仍未完成即由看门狗强制回收 in-flight 槽位，
     * 防止「外部调用慢/挂起」把全局并发占满、调度器整夜停死。只归还槽位、不打断线程不改状态，
     * 原 worker 自行收尾，锁到 TTL 后由锁回收/重领取接手。建议 &lt; lockTtlSeconds 以先于锁回收触发。
     */
    private long processingTimeoutSeconds = 600;

    /** 主调度器 Leader 租约 TTL（秒）；>扫描间隔×3，宕机后自动接管 */
    private long leaderTtlSeconds = 45;

    /** 自动重试上限（瞬时类失败）；达到后进入终态 FAILED，仅可手动重新处理 */
    private int retryMax = 5;

    /**
     * 失败重试退避序列（分钟），下标 i 对应「第 i+1 次重试」的等待时长：
     * 第1次→1min，第2次→10min，第3次→1h，第4次及以后→6h。
     */
    private List<Integer> backoffMinutes = List.of(1, 10, 60, 360);
}
