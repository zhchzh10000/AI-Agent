package com.wanji.know.dto.workbench;

import lombok.Data;

import java.util.List;

/**
 * 申请人视角：某技能的公开状态与历史。
 */
@Data
public class WorkbenchPublishStatusView {

    private Long skillId;

    private String skillName;

    private String visibility;

    private String publishStatus;

    private WorkbenchPublishRequestView latestRequest;

    private List<WorkbenchPublishRequestView> history;
}
