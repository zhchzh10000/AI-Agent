package com.wanji.know.chat;

import lombok.Builder;
import lombok.Value;

/**
 * 单轮上下文用量摘要：供 SSE {@code context_usage} 事件回显前端，让用户看到
 * 「本轮 prompt 占了模型上下文预算的多少 / 是否接近截断上限」。
 * <p>
 * 持久化到 ai_chat_message.context_usage_json，历史消息可恢复（取会话最后一条 assistant 的值
 * 作为当前会话的上下文占用指示）。
 */
@Value
@Builder
public class ContextUsage {

    /** 本轮送模型的完整 prompt 字符数（system + 检索块 + 历史 + 当前问题） */
    int usedChars;

    /** 模型上下文预算字符数（config.maxContextChars，应用按此截断历史） */
    int maxChars;

    /** 本轮 prompt 估算 token 数（ChatTokenEstimator） */
    int usedTokens;

    /** 模型 token 上下文容量 */
    int maxTokens;

    /** 占用百分比（0~100，usedTokens * 100 / maxTokens） */
    int percent;

    /** 本 run provider 上报的最新累计 token，仅审计/参考 */
    long cumulativeTokens;

    /** usedTokens 来源：estimated / provider */
    String source;

    /** maxTokens 来源：config / provider / derived / default */
    String capacitySource;
}
