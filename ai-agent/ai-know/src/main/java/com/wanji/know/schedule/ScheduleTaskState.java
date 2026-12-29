package com.wanji.know.schedule;

/**
 * 定时任务计划状态。
 */
public final class ScheduleTaskState {

    /** 已启用，参与调度 */
    public static final String ENABLED = "enabled";
    /** 已暂停，不参与自动调度，保留 next_run */
    public static final String PAUSED = "paused";
    /** 已结束，无下一次执行 */
    public static final String COMPLETED = "completed";
    /** 已删除（软删除） */
    public static final String DELETED = "deleted";

    private ScheduleTaskState() {
    }
}
