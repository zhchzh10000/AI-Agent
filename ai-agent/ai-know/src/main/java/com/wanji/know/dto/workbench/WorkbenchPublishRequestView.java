package com.wanji.know.dto.workbench;

import lombok.Data;

import java.util.Date;

/**
 * 公开申请视图（用户侧与审核侧共用）。
 */
@Data
public class WorkbenchPublishRequestView {

    private Long id;

    private Long skillId;

    private String skillName;

    private String applicantUserKey;

    private Long applicantDeptId;

    private String status;

    private String reviewMode;

    private String applyReason;

    private String assignedReviewerUserKey;

    private Long assignedReviewerDeptId;

    private Date assignedTime;

    private String reviewComment;

    private String reviewerUserKey;

    private Long reviewerDeptId;

    private Date reviewTime;

    private String contentHash;

    private Date createTime;

    private Date updateTime;

    /** 指定审核人账号是否失效/停用/撤权 */
    private Boolean reviewerUnavailable;

    /** 当前登录人是否可审核该申请 */
    private Boolean canReview;

    /** 申请时文件清单 */
    private java.util.List<WorkbenchFileManifestEntry> files;
}
