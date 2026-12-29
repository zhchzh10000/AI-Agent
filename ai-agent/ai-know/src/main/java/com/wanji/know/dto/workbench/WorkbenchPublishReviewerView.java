package com.wanji.know.dto.workbench;

import lombok.Data;

/**
 * 审核人候选。
 */
@Data
public class WorkbenchPublishReviewerView {

    private String userKey;

    private String nickName;

    private Long deptId;

    private String deptName;

    private Boolean sameDept;

    /** DEPT_REVIEWER / PARENT_DEPT_REVIEWER / GLOBAL_REVIEWER / SUPER_ADMIN */
    private String source;

    private Boolean defaultReviewer;
}
