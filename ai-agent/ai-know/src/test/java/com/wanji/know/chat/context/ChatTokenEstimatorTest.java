package com.wanji.know.chat.context;

import com.wanji.know.config.ChatTurnConfig;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.ToolResponseMessage;
import org.springframework.ai.chat.messages.UserMessage;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 工具响应与工具参数必须计入上下文估算，否则工作模式压缩永远不会触发。
 */
class ChatTokenEstimatorTest {

    private final ChatTokenEstimator estimator = new ChatTokenEstimator(new ChatTurnConfig());

    @Test
    @DisplayName("ToolResponseMessage 的 responseData 计入 token/字符")
    void countsToolResponseData() {
        ToolResponseMessage message = ToolResponseMessage.builder()
            .responses(List.of(new ToolResponseMessage.ToolResponse(
                "call-1", "Bash", "x".repeat(4000))))
            .build();

        assertTrue(estimator.estimateMessage(message) > 900);
        assertEquals(4000 + "Bash".length(), estimator.estimateChars(message));
    }

    @Test
    @DisplayName("AssistantMessage 的 toolCalls 参数计入 token/字符")
    void countsAssistantToolCalls() {
        AssistantMessage message = AssistantMessage.builder()
            .content("")
            .toolCalls(List.of(new AssistantMessage.ToolCall(
                "call-1", "function", "Bash", "{\"command\":\"" + "y".repeat(2000) + "\"}")))
            .build();

        assertTrue(estimator.estimateMessage(message) > 400);
        assertTrue(estimator.estimateChars(message) > 2000);
    }

    @Test
    @DisplayName("混合消息列表的 token/字符统计包含工具消息")
    void countsConversation() {
        List<Message> messages = List.of(
            new UserMessage("统计案件"),
            AssistantMessage.builder()
                .content("")
                .toolCalls(List.of(new AssistantMessage.ToolCall(
                    "call-1", "function", "Bash", "{\"command\":\"ls\"}")))
                .build(),
            ToolResponseMessage.builder()
                .responses(List.of(new ToolResponseMessage.ToolResponse(
                    "call-1", "Bash", "z".repeat(1000))))
                .build());

        assertTrue(estimator.estimateMessages(messages) > 200);
        assertTrue(estimator.estimateChars(messages) > 1000);
    }
}
