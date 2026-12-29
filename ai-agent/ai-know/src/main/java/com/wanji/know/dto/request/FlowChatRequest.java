package com.wanji.know.dto.request;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

/**
 * 流程模型（API工作流）流式请求：纯标准 OpenAI 协议，独立分支、不检索知识库、纯文本。
 *
 * <p>多轮由上游网关自管（若支持）；我方仅发当前一条 user 文本，不拼历史数组。
 */
@Data
public class FlowChatRequest {

    /** 会话 ID；为空则由后端按 uniqueKey 创建会话 */
    private Long sessionId;

    /** 用户原话（纯文本，不带附件/检索块） */
    private String message;

    /** 智能体 uniqueKey，用于会话归属与 sidebar 历史挂载 */
    private String uniqueKey;

    /** 新话题标记：true 时上游会话重置（若网关支持） */
    private Boolean sessionReset;

    /** 工具型技能绑定的模型 id（工具型技能走流模型分支时传入，优先于默认流模型） */
    private Long modelId;

    /** 工具型技能实例 id（可选，用于会话归属/统计） */
    private Long skillInstanceId;

    /** 公开页匿名用户标识；管理端为空时用登录态 */
    private String externalUserKey;

    /**
     * 透传给流程模型上游的 {@code user} 字段（OpenAI 协议终端用户标识，网关用于多轮/鉴权/取数隔离）。
     * 推荐格式：{@code 用户名_会话ID}；为空时后端回退到登录用户名/externalUserKey 与会话 ID 拼接。
     */
    private String user;

    /**
     * 透传给流程模型上游的 {@code flow_id}（网关用于路由/隔离不同工作流）。
     * 推荐值为工具型技能的目录名（skill name）；为空时后端可据 {@link #skillInstanceId} 回查。
     */
    @JsonProperty("flow_id")
    private String flowId;
}
