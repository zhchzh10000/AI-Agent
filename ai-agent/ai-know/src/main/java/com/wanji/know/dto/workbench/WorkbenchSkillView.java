package com.wanji.know.dto.workbench;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Builder;
import lombok.Value;

/**
 * 工作台技能视图（面向用户实例）。
 */
@Value
@Builder
public class WorkbenchSkillView {

    Long instanceId;

    Long skillId;

    String name;

    String displayName;

    String description;

    String source;

    /** PUBLIC / PRIVATE */
    String visibility;

    /** 是否本人创建（公开技能也保留 owner） */
    @JsonProperty("isOwner")
    boolean isOwner;

    /** NONE / PENDING / APPROVED / REJECTED / OFFLINE */
    String publishStatus;

    /** 是否可申请公开（本人私有、未审核中） */
    boolean canApplyPublish;

    /** 是否可删除（本人私有、未审核中） */
    boolean canDelete;

    /** 是否可下架（本人公开技能） */
    boolean canOffline;

    /** 是否存在同名公开技能冲突 */
    boolean nameConflict;

    boolean enabled;

    boolean producesFiles;
}
