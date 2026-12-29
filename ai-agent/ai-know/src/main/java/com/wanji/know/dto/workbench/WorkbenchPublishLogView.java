package com.wanji.know.dto.workbench;

import lombok.Data;

import java.util.Date;

/**
 * 公开流程操作日志视图。
 */
@Data
public class WorkbenchPublishLogView {

    private Long id;

    private Long requestId;

    private Long skillId;

    private String skillName;

    private String action;

    private String operatorUserKey;

    private String fromReviewerUserKey;

    private String toReviewerUserKey;

    private String reason;

    private String detail;

    private Date createTime;
}
