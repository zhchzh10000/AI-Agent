package com.wanji.know.dto.workbench;

import lombok.Data;

/**
 * 新建工作台会话请求。
 */
@Data
public class WorkbenchSessionCreateRequest {

    /** 智能体唯一标识 */
    private String agentUniqueKey;

    private String title;
}
