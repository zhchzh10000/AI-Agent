package com.wanji.know.dto.response;

import com.wanji.know.schedule.ScheduleSpec;
import lombok.Data;

/**
 * 定时任务列表项。
 */
@Data
public class ScheduleTaskItemResponse {

    private Long id;
    private Long sessionId;
    private Long agentId;
    private String agentName;
    private String agentUniqueKey;
    private String agentStage;

    /** enabled/paused/completed */
    private String state;
    /** chat/work */
    private String mode;
    /** yyyy-MM-dd HH:mm */
    private String nextRun;

    /** 最新运行ID，可为空 */
    private Long runId;
    /** running/success/failed，可为空 */
    private String runState;
    private String errorText;
    /** yyyy-MM-dd HH:mm:ss */
    private String startedAt;
    /** 未读运行数 */
    private Integer unread;

    private ScheduleSpec spec;
}
