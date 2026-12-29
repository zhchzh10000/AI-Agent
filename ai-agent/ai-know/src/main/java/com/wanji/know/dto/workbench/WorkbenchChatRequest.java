package com.wanji.know.dto.workbench;

import lombok.Data;

import java.util.List;

/**
 * 工作台流式对话请求。
 */
@Data
public class WorkbenchChatRequest {

    private Long sessionId;

    /** 智能体唯一标识；工作会话必须与 session.agentId 对应 */
    private String uniqueKey;

    private String message;

    /** 幂等键；MVP 暂未实现重复校验，保留字段 */
    private String clientMessageId;

    /** 本轮启用的技能实例 ID */
    private List<Long> skillIds;

    /** 附件 ID（MVP 暂未接入） */
    private List<Long> attachmentIds;

    /** 指定模型；为空用默认 chat 模型 */
    private Long modelId;

    /** 保留字段，MVP 暂未接入 RAG */
    private Boolean enableKnowledge;

    private List<Long> selectedKnowledgeIds;

    private Boolean enableWebSearch;
}
