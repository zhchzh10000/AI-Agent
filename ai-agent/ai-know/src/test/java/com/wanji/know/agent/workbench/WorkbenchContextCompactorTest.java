package com.wanji.know.agent.workbench;

import com.wanji.know.chat.ContextUsage;
import com.wanji.know.chat.context.ChatTokenEstimator;
import com.wanji.know.config.ChatTurnConfig;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.ToolResponseMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.ai.model.tool.ToolCallingManager;
import org.springframework.ai.model.tool.ToolExecutionResult;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.definition.ToolDefinition;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 工作模式上下文压缩：触发阈值、工具组保留、摘要追加、降级与溢出判定。
 */
class WorkbenchContextCompactorTest {

    private final ChatTokenEstimator estimator = new ChatTokenEstimator(new ChatTurnConfig());

    @Test
    @DisplayName("未达到触发阈值时不改变历史，但仍回写用量")
    void doesNotCompactBelowTrigger() {
        WorkbenchProperties properties = properties(0.90, 0.50, 0.60, 4, 3);
        WorkbenchContextCompactor compactor = new WorkbenchContextCompactor(estimator, properties);
        CompactionRunState state = new CompactionRunState("run-1");
        List<Message> history = history(3, 200);

        WorkbenchContextCompactor.CompactionResult result =
            compactor.maybeCompact(history, List.of(), 100_000, 1_000_000, state);

        assertFalse(result.changed());
        assertEquals(history, result.messages());
        assertNotNull(state.lastUsage());
        assertTrue(state.lastUsage().getUsedTokens() > 0);
    }

    @Test
    @DisplayName("达到阈值后保留最近 4 组工具，摘要追加到最新 UserMessage")
    void compactsOldToolGroupsAndAppendsSummary() {
        WorkbenchProperties properties = properties(0.06, 0.05, 0.055, 4, 3);
        WorkbenchContextCompactor compactor = new WorkbenchContextCompactor(estimator, properties);
        CompactionRunState state = new CompactionRunState("run-2");
        List<Message> history = history(12, 2_000);
        AtomicReference<CompactionRunState.CompactionEvent> event = new AtomicReference<>();
        state.compactionListener(event::set);

        WorkbenchContextCompactor.CompactionResult result =
            compactor.maybeCompact(history, List.of(), 100_000, 1_000_000, state);

        assertTrue(result.changed());
        assertFalse(result.overflow());
        assertEquals(8, result.removedToolPairs());
        assertEquals(1, state.compactionCount());
        assertEquals(4, countToolGroups(result.messages()));
        assertSequenceValid(result.messages());

        UserMessage user = (UserMessage) result.messages().stream()
            .filter(UserMessage.class::isInstance)
            .reduce((first, second) -> second)
            .orElseThrow();
        assertTrue(user.getText().contains("已压缩的工具执行摘要"));
        assertTrue(user.getText().contains("Bash"));

        assertNotNull(event.get());
        assertEquals(100_000, event.get().maxTokens());
        assertEquals(1, event.get().compactionIndex());
        assertEquals("AUTO_THRESHOLD", event.get().reason());
    }

    @Test
    @DisplayName("保留最近一组仍超目标时记录 targetMissed/hardCeilingMissed 并继续")
    void marksTargetMissedWhenCannotReachTarget() {
        WorkbenchProperties properties = properties(0.90, 0.50, 0.60, 4, 3);
        WorkbenchContextCompactor compactor = new WorkbenchContextCompactor(estimator, properties);
        CompactionRunState state = new CompactionRunState("run-3");

        WorkbenchContextCompactor.CompactionResult result =
            compactor.maybeCompact(history(6, 2_000), List.of(), 1_000, 100_000, state);

        assertTrue(result.changed());
        assertTrue(result.targetMissed());
        assertTrue(result.hardCeilingMissed());
        assertFalse(result.overflow());
        assertSequenceValid(result.messages());
    }

    @Test
    @DisplayName("压缩次数用尽且仍超 95% 时返回 overflow")
    void reportsOverflowWhenCompactionBudgetExhausted() {
        WorkbenchProperties properties = properties(0.90, 0.50, 0.60, 4, 0);
        WorkbenchContextCompactor compactor = new WorkbenchContextCompactor(estimator, properties);
        CompactionRunState state = new CompactionRunState("run-4");

        WorkbenchContextCompactor.CompactionResult result =
            compactor.maybeCompact(history(2, 1_000), List.of(), 100, 10_000, state);

        assertTrue(result.overflow());
        assertFalse(result.changed());
    }

