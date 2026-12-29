package com.wanji.know.dto.response;

import lombok.Data;

/**
 * 每个任务的未读运行数。
 */
@Data
public class ScheduleTaskUnreadCount {

    private Long taskId;
    private Integer cnt;
}
