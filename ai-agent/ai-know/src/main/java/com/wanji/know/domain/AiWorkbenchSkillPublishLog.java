package com.wanji.know.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.Date;

/**
 * 工作台技能公开流程操作日志 ai_workbench_skill_publish_log
 */
@Data
@TableName("ai_workbench_skill_publish_log")
public class AiWorkbenchSkillPublishLog implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    private Long requestId;

    private Long skillId;

    private String skillName;

    /** APPLY / PASS / REJECT / CANCEL / OFFLINE / REASSIGN / EXEMPT_PUBLISH / CONFLICT_REJECT */
    private String action;

    private String operatorUserKey;

    private String fromReviewerUserKey;

    private String toReviewerUserKey;

    private String reason;

    /** 操作明细 JSON，如审核检查项勾选快照 */
    private String detail;

    private Date createTime;
}
