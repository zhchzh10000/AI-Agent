package com.wanji.know.dto.skill;

import lombok.Data;

import java.util.Date;

/**
 * 平台内查询技能对外发布状态。
 */
@Data
public class SkillPublishInfoResponse {

    private Long skillId;

    private String publishKey;

    /** close | open */
    private String publishStatus;

    /** 相对路径，如 /publish/skill/{key}/detail */
    private String detailPath;

    /** 相对路径，如 /publish/skill/{key} */
    private String pagePath;

    /** API 前缀，如 /public/skill/chat */
    private String apiBasePath;

    private Date publishedAt;
}
