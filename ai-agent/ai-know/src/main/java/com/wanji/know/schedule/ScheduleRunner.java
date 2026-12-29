package com.wanji.know.schedule;

/**
 * 定时任务执行器。
 *
 * <p>由 {@link ScheduleExecutionService} 提交到专用线程池执行；实现放在任务 7，
 * 负责任务模式调用、事件消费、进度、结果关联与失败收尾。</p>
 */
public interface ScheduleRunner {

    /**
     * 执行一次已领取的运行。
     */
    void run(ClaimResult claim);
}
