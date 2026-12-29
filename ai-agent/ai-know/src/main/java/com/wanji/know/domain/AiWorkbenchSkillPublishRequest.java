package com.wanji.know.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.Date;

/**
 * 工作台技能公开申请与审核记录 ai_workbench_skill_publish_request
 */
@Data
@TableName("ai_workbench_skill_publish_request")
public class AiWorkbenchSkillPublishRequest implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    private Long skillId;

    /** 申请时技能名快照 */
    private String skillName;

    private String applicantUserKey;

    private Long applicantDeptId;

    /** PENDING / APPROVED / REJECTED / CANCELLED / OFFLINE */
    private String status;

    /** REVIEW / EXEMPT */
    private String reviewMode;

    private String applyReason;

    private String assignedReviewerUserKey;

    private Long assignedReviewerDeptId;

    private Date assignedTime;

    private String reviewComment;

    private String reviewerUserKey;

    private Long reviewerDeptId;

    private Date reviewTime;

    private String skillVersion;

    private String contentHash;

    private String contentManifest;

    private Date createTime;

    private Date updateTime;
}
