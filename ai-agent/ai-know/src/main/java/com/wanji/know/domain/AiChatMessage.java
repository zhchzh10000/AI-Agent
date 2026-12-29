package com.wanji.know.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.wanji.common.core.domain.BaseEntity;
import com.wanji.know.dto.response.DocumentReference;
import com.wanji.know.dto.response.MessageVersionItem;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.util.List;

/**
 * 聊天消息对象 ai_chat_message
 *
 * @author wanji
 * @date 2026-02-03
 */
@EqualsAndHashCode(callSuper = false)
@Data
@TableName("ai_chat_message")
public class AiChatMessage extends BaseEntity {

    /**
     * 主键ID
     */
    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 会话ID
     */
    @TableField(value = "session_id")
    private Long sessionId;

    /**
     * 消息角色：user, assistant, system
     */
    @TableField(value = "role")
    private String role;

    /**
     * 消息内容
     */
    @TableField(value = "content")
    private String content;

    /**
     * 消息序号（用于排序）
     */
    @TableField(value = "message_order")
    private Integer messageOrder;

    /**
     * 关联的文档ID（如果有引用知识库）
     */
    @TableField(value = "document_ids")
    private String documentIds;

    /**
     * 引用列表 JSON（含知识库+联网来源 documentId/documentName/snippet/url/sourceType）
     */
    @TableField(value = "references_json")
    private String referencesJson;

    /**
     * 附件处理摘要 JSON（仅 assistant 消息）：原始/送入字数、是否切片截断、每文件明细。
     * 持久化以便历史消息回显到对应用户消息的附件上。
     */
    @TableField(value = "attachment_summary_json")
    private String attachmentSummaryJson;

    /**
     * 上下文用量摘要 JSON（仅 assistant 消息）：usedChars/maxChars/usedTokens/percent。
     * 持久化以便历史消息恢复上下文进度指示。
     */
    @TableField(value = "context_usage_json")
    private String contextUsageJson;

    /**
     * 句级溯源 JSON（仅 assistant 消息，知识库问答且命中才写入）：
     * [{sentenceText,startOffset,endOffset,citations:[{docIndex,documentId,documentName,quote,pageNumber}]}]
     */
    @TableField(value = "sentence_refs_json")
    private String sentenceRefsJson;

    /**
     * 生成该回复时是否启用联网检索：0-未勾选联网，1-勾选了联网
     */
    @TableField(value = "used_web_search")
    private Integer usedWebSearch;

    /** 生成该回复时使用的对话模型（模型管理中当时开启的 chat 类型展示名快照） */
    @TableField(value = "chat_model_name")
    private String chatModelName;

    /** 启用联网时使用的联网检索模型（web_search 类型展示名快照） */
    @TableField(value = "web_search_engine")
    private String webSearchEngine;

    /**
     * 本次用户提问勾选的知识库对应父级名称快照（顿号分隔；仅 role=user 时有值）
     */
    @TableField(value = "bound_knowledge_parents")
    private String boundKnowledgeParents;

    /**
     * 本次用户提问勾选的知识库 ID 快照（逗号分隔；仅 role=user 时有值），用于重新生成时按当时范围重检索
     */
    @TableField(value = "selected_knowledge_ids")
    private String selectedKnowledgeIds;

    /**
     * 本轮实际入口：platform/api；历史数据 NULL 表示未知
     */
    @TableField(value = "request_source")
    private String requestSource;

    /**
     * 是否已点赞（非数据库字段，用于前端显示）
     */
    @TableField(exist = false)
    private Boolean liked;

    /**
     * 是否已拉踩（非数据库字段，用于前端显示）
     */
    @TableField(exist = false)
    private Boolean disliked;

    /**
     * 引用文档列表（非数据库字段，后端批量填充，避免前端N次请求）
     */
    @TableField(exist = false)
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private List<DocumentReference> references;

    /**
     * 附件处理摘要（非数据库字段，由 attachmentSummaryJson 反序列化填充，供前端回显）
     */
    @TableField(exist = false)
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private com.wanji.know.chat.AttachmentProcessingSummary attachmentSummary;

    /**
     * 上下文用量摘要（非数据库字段，由 contextUsageJson 反序列化填充，供前端进度指示）
     */
    @TableField(exist = false)
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private com.wanji.know.chat.ContextUsage contextUsage;

    /**
     * 工作台工具步骤（非数据库字段，由 ai_agent_run_step 按 message_id 回填）
     */
    @TableField(exist = false)
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private List<AiAgentRunStep> workSteps;

    /**
     * 工作台本轮执行耗时（非数据库字段，由 ai_agent_run.elapsed_ms 按 message_id 回填）
     */
    @TableField(exist = false)
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private Long workElapsedMs;

    /**
     * 工作台执行步骤总数快照；步骤明细被保留期任务清理后仍可展示“共 N 步”
     */
    @TableField(value = "work_steps_count")
    private Integer workStepsCount;

    /**
     * 执行步骤明细是否已归档清理：0-未清理，1-已清理
     */
    @TableField(value = "work_steps_cleaned")
    private Integer workStepsCleaned;

    /**
     * 历史版本列表（非数据库字段，重新生成时持久化到 ai_chat_message_version）
     * 仅 assistant 消息有此字段，不包含当前 content（当前在 content 中）
     */
    @TableField(exist = false)
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private List<MessageVersionItem> versions;

    /**
     * 句级溯源列表（非数据库字段，由 sentenceRefsJson 反序列化填充，供前端按偏移精确拼接）
     */
    @TableField(exist = false)
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private List<com.wanji.know.chat.citation.SentenceRef> sentenceRefs;
}
