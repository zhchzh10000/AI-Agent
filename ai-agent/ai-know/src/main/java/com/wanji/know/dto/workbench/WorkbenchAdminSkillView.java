package com.wanji.know.dto.workbench;

import lombok.Builder;
import lombok.Value;

import java.util.Date;

/**
 * 管理端工作台技能视图。
 */
@Value
@Builder
public class WorkbenchAdminSkillView {

    Long id;

    String name;

    String displayName;

    String description;

    String source;

    /** PUBLIC / PRIVATE */
    String visibility;

    /** 原始所有者/创建者 */
    String ownerUserKey;

    /** NONE / PENDING / APPROVED / REJECTED / OFFLINE */
    String publishStatus;

    Date publishedAt;

    String publishedBy;

    String externalPath;

    String version;

    String requiresMcp;

    Boolean producesFiles;

    String status;

    Integer instanceCount;

    Date updateTime;
}
