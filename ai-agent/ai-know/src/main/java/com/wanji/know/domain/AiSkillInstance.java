package com.wanji.know.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.wanji.common.core.domain.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 用户技能实例 — 个人工作区 ai_skill_instance
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("ai_skill_instance")
public class AiSkillInstance extends BaseEntity {

    public static final String TYPE_OWNED = "owned";
    public static final String TYPE_INSTALLED = "installed";
    public static final String STATUS_ACTIVE = "active";

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    @TableField("user_key")
    private String userKey;

    @TableField("catalog_skill_id")
    private Long catalogSkillId;

    @TableField("source_instance_id")
    private Long sourceInstanceId;

    @TableField("instance_type")
    private String instanceType;

    @TableField("workspace_path")
    private String workspacePath;

    @TableField("display_name")
    private String displayName;

    private String status;

    @TableField("installed_at")
    private java.util.Date installedAt;

    @TableLogic(value = "0", delval = "1")
    private String delFlag;
}
