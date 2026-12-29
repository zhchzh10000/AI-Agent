package com.wanji.know.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.Date;

/**
 * 工作台用户技能实例 ai_workbench_skill_instance
 */
@Data
@TableName("ai_workbench_skill_instance")
public class AiWorkbenchSkillInstance implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    private String userKey;

    private Long skillId;

    /** 相对 profile 的工作区路径：workbench-workspace/users/{user}/skills/{instanceId} */
    private String workspacePath;

    /** 用户级启用开关：0 停用 1 启用 */
    private Integer enabled;

    /** active / removed */
    private String status;

    @TableLogic(value = "0", delval = "1")
    private String delFlag;

    private Date createTime;

    private Date updateTime;
}
