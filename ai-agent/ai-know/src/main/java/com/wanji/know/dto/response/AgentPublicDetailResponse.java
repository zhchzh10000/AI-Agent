package com.wanji.know.dto.response;

import lombok.Data;

import java.util.Date;

/**
 * 智能体对外发布详情页（公开，供页面+API 接入说明）。
 */
@Data
public class AgentPublicDetailResponse {

    private Long agentId;

    private String uniqueKey;

    private String name;

    private String description;

    private Date publishedAt;

    /** 页面使用相对路径 */
    private String pagePath;

    /** 详情页相对路径 */
    private String detailPath;

    /** API 基础路径 */
    private String apiBasePath;

    /** 登录鉴权（正常接入） */
    private String loginPath;

    /** 问答补充录入（正常接入，需登录） */
    private String kbSupplementPath;

    /** 知识库 TEXT 文档录入（正常接入，需登录） */
    private String documentsPath;

    /** 非流式问答 */
    private String chatSendPath;

    /** 流式问答（SSE） */
    private String chatStreamPath;

    /** 提交反馈 */
    private String feedbackPath;

    /** 取消反馈 */
    private String feedbackCancelPath;

    /** CRM 工单反查 */
    private String crmVisitPath;

    /** 消息列表 */
    private String messagesPath;
}
