package com.wanji.know.dto.response;

import lombok.Data;

import java.util.Date;

/**
 * 每个任务最新运行的轻量查询结果。
 */
@Data
public class ScheduleTaskRunBrief {

    private Long taskId;
    private Long runId;
    private String state;
    private Date startedAt;
    private String errorText;
}
