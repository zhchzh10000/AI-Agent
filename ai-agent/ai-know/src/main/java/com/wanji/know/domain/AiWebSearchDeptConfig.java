package com.wanji.know.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.wanji.common.core.domain.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 联网检索部门配置 ai_web_search_dept_config
 */
@EqualsAndHashCode(callSuper = false)
@Data
@TableName("ai_web_search_dept_config")
public class AiWebSearchDeptConfig extends BaseEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    @TableField("dept_id")
    private Long deptId;

    @TableField("enabled")
    private Integer enabled;

    @TableField("monthly_quota_per_user")
    private Integer monthlyQuotaPerUser;
}
