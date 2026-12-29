package com.wanji.know.agent.workbench;

import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.ToolResponseMessage;
import org.springframework.ai.chat.messages.UserMessage;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 压缩后消息序列合法性校验。
 *
 * <p>严格模型（Qwen/GLM/vLLM 等）的 chat template 会拒绝孤立工具响应、
 * 工具响应与 tool_call id 不匹配、相邻同角色消息等结构。压缩失败时直接回退原历史，
 * 不把非法序列发给模型。</p>
 */
final class MessageSequenceValidator {

    private MessageSequenceValidator() {
    }

    static boolean validate(List<Message> candidate, List<Message> original) {
        return invalidReason(candidate, original) == null;
    }

    /**
     * 返回不合法原因；合法时返回 {@code null}，供压缩器输出调试日志。
     */
    static String invalidReason(List<Message> candidate, List<Message> original) {
        if (candidate == null || candidate.isEmpty()) {
            return "候选历史为空";
        }
        Set<Long> originalSameRolePairs = sameRolePairs(original);

        for (int i = 0; i < candidate.size(); i++) {
            Message message = candidate.get(i);
            if (message == null) {
                return "第 " + i + " 条消息为空";
            }
            // 工具响应必须紧随含对应 toolCall id 的 AssistantMessage，且 id 一一匹配
            if (message instanceof ToolResponseMessage response) {
                if (i == 0 || !(candidate.get(i - 1) instanceof AssistantMessage assistant)
                        || !assistant.hasToolCalls()) {
                    return "第 " + i + " 条工具响应前不是含 toolCalls 的助手消息";
                }
                Set<String> callIds = new HashSet<>();
                for (AssistantMessage.ToolCall call : assistant.getToolCalls()) {
                    if (call != null && call.id() != null) {
                        callIds.add(call.id());
                    }
                }
                for (ToolResponseMessage.ToolResponse item : response.getResponses()) {
                    if (item == null || item.id() == null || !callIds.contains(item.id())) {
                        return "第 " + i + " 条工具响应 id 与 toolCall 不匹配";
                    }
                }
            }
            // 不因压缩新增相邻同角色消息
            if (i > 0) {
                Message previous = candidate.get(i - 1);
                if (role(previous).equals(role(message))
                        && !originalSameRolePairs.contains(pairKey(previous, message))) {
                    return "第 " + i + " 条与上一条同为 " + role(message) + "，压缩新增了相邻同角色消息";
                }
            }
        }
        return null;
    }

    private static Set<Long> sameRolePairs(List<Message> messages) {
        Set<Long> pairs = new HashSet<>();
        if (messages == null) {
            return pairs;
        }
        for (int i = 1; i < messages.size(); i++) {
            Message previous = messages.get(i - 1);
            Message current = messages.get(i);
            if (previous != null && current != null && role(previous).equals(role(current))) {
                pairs.add(pairKey(previous, current));
            }
        }
        return pairs;
    }

    private static long pairKey(Message previous, Message current) {
        long first = Integer.toUnsignedLong(System.identityHashCode(previous));
        long second = Integer.toUnsignedLong(System.identityHashCode(current));
        return (first << 32) ^ second;
    }

    private static String role(Message message) {
        if (message instanceof SystemMessage) {
            return "system";
        }
        if (message instanceof UserMessage) {
            return "user";
        }
        if (message instanceof AssistantMessage) {
            return "assistant";
        }
        if (message instanceof ToolResponseMessage) {
            return "tool";
        }
        return message.getClass().getName();
    }
}
