package com.wanji.know.dto.workbench;

import lombok.Data;

/**
 * 工作台运行审计查询条件。
 */
@Data
public class WorkbenchRunAuditQuery {

    private String runId;

    private Long sessionId;

    private String userKey;

    private Long agentId;

    private String status;

    /** yyyy-MM-dd */
    private String beginTime;

    /** yyyy-MM-dd */
    private String endTime;

    private Integer pageNum;

    private Integer pageSize;
}
