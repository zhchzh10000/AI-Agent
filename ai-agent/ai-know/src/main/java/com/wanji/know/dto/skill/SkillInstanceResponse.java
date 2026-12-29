package com.wanji.know.dto.skill;

import lombok.Data;

import java.util.Date;

/**
 * 个人技能实例列表项
 */
@Data
public class SkillInstanceResponse {

    private Long instanceId;
    private Long catalogSkillId;
    private String name;
    private String displayName;
    private String description;
    private String iconUrl;
    private String instanceType;
    /** 技能类型：skill=技能型 tool=工具型（决定聊天走技能模型还是流模型） */
    private String skillType;
    /** 绑定的模型 id */
    private Long modelId;
    /** 是否为安装实例（instanceType === installed） */
    private Boolean installed;
    private String workspacePath;
    private String workspaceAbsPath;
    private Integer fileCount;
    private Date updateTime;
}
