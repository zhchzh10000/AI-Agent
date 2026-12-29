package com.wanji.know.schedule;

/**
 * 定时任务执行模式。
 */
public final class ScheduleMode {

    /** 对话模式：任务规划 + 检索 + 汇总 */
    public static final String CHAT = "chat";
    /** 工作模式：工作台技能/工具/产物 */
    public static final String WORK = "work";

    private ScheduleMode() {
    }

    public static boolean isValid(String mode) {
        return CHAT.equals(mode) || WORK.equals(mode);
    }
}
