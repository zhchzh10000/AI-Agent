package com.wanji.framework.config;

import com.alibaba.ttl.threadpool.TtlExecutors;
import com.wanji.common.utils.Threads;
import org.apache.commons.lang3.concurrent.BasicThreadFactory;
import org.jspecify.annotations.NonNull;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.*;

/**
 * 线程池配置
 *
 * @author wanji
 **/
@Configuration
public class ThreadPoolConfig {

    // 获取 CPU核心数
    private static final int CPU_CORES = Runtime.getRuntime().availableProcessors();

    @Value("${ai.ocr.pool.core-size:2}")
    private int ocrPoolCoreSize;

    @Value("${ai.ocr.pool.max-size:4}")
    private int ocrPoolMaxSize;

    @Value("${ai.ocr.pool.queue-capacity:100}")
    private int ocrPoolQueueCapacity;

    // 核心线程池大小
    private int corePoolSize = 50;

    // 最大可创建的线程数
    private int maxPoolSize = 200;

    // 队列最大长度
    private int queueCapacity = 1000;

    // 线程池维护线程所允许的空闲时间
    private int keepAliveSeconds = 300;

    @Bean(name = "threadPoolTaskExecutor")
    public ThreadPoolTaskExecutor threadPoolTaskExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setMaxPoolSize(maxPoolSize);
        executor.setCorePoolSize(corePoolSize);
        executor.setQueueCapacity(queueCapacity);
        executor.setKeepAliveSeconds(keepAliveSeconds);
        // 线程池对拒绝任务(无线程可用)的处理策略
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.CallerRunsPolicy());
        return executor;
    }

    /**
     * 执行周期性或定时任务
     */
    @Bean(name = "scheduledExecutorService")
    protected ScheduledExecutorService scheduledExecutorService() {
        return new ScheduledThreadPoolExecutor(corePoolSize, new BasicThreadFactory.Builder().namingPattern("schedule-pool-%d").daemon(true).build(), new ThreadPoolExecutor.CallerRunsPolicy()) {
            @Override
            protected void afterExecute(Runnable r, Throwable t) {
                super.afterExecute(r, t);
                Threads.printException(r, t);
            }
        };
    }


    /**
     * IO密集型线程池
     * 适用于多阻塞、等待的任务（如网络请求、文件IO、数据库操作）
     */
    @Bean(name = "ioIntensiveThreadPool")
    public ExecutorService ioIntensiveThreadPool() {
        return TtlExecutors.getTtlExecutorService(new ThreadPoolExecutor(
                CPU_CORES * 2,                // 核心线程数
                CPU_CORES * 4,                // 最大线程数
                60L,                          // 空闲线程存活时间
                TimeUnit.SECONDS, new LinkedBlockingQueue<>(2000), // 更大的任务队列（IO任务等待时间长）
                new ThreadFactory() {
                    private int count = 0;

                    @Override
                    public Thread newThread(@NonNull Runnable r) {
                        Thread thread = new Thread(r);
                        thread.setName("io-pool-" + (++count));
                        thread.setDaemon(false);
                        return thread;
                    }
                }, new ThreadPoolExecutor.CallerRunsPolicy()));
    }

    /**
     * 知识库文档解析专用池：与 {@link #ioIntensiveThreadPool}、{@link #previewTaskExecutor} 完全隔离，
     * 批量文档处理不再挤占附件解析。由文档处理调度器按全局并发上限(DocProcessConfig.maxConcurrency)
     * 限流派发，此处有界队列 + CallerRuns 仅作安全兜底，正常不会触发拒绝。
     */
    @Bean(name = "documentProcessExecutor")
    public ExecutorService documentProcessExecutor() {
        return TtlExecutors.getTtlExecutorService(new ThreadPoolExecutor(
                CPU_CORES,                  // 核心线程数
                CPU_CORES * 2,              // 最大线程数
                60L,
                TimeUnit.SECONDS,
                new LinkedBlockingQueue<>(200),
                new ThreadFactory() {
                    private int count = 0;

                    @Override
                    public Thread newThread(@NonNull Runnable r) {
                        Thread t = new Thread(r, "doc-process-pool-" + (++count));
                        t.setDaemon(false);
                        return t;
                    }
                },
                new ThreadPoolExecutor.CallerRunsPolicy()));
    }

    /**
     * 知识库 PDF→HTML 等预览任务专用池，与 IO 池、OCR 隔离；有界队列防堆积 OOM。
     */
    @Bean(name = "previewTaskExecutor")
    public ExecutorService previewTaskExecutor() {
        return TtlExecutors.getTtlExecutorService(new ThreadPoolExecutor(
                Math.max(2, CPU_CORES / 2),
                Math.max(4, CPU_CORES * 2),
                60L,
                TimeUnit.SECONDS,
                new LinkedBlockingQueue<>(500),
                new ThreadFactory() {
                    private int count = 0;

                    @Override
                    public Thread newThread(@NonNull Runnable r) {
                        Thread t = new Thread(r, "preview-pool-" + (++count));
                        t.setDaemon(false);
                        return t;
                    }
                },
                new ThreadPoolExecutor.CallerRunsPolicy()));
    }

    /**
     * 批量评测：与文档 IO 池隔离，有界队列；任务为大模型同步调用，并发不宜过高。
     */
    @Bean(name = "batchQaExecutor")
    public ExecutorService batchQaExecutor() {
        return TtlExecutors.getTtlExecutorService(new ThreadPoolExecutor(
                Math.max(2, CPU_CORES),
                Math.max(4, CPU_CORES * 2),
                60L,
                TimeUnit.SECONDS,
                new LinkedBlockingQueue<>(300),
                new ThreadFactory() {
                    private int count = 0;

                    @Override
                    public Thread newThread(@NonNull Runnable r) {
                        Thread t = new Thread(r, "batch-qa-pool-" + (++count));
                        t.setDaemon(false);
                        return t;
                    }
                },
                new ThreadPoolExecutor.CallerRunsPolicy()));
    }

    /**
     * 批量评测单题调用池：供单题超时控制使用，避免在运行线程内嵌套等待自身线程池造成死锁。
     */
    @Bean(name = "batchQaItemExecutor")
    public ExecutorService batchQaItemExecutor() {
        return TtlExecutors.getTtlExecutorService(new ThreadPoolExecutor(
                Math.max(4, CPU_CORES),
                Math.max(4, CPU_CORES * 2),
                60L,
                TimeUnit.SECONDS,
                new LinkedBlockingQueue<>(300),
                new ThreadFactory() {
                    private int count = 0;

                    @Override
                    public Thread newThread(@NonNull Runnable r) {
                        Thread t = new Thread(r, "batch-qa-item-pool-" + (++count));
                        t.setDaemon(true);
                        return t;
                    }
                },
                new ThreadPoolExecutor.CallerRunsPolicy()));
    }

    /**
     * 知识库 PDF 扫描页 OCR 专用池：与 {@link #ioIntensiveThreadPool}、{@link #previewTaskExecutor} 隔离；有界队列 + CallerRuns 背压。
     */
    @Bean(name = "ocrPageExecutor")
    public ExecutorService ocrPageExecutor() {
        int core = Math.max(1, ocrPoolCoreSize);
        int max = Math.max(core, ocrPoolMaxSize);
        int queueCap = Math.max(1, ocrPoolQueueCapacity);
        return TtlExecutors.getTtlExecutorService(new ThreadPoolExecutor(
                core,
                max,
                60L,
                TimeUnit.SECONDS,
                new LinkedBlockingQueue<>(queueCap),
                new ThreadFactory() {
                    private int count = 0;

                    @Override
                    public Thread newThread(@NonNull Runnable r) {
                        Thread t = new Thread(r, "ocr-page-pool-" + (++count));
                        t.setDaemon(false);
                        return t;
                    }
                },
                new ThreadPoolExecutor.CallerRunsPolicy()));
    }
}
