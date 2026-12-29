package com.wanji.know.schedule;

/**
 * 定时任务触发来源。
 */
public final class ScheduleTriggerKind {

    /** 定时触发 */
    public static final String TIMER = "timer";
    /** 手动触发 */
    public static final String MANUAL = "manual";

    private ScheduleTriggerKind() {
    }
}
