package com.wanji.know.dto.request;

import lombok.Data;

import java.util.List;

/**
 * 智能体聊天页「技能 + 知识库 RAG」串联流式请求。
 *
 * <p>选了技能时走技能模型管道：仅当 {@code enableKnowledge=true} 且检索有命中时，
 * 把 RAG 检索块拼进技能模型 user 文本；否则纯走技能模型（user 文本即原问题）。
 * 多轮由 SimpleClaw server 会话自管（header {@code X-SimpleClaw-Session} 命名空间 agentskill-{sessionId}）。
 *
 * <p>管理端用 {@code skillInstanceId}（个人实例，校验所有权）；公开端用 {@code publishKey}（已发布技能）。
 */
@Data
public class AgentSkillRagBridgeRequest {

    /** 会话 ID；为空则由后端按 uniqueKey 创建会话 */
    private Long sessionId;

    /** 智能体 uniqueKey，用于会话归属 */
    private String uniqueKey;

    /** 用户原话 */
    private String message;

    /** 个人技能实例 ID（管理端） */
    private Long skillInstanceId;

    /** 已发布技能 publishKey（公开端） */
    private String publishKey;

    /** 新话题标记：true 时上游会话重置 */
    private Boolean sessionReset;

    /** 是否启用知识库检索；false 时不检索、不拼补充资料 */
    private Boolean enableKnowledge;

    /** 是否启用联网检索；true 且走 RAG 管线时对问题做一次网络搜索补充上下文 */
    private Boolean enableWebSearch;

    /** 选中的知识库 ID 列表 */
    private List<Long> selectedKnowledgeIds;

    /** 附件 ID 列表（agentChat 上传体系；后端解析 filePath 后交给技能模型附件协议） */
    private List<Long> attachmentIds;

    /** 公开页匿名用户标识；管理端为空时用登录态 */
    private String externalUserKey;

    /** 会话标题（新建会话时使用，可选） */
    private String title;
}