    @Test
    @DisplayName("工具管理器仅在 toolContext 带压缩状态时生效，且不重复执行工具")
    void managerCompactsOnlyForWorkbenchContext() {
        WorkbenchProperties properties = properties(0.06, 0.05, 0.055, 4, 3);
        WorkbenchContextCompactor compactor = new WorkbenchContextCompactor(estimator, properties);
        List<Message> history = history(8, 1_000);
        int[] executions = {0};
        ToolCallingManager delegate = new ToolCallingManager() {
            @Override
            public List<ToolDefinition> resolveToolDefinitions(ToolCallingChatOptions options) {
                return List.of();
            }

            @Override
            public ToolExecutionResult executeToolCalls(Prompt prompt, ChatResponse response) {
                executions[0]++;
                return ToolExecutionResult.builder()
                    .conversationHistory(history)
                    .returnDirect(false)
                    .build();
            }
        };
        ContextCompactionToolCallingManager manager =
            new ContextCompactionToolCallingManager(delegate, compactor);

        ChatOptions noContext = ToolCallingChatOptions.builder().build();
        ToolExecutionResult plain = manager.executeToolCalls(new Prompt(history, noContext), null);
        assertEquals(history, plain.conversationHistory());
        assertEquals(1, executions[0]);

        CompactionRunState state = new CompactionRunState("run-5");
        ChatOptions withContext = ToolCallingChatOptions.builder()
            .toolContext(Map.of(
                "workbench.context.compaction.enabled", true,
                "workbench.context.runId", "run-5",
                "workbench.context.maxTokens", 30_000,
                "workbench.context.maxChars", 1_000_000,
                "workbench.context.state", state))
            .build();
        ToolExecutionResult compacted = manager.executeToolCalls(new Prompt(history, withContext), null);

        assertEquals(2, executions[0], "一次 tool_call 只应执行一次");
        assertTrue(compacted.conversationHistory().size() < history.size());
        assertEquals(4, countToolGroups(compacted.conversationHistory()));
        assertEquals(1, state.compactionCount());
        assertNotNull(state.lastUsage());
        ContextUsage usage = state.lastUsage();
        assertEquals(30_000, usage.getMaxTokens());
        assertSequenceValid(compacted.conversationHistory());
    }

    @Test
    @DisplayName("压缩保留历史轮次最终回答，不产生相邻 User 消息")
    void keepsPreviousTurnAnswers() {
        WorkbenchProperties properties = properties(0.06, 0.05, 0.055, 4, 3);
        WorkbenchContextCompactor compactor = new WorkbenchContextCompactor(estimator, properties);
        CompactionRunState state = new CompactionRunState("run-6");
        List<Message> history = new ArrayList<>();
        history.add(new SystemMessage("你是工作台智能体"));
        history.add(new UserMessage("第一轮问题"));
        AssistantMessage previousAnswer = new AssistantMessage("第一轮最终回答");
        history.add(previousAnswer);
        history.add(new UserMessage("第二轮任务"));
        for (int i = 0; i < 8; i++) {
            String id = "call-" + i;
            history.add(AssistantMessage.builder()
                .content("")
                .toolCalls(List.of(new AssistantMessage.ToolCall(
                    id, "function", "Bash", "{\"command\":\"echo " + i + "\"}")))
                .build());
            history.add(ToolResponseMessage.builder()
                .responses(List.of(new ToolResponseMessage.ToolResponse(
                    id, "Bash", "x".repeat(1_000))))
                .build());
        }

        WorkbenchContextCompactor.CompactionResult result =
            compactor.maybeCompact(history, List.of(), 10_000, 1_000_000, state);

        assertTrue(result.changed());
        assertTrue(result.messages().contains(previousAnswer));
        for (int i = 1; i < result.messages().size(); i++) {
            assertFalse(result.messages().get(i) instanceof UserMessage
                && result.messages().get(i - 1) instanceof UserMessage,
                "压缩后不应出现相邻 User 消息");
        }
        assertSequenceValid(result.messages());
    }

