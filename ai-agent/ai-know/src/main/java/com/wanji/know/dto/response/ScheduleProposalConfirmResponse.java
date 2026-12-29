package com.wanji.know.dto.response;

import lombok.Data;

/**
 * 确认草案创建定时任务的结果。
 */
@Data
public class ScheduleProposalConfirmResponse {

    private Long taskId;
    private Long sessionId;
    private String title;
    /** 任务当前下次执行时间 yyyy-MM-dd HH:mm；任务已删除时为空 */
    private String nextRun;
    /** 任务状态：enabled/paused/completed/deleted */
    private String taskState;
}
