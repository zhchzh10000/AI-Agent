package com.wanji.know.schedule;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.ThreadPoolExecutor;

/**
 * 定时任务专用执行线程池。
 *
 * <p>线程数与许可数一致，队列容量 0：无空闲线程时立即拒绝，
 * 由 {@link ScheduleExecutionService} 转成“繁忙”或失败收尾，避免任务在队列里排队到超时。</p>
 */
@Configuration
public class ScheduleExecutorConfig {

    @Bean(name = "scheduleRunExecutor")
    public ThreadPoolTaskExecutor scheduleRunExecutor(ScheduleProperties props) {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(props.getMaxConcurrentRuns());
        executor.setMaxPoolSize(props.getMaxConcurrentRuns());
        executor.setQueueCapacity(0);
        executor.setThreadNamePrefix("schedule-run-");
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.AbortPolicy());
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(60);
        return executor;
    }
}
