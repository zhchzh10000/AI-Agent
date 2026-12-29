package com.wanji.know.chat.turn;

import lombok.Builder;
import lombok.Value;

/**
 * LLM 查询改写 + 检索门控的结构化结果。
 */
@Value
@Builder
public class ChatQueryPlan {

    /** 是否需要检索知识库（闲聊/寒暄/纯操作指令为 false） */
    boolean needRetrieval;

    /** 改写后的独立检索问题（已消解指代，不依赖上下文） */
    String standaloneQuery;

    /** 是否是对上文的追问/延续 */
    boolean followUp;

    /** 相比上一轮话题是否明显切换 */
    boolean topicShifted;
}
