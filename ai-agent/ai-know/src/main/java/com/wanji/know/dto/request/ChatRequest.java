package com.wanji.know.dto.request;

import com.wanji.know.dto.response.WebSearchResult;
import com.fasterxml.jackson.annotation.JsonIgnore;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

@Data
@Schema(description = "聊天请求参数")
public class ChatRequest implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "智能体唯一标识")
    @NotBlank(message = "uniqueKey不能为空")
    private String uniqueKey;

    /**
     * 指定使用的对话模型（ai_model.id）；不传则使用当前已启用且已加载的默认 Chat（一般为最小 id）。
     */
    @Schema(description = "对话模型主键 ai_model.id，可选")
    private Long aiModelId;

    @Schema(description = "会话ID（新建会话时可为空）")
    private Long sessionId;

    @Schema(description = "用户消息内容")
    @NotBlank(message = "消息内容不能为空")
    private String message;

    @Schema(description = "会话标题（新建会话时使用）")
    private String title;

    @Schema(description = "选中的知识库ID列表")
    private List<Long> selectedKnowledgeIds;

    @Schema(description = "是否启用知识库检索；false 时不检索 ES；null 且 selectedKnowledgeIds 为空时检索 Agent 绑定的全部知识库")
    private Boolean enableKnowledge;

    /** 本轮是否应执行知识库检索 */
    public boolean isKnowledgeRetrievalEnabled() {
        return !Boolean.FALSE.equals(enableKnowledge);
    }

    @Schema(description = "附件ID列表（已上传并解析完成的附件）")
    private List<Long> attachmentIds;

    @Schema(description = "重新生成时传入：要更新的 AI 消息 ID，流式完成后将更新该消息而非新建")
    private Long regenerateMessageId;

    @Schema(description = "是否启用联网检索（智能检索），默认 false")
    private Boolean enableWebSearch;

    @Schema(description = "外部渠道用户标识（如飞书 open_id），用于会话隔离；不传则沿用原逻辑 default/登录用户")
    private String externalUserKey;

    /**
     * 外部渠道类型（如 {@code feishu}），用于在服务端追加渠道专属系统提示（如飞书下约束勿输出表格/图表等）。
     */
    @Schema(description = "外部渠道类型：feishu 等")
    private String externalChannelType;

    /**
     * 本次请求知识库检索命中的文档 ID 顺序（与文末「参考来源」序号一致），由 {@link com.wanji.know.service.impl.AiChatServiceImpl} 在检索后写入，供飞书端拼文档链接。
     */
    @Schema(description = "检索文档 ID 顺序（服务端写入，飞书拼链）")
    private List<Long> kbRefDocumentIds;

    /**
     * 本次请求联网检索结果（服务端写入），供飞书等在文末参考来源中追加可点击网页链接。
     */
    @Schema(description = "联网检索结果快照（服务端写入，飞书参考脚注）")
    private List<WebSearchResult> webSearchRefs;

    /**
     * 对话模式：follow_up（默认）；new_topic=用户标记的下一条为新话题（不带上文/working set）。
     */
    @Schema(description = "对话模式：follow_up | new_topic")
    private String conversationMode;

    /**
     * 通用智能体追加系统提示词：由服务端按会话快照写入，禁止客户端传入或回显。
     */
    @JsonIgnore
    @Schema(description = "通用智能体追加系统提示词（服务端写入）", hidden = true)
    private String generalSystemPrompt;

    /**
     * 服务端写入：知识库范围是否已由 AccessibleKnowledgeResolver 校验。
     * 仅供 GENERAL 预授权检索分支失败关闭，不参与序列化/缓存键。
     */
    @JsonIgnore
    @Schema(description = "知识库范围已校验标记（服务端写入）", hidden = true)
    private Boolean knowledgeScopeValidated;

    @Schema(description = "CRM/服务通：用户名（匹配系统用户则作为 userKey）")
    private String username;

    @Schema(description = "CRM/服务通：工单编号（未匹配用户时 userKey=工单+编号）")
    private String ticketNo;

    /**
     * 服务端写入：会话来源 platform/feishu/ticket，由 Controller 解析后设置。
     */
    @Schema(description = "会话来源（服务端写入）")
    private String chatSource;
}
