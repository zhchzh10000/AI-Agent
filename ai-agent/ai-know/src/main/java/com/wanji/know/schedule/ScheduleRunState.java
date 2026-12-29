package com.wanji.know.schedule;

/**
 * 定时任务运行状态。
 */
public final class ScheduleRunState {

    /** 执行中 */
    public static final String RUNNING = "running";
    /** 成功 */
    public static final String SUCCESS = "success";
    /** 失败 */
    public static final String FAILED = "failed";

    private ScheduleRunState() {
    }
}