    @Test
    @DisplayName("原始历史存在连续 User 时合并为一条并正常压缩")
    void mergesAdjacentUserMessages() {
        WorkbenchProperties properties = properties(0.06, 0.05, 0.055, 1, 3);
        WorkbenchContextCompactor compactor = new WorkbenchContextCompactor(estimator, properties);
        CompactionRunState state = new CompactionRunState("run-7");
        List<Message> history = new ArrayList<>();
        history.add(new SystemMessage("你是工作台智能体"));
        history.add(new UserMessage("检索到的参考资料"));
        history.add(new UserMessage("当前任务：统计案件"));
        for (int i = 0; i < 6; i++) {
            String id = "call-" + i;
            history.add(AssistantMessage.builder()
                .content("")
                .toolCalls(List.of(new AssistantMessage.ToolCall(
                    id, "function", "Bash", "{\"command\":\"echo " + i + "\"}")))
                .build());
            history.add(ToolResponseMessage.builder()
                .responses(List.of(new ToolResponseMessage.ToolResponse(
                    id, "Bash", "x".repeat(1_000))))
                .build());
        }

        WorkbenchContextCompactor.CompactionResult result =
            compactor.maybeCompact(history, List.of(), 10_000, 1_000_000, state);

        assertTrue(result.changed());
        long userCount = result.messages().stream().filter(UserMessage.class::isInstance).count();
        assertEquals(1, userCount);
        UserMessage user = (UserMessage) result.messages().stream()
            .filter(UserMessage.class::isInstance).findFirst().orElseThrow();
        assertTrue(user.getText().contains("检索到的参考资料"));
        assertTrue(user.getText().contains("当前任务：统计案件"));
        assertTrue(user.getText().contains("已压缩的工具执行摘要"));
        assertSequenceValid(result.messages());
    }

    @Test
    @DisplayName("模型级压缩参数优先于全局默认值")
    void usesModelLevelCompactionSettings() {
        WorkbenchProperties properties = properties(0.90, 0.50, 0.60, 4, 3);
        WorkbenchContextCompactor compactor = new WorkbenchContextCompactor(estimator, properties);
        CompactionRunState state = new CompactionRunState("run-8");
        state.modelConfig(new WorkbenchModelConfig(
            WorkbenchModelConfig.ToolOutput.from(properties.getToolOutput()),
            new WorkbenchModelConfig.Compaction(true, 0.60, 0.50, 0.60, 4, 3, 1200)));

        WorkbenchContextCompactor.CompactionResult result =
            compactor.maybeCompact(history(12, 2_000), List.of(), 10_000, 1_000_000, state);

        assertTrue(result.changed());
        assertEquals(4, countToolGroups(result.messages()));
        assertEquals(1, state.compactionCount());
    }

    private WorkbenchProperties properties(double trigger, double target, double hard,
            int keep, int maxCompactions) {
        WorkbenchProperties properties = new WorkbenchProperties();
        WorkbenchProperties.ContextCompaction compaction = properties.getContextCompaction();
        compaction.setTriggerRatio(trigger);
        compaction.setTargetRatio(target);
        compaction.setHardCeilingRatio(hard);
        compaction.setKeepRecentToolPairs(keep);
        compaction.setMaxCompactionsPerRun(maxCompactions);
        compaction.setSummaryMaxChars(1_200);
        return properties;
    }

    private List<Message> history(int groups, int outputChars) {
        List<Message> messages = new ArrayList<>();
        messages.add(new SystemMessage("你是工作台智能体"));
        messages.add(new UserMessage("统计案件"));
        for (int i = 0; i < groups; i++) {
            String id = "call-" + i;
            messages.add(AssistantMessage.builder()
                .content(i % 3 == 0 ? "第 " + i + " 步说明" : "")
                .toolCalls(List.of(new AssistantMessage.ToolCall(
                    id, "function", "Bash", "{\"command\":\"echo " + i + "\"}")))
                .build());
            messages.add(ToolResponseMessage.builder()
                .responses(List.of(new ToolResponseMessage.ToolResponse(
                    id, "Bash", "x".repeat(outputChars))))
                .build());
        }
        return messages;
    }

    private int countToolGroups(List<Message> messages) {
        int count = 0;
        for (Message message : messages) {
            if (message instanceof AssistantMessage assistant && assistant.hasToolCalls()) {
                count++;
            }
        }
        return count;
    }

    private void assertSequenceValid(List<Message> messages) {
        for (int i = 0; i < messages.size(); i++) {
            if (messages.get(i) instanceof ToolResponseMessage response) {
                assertTrue(i > 0 && messages.get(i - 1) instanceof AssistantMessage);
                AssistantMessage assistant = (AssistantMessage) messages.get(i - 1);
                List<String> ids = assistant.getToolCalls().stream().map(AssistantMessage.ToolCall::id).toList();
                for (ToolResponseMessage.ToolResponse item : response.getResponses()) {
                    assertTrue(ids.contains(item.id()));
                }
            }
        }
    }
}
