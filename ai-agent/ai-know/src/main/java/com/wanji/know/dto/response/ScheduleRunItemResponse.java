package com.wanji.know.dto.response;

import lombok.Data;

/**
 * 定时任务执行历史项。
 */
@Data
public class ScheduleRunItemResponse {

    private Long id;
    /** timer/manual */
    private String triggerKind;
    /** running/success/failed */
    private String state;
    /** chat/work */
    private String mode;
    /** yyyy-MM-dd HH:mm:ss */
    private String startedAt;
    /** 执行耗时（秒），执行中为空 */
    private Integer seconds;
    /** 回答消息ID */
    private Long messageId;
    private String errorText;
    private String prompt;
    /** 回答预览，最多 4000 字符 */
    private String answer;
}
