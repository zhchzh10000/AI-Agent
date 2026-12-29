package com.wanji.know.dto.skill;

import lombok.Data;

import java.util.Date;

/**
 * 对外发布详情页（公开，不含 SKILL.md 等工作区敏感内容）。
 */
@Data
public class SkillPublicDetailResponse {

    private String skillName;

    private String displayName;

    private String description;

    /** 标签，英文逗号分隔 */
    private String tags;

    /** SKILL.md 摘要（前几行，不含完整工作区） */
    private String skillMdPreview;

    private Date publishedAt;

    /** 页面使用相对路径 */
    private String pagePath;

    /** 详情页相对路径 */
    private String detailPath;

    /** API 基础路径 */
    private String apiBasePath;

    /** API 登录（仅用户名密码，无验证码） */
    private String loginPath;

    /** 附件上传 */
    private String uploadPath;

    /** 创建会话 */
    private String chatSessionPath;

    /** 追加用户消息 */
    private String chatMessagePath;

    /** 非流式提问 */
    private String chatSendPath;
}
