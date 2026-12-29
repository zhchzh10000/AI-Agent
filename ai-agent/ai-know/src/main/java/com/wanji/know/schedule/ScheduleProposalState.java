package com.wanji.know.schedule;

/**
 * 定时任务草案状态。
 */
public final class ScheduleProposalState {

    /** 待确认 */
    public static final String PENDING = "pending";
    /** 已确认并创建任务 */
    public static final String CONFIRMED = "confirmed";
    /** 用户取消 */
    public static final String CANCELLED = "cancelled";
    /** 已过期 */
    public static final String EXPIRED = "expired";

    private ScheduleProposalState() {
    }

    public static boolean isTerminal(String state) {
        return CONFIRMED.equals(state) || CANCELLED.equals(state) || EXPIRED.equals(state);
    }
}
