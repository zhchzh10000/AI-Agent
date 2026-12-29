package com.wanji.know.chat.turn;

import lombok.Builder;
import lombok.Value;

import java.util.List;

/**
 * 单轮对话规划结果：检索 query、历史策略、Working Set 等。
 */
@Value
@Builder
public class ChatTurnPlan {

    ChatTurnType turnType;

    ChatRetrievalMode retrievalMode;

    /** 用户原始输入（展示/落库） */
    String displayMessage;

    /** 用于 KB / 联网检索的 query（始终最多 1 条） */
    List<String> retrievalQueries;

    /** 上一轮 assistant 命中的文档 ID，追问时优先补拉 */
    List<Long> workingDocIds;

    /** 本回合带入的历史轮数上限 */
    int historyMaxTurns;

    /** 是否需要检索知识库/联网（闲聊、纯指令等可门控跳过；默认 true 兼容旧路径） */
    @Builder.Default
    boolean needRetrieval = true;

    /** 附件场景意图（无附件时为 null，维持原链路）；由 AttachmentIntentDetector 识别 */
    AttachmentIntent attachmentIntent;

    public String primaryRetrievalQuery() {
        if (retrievalQueries == null || retrievalQueries.isEmpty()) {
            return displayMessage;
        }
        return retrievalQueries.get(0);
    }
}
